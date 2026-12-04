using System.Security.Cryptography;
using System.Text.Json;
using Inventario.Application;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed partial class InventarioSql
{
    public async Task<Respuesta> Registrar(string uid, NuevoMovimiento entrada, CancellationToken ct)
    {
        var codigo = entrada.CodigoConcepto.Trim().ToUpperInvariant();
        var regla = Permisos.Conceptos.FirstOrDefault(c => c.Codigo == codigo);
        var motivo = Normalizar(entrada.Motivo);
        var ajuste = regla.Permiso == Permisos.Ajuste;
        var referencia = entrada.IdMovimientoReferencia;
        await using var transaccion = await db.Database.BeginTransactionAsync(ct);
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.DenegacionNormal() is { } denegado) return denegado;
        if (regla.Codigo is null || entrada.IdOperacionMovil == Guid.Empty || entrada.IdProducto <= 0 ||
            entrada.Cantidad <= 0 || motivo is not null && !TextoRequerido(motivo, 500) ||
            (ajuste ? motivo is null || entrada.RevisionStockEsperada is null or < 0 :
                entrada.RevisionStockEsperada is not null || referencia is not null) || referencia is <= 0)
            return Invalido();
        if (acceso.Requiere(regla.Permiso, Permisos.Stock, Permisos.Catalogo) is { } error) return error;
        if (referencia.HasValue && acceso.Requiere(Permisos.Compensar, Permisos.Todos) is { } errorCompensacion)
            return errorCompensacion;

        var huella = Convert.ToHexString(SHA256.HashData(JsonSerializer.SerializeToUtf8Bytes(
            entrada with { CodigoConcepto = codigo, Motivo = motivo })));
        await Bloquear($"operacion:{entrada.IdOperacionMovil:D}", ct);
        var anterior = await (from o in db.Set<OperacionMovil>()
            join k in db.Set<Movimiento>() on o.IdOperacionMovil equals k.IdOperacionMovil
            where o.IdOperacionMovil == entrada.IdOperacionMovil
            select new { o.HuellaSolicitud, Kardex = k }).SingleOrDefaultAsync(ct);
        if (anterior is not null)
            return anterior.Kardex.IdUsuario == acceso.IdUsuario && anterior.HuellaSolicitud == huella
                ? new(200, Confirmacion(anterior.Kardex))
                : Respuesta.Error(409, "UUID_REUTILIZADO");

        db.Add(new OperacionMovil(entrada.IdOperacionMovil, huella));
        await db.SaveChangesAsync(ct);
        var producto = await BloquearProducto(entrada.IdProducto, ct);
        if (producto is null) return Respuesta.Error(404, "PRODUCTO_NO_ENCONTRADO");
        if (!producto.EstaActivo) return Respuesta.Error(409, "PRODUCTO_INACTIVO");
        var concepto = await db.Set<ConceptoKardex>().SingleOrDefaultAsync(x => x.Codigo == codigo && x.EstaActivo, ct);
        if (concepto is null) return Respuesta.Error(409, "CONCEPTO_INACTIVO");
        var stock = new StockVigente(producto.StockActual, producto.RevisionStock);
        if (codigo == "ENTRADA_INICIAL" && await db.Set<Movimiento>().AnyAsync(x => x.IdProducto == producto.IdProducto, ct))
            return Respuesta.Error(409, "STOCK_INICIAL_YA_REGISTRADO", stock);

        if (referencia is long id)
        {
            var original = await (from k in db.Set<Movimiento>()
                join c in db.Set<ConceptoKardex>() on k.IdConceptoKardex equals c.IdConceptoKardex
                where k.IdKardex == id && k.IdProducto == producto.IdProducto
                 select new { k.Cantidad, k.IdKardexReferencia, k.IdDetalleVenta, c.TipoMovimiento }).SingleOrDefaultAsync(ct);
            if (original is null || original.IdKardexReferencia is not null ||
                original.Cantidad != entrada.Cantidad || original.TipoMovimiento == concepto.TipoMovimiento)
                return Respuesta.Error(400, "REFERENCIA_INVALIDA");
            if (original.IdDetalleVenta is not null)
                return Respuesta.Error(409, "ANULAR_VENTA_DESDE_VENTAS");
            if (await db.Set<Movimiento>().AnyAsync(x => x.IdKardexReferencia == id, ct))
                return Respuesta.Error(409, "MOVIMIENTO_YA_COMPENSADO");
        }
        if (ajuste && entrada.RevisionStockEsperada != producto.RevisionStock)
            return Respuesta.Error(409, "REVISION_DESACTUALIZADA", stock);
        var aumenta = concepto.TipoMovimiento == "ENTRADA";
        var saldo = Domain.Kardex.CalcularSaldo(producto.StockActual, entrada.Cantidad, aumenta);
        if (saldo is null || producto.RevisionStock == long.MaxValue)
            return Respuesta.Error(409, aumenta ? "LIMITE_STOCK" : "STOCK_INSUFICIENTE", stock);
        producto.StockActual = saldo.Value;
        producto.RevisionStock++;
        var movimiento = new Movimiento(producto.IdProducto, acceso.IdUsuario, concepto.IdConceptoKardex,
            entrada.IdOperacionMovil, entrada.Cantidad, producto.StockActual, producto.RevisionStock,
            motivo, referencia, DateTime.UtcNow);
        db.Add(movimiento);
        if (ajuste) Auditar(acceso.IdUsuario, codigo, "PRODUCTO", producto.IdProducto.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(201, Confirmacion(movimiento));
    }

    public async Task<Respuesta> Confirmar(string uid, Guid operacion, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Propio) is { } error) return error;
        var movimiento = await db.Set<Movimiento>().SingleOrDefaultAsync(
            x => x.IdUsuario == acceso.IdUsuario && x.IdOperacionMovil == operacion, ct);
        return movimiento is null ? Respuesta.Error(404, "OPERACION_NO_ENCONTRADA") : new(200, new
        {
            movimiento.IdOperacionMovil,
            idMovimiento = movimiento.IdKardex,
            confirmadoEnUtc = DateTime.SpecifyKind(movimiento.FechaHoraUtc, DateTimeKind.Utc)
        });
    }

    public async Task<Respuesta> Historial(string uid, long producto, int limite, long? antesDe, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.DenegacionNormal() is { } error) return error;
        bool todos = acceso.Permisos.Contains(Permisos.Todos);
        if (acceso.Requiere(Permisos.Catalogo, todos ? Permisos.Todos : Permisos.Propio) is { } denegado) return denegado;
        if (producto <= 0 || limite is < 1 or > 100 || antesDe is <= 0) return Invalido();
        var cursor = antesDe.HasValue ? await db.Set<Movimiento>().Where(k =>
            k.IdKardex == antesDe && k.IdProducto == producto && (todos || k.IdUsuario == acceso.IdUsuario))
            .Select(k => new { k.FechaHoraUtc, k.IdKardex }).SingleOrDefaultAsync(ct) : null;
        if (antesDe.HasValue && cursor is null) return Respuesta.Error(404, "CURSOR_NO_ENCONTRADO");
        var consulta = from k in db.Set<Movimiento>()
                       join c in db.Set<ConceptoKardex>() on k.IdConceptoKardex equals c.IdConceptoKardex
                       where k.IdProducto == producto && (todos || k.IdUsuario == acceso.IdUsuario)
                       select new { k, c };
        if (cursor is not null)
            consulta = consulta.Where(x => x.k.FechaHoraUtc < cursor.FechaHoraUtc ||
                x.k.FechaHoraUtc == cursor.FechaHoraUtc && x.k.IdKardex < cursor.IdKardex);
        var pagina = await consulta.OrderByDescending(x => x.k.FechaHoraUtc).ThenByDescending(x => x.k.IdKardex)
            .Take(limite + 1).ToListAsync(ct);
        var siguiente = pagina.Count > limite ? pagina[limite - 1].k.IdKardex : (long?)null;
        return new(200, new
        {
            siguiente,
            movimientos = pagina.Take(limite).Select(x => new
            {
                idMovimiento = x.k.IdKardex,
                x.k.IdProducto,
                codigoConcepto = x.c.Codigo,
                cantidad = x.c.TipoMovimiento == "ENTRADA" ? x.k.Cantidad : -x.k.Cantidad,
                x.k.Motivo,
                x.k.IdDetalleVenta,
                idMovimientoReferencia = x.k.IdKardexReferencia,
                confirmadoEnUtc = DateTime.SpecifyKind(x.k.FechaHoraUtc, DateTimeKind.Utc)
            })
        });
    }

    private static object Confirmacion(Movimiento k) => new
    {
        k.IdOperacionMovil, idMovimiento = k.IdKardex, k.IdProducto,
        stockConfirmado = k.StockResultante, revisionStock = k.RevisionStockResultante,
        confirmadoEnUtc = DateTime.SpecifyKind(k.FechaHoraUtc, DateTimeKind.Utc)
    };
}
