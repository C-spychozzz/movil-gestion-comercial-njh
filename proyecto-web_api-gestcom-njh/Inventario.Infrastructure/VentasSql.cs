using System.Security.Cryptography;
using System.Text.Json;
using Inventario.Application;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed partial class InventarioSql
{
    private const decimal LimiteImporteVenta = 9999999999999999.99m;

    public async Task<Respuesta> MetodosPago(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Venta, Permisos.Stock, Permisos.Catalogo) is { } error) return error;
        return new(200, await db.Set<MetodoPago>().Where(x => x.EstaActivo).OrderBy(x => x.IdMetodoPago)
            .Select(x => new { x.IdMetodoPago, x.Nombre }).ToArrayAsync(ct));
    }

    public async Task<Respuesta> RegistrarVenta(string uid, NuevaVenta entrada, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(ct);
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Venta, Permisos.Stock, Permisos.Catalogo) is { } error) return error;
        if (entrada.ClaveIdempotencia == Guid.Empty || entrada.IdMetodoPago <= 0 || entrada.IdClienteDocumento is <= 0 ||
            entrada.Lineas is not { Length: >= 1 and <= 100 } ||
            entrada.Lineas.Any(l => l is null || l.IdProducto <= 0 || l.Cantidad <= 0) ||
            entrada.Lineas.Select(l => l.IdProducto).Distinct().Count() != entrada.Lineas.Length)
            return Invalido();
        var lineas = entrada.Lineas.OrderBy(x => x.IdProducto).ToArray();
        var huella = Convert.ToHexString(SHA256.HashData(JsonSerializer.SerializeToUtf8Bytes(
            entrada with { Lineas = lineas })));
        await Bloquear($"venta-clave:{entrada.ClaveIdempotencia:D}", ct);
        var previa = await db.Set<Venta>().SingleOrDefaultAsync(x => x.ClaveIdempotencia == entrada.ClaveIdempotencia, ct);
        if (previa is not null)
            return previa.IdUsuario == acceso.IdUsuario && previa.HuellaSolicitud == huella
                ? new(200, await ProyectarVenta(previa, ct))
                : Respuesta.Error(409, "UUID_REUTILIZADO");
        if (!await db.Set<MetodoPago>().AnyAsync(x => x.IdMetodoPago == entrada.IdMetodoPago && x.EstaActivo, ct) ||
            entrada.IdClienteDocumento is long documento &&
            !await db.Set<ClienteDocumento>().AnyAsync(x => x.IdClienteDocumento == documento, ct))
            return Invalido();
        var concepto = await db.Set<ConceptoKardex>().SingleOrDefaultAsync(x => x.Codigo == "SALIDA_VENTA" && x.EstaActivo, ct);
        if (concepto is null) return Respuesta.Error(409, "CONCEPTO_INACTIVO");

        var productos = new List<Producto>(lineas.Length);
        decimal total = 0;
        foreach (var linea in lineas)
        {
            var producto = await BloquearProducto(linea.IdProducto, ct);
            if (producto is null) return Respuesta.Error(404, "PRODUCTO_NO_ENCONTRADO");
            if (!producto.EstaActivo) return Respuesta.Error(409, "PRODUCTO_INACTIVO");
            if (producto.StockActual < linea.Cantidad) return Respuesta.Error(409, "STOCK_INSUFICIENTE");
            if (producto.RevisionStock == long.MaxValue) return Respuesta.Error(409, "LIMITE_STOCK");
            total += producto.PrecioVenta * linea.Cantidad;
            if (total > LimiteImporteVenta) return Respuesta.Error(409, "LIMITE_IMPORTE");
            productos.Add(producto);
        }

        var ahora = DateTime.UtcNow;
        var venta = new Venta(entrada.ClaveIdempotencia, huella, acceso.IdUsuario, entrada.IdClienteDocumento,
            entrada.IdMetodoPago, total, "REGISTRADA", ahora);
        db.Add(venta);
        await db.SaveChangesAsync(ct);
        var detalles = lineas.Zip(productos, (linea, p) => new DetalleVenta(venta.IdVenta, p.IdProducto, p.Sku, p.Nombre,
            p.Descripcion, linea.Cantidad, p.PrecioVenta, p.PrecioVenta * linea.Cantidad)).ToArray();
        db.AddRange(detalles);
        await db.SaveChangesAsync(ct);
        foreach (var (detalle, producto) in detalles.Zip(productos))
            RegistrarMovimientoVenta(venta, detalle, producto, acceso.IdUsuario, concepto, ahora, null, null);
        Auditar(acceso.IdUsuario, "REGISTRAR_VENTA", "VENTA", venta.IdVenta.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(201, await ProyectarVenta(venta, ct));
    }

    public async Task<Respuesta> ConsultarVenta(string uid, int id, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Venta) is { } error) return error;
        var venta = await db.Set<Venta>().SingleOrDefaultAsync(x => x.IdVenta == id &&
            (x.IdUsuario == acceso.IdUsuario || acceso.Permisos.Contains(Permisos.Todos)), ct);
        return venta is null ? Respuesta.Error(404, "VENTA_NO_ENCONTRADA") : new(200, await ProyectarVenta(venta, ct));
    }

    public async Task<Respuesta> AnularVenta(string uid, int id, AnulacionVenta entrada, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Venta, Permisos.Stock, Permisos.Compensar, Permisos.Todos) is { } error) return error;
        var motivo = Normalizar(entrada.Motivo);
        if (id <= 0 || motivo is null || !TextoRequerido(motivo, 500)) return Invalido();
        await using var transaccion = await db.Database.BeginTransactionAsync(ct);
        await Bloquear($"anular-venta:{id}", ct);
        var venta = await db.Set<Venta>().SingleOrDefaultAsync(x => x.IdVenta == id, ct);
        if (venta is null) return Respuesta.Error(404, "VENTA_NO_ENCONTRADA");
        if (venta.EstadoVenta == "ANULADA") return new(200, await ProyectarVenta(venta, ct));
        var concepto = await db.Set<ConceptoKardex>().SingleOrDefaultAsync(x => x.Codigo == "AJUSTE_POSITIVO" && x.EstaActivo, ct);
        if (concepto is null) return Respuesta.Error(409, "CONCEPTO_INACTIVO");
        var filas = await (from d in db.Set<DetalleVenta>()
                           join k in db.Set<Movimiento>() on (long?)d.IdDetalleVenta equals k.IdDetalleVenta
                           where d.IdVenta == id && k.IdKardexReferencia == null
                           orderby d.IdProducto
                           select new { Detalle = d, Referencia = k.IdKardex }).ToArrayAsync(ct);
        if (filas.Length == 0 || filas.Length != await db.Set<DetalleVenta>().CountAsync(x => x.IdVenta == id, ct))
            return Respuesta.Error(409, "KARDEX_VENTA_INCOMPLETO");
        var ahora = DateTime.UtcNow;
        foreach (var fila in filas)
        {
            var producto = await BloquearProducto(fila.Detalle.IdProducto, ct);
            if (producto is null || producto.RevisionStock == long.MaxValue ||
                Domain.Kardex.CalcularSaldo(producto.StockActual, fila.Detalle.Cantidad, true) is null)
                return Respuesta.Error(409, "LIMITE_STOCK");
            RegistrarMovimientoVenta(venta, fila.Detalle, producto, acceso.IdUsuario, concepto, ahora, motivo, fila.Referencia);
        }
        var anulada = venta with { EstadoVenta = "ANULADA", FechaHoraAnulacion = ahora };
        db.Entry(venta).CurrentValues.SetValues(anulada);
        Auditar(acceso.IdUsuario, "ANULAR_VENTA", "VENTA", id.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(200, await ProyectarVenta(anulada, ct));
    }

    private void RegistrarMovimientoVenta(Venta venta, DetalleVenta detalle, Producto producto, int usuario,
        ConceptoKardex concepto, DateTime fecha, string? motivo, long? referencia)
    {
        producto.StockActual += referencia is null ? -detalle.Cantidad : detalle.Cantidad;
        producto.RevisionStock++;
        var operacion = new OperacionMovil(Guid.NewGuid(), venta.HuellaSolicitud);
        db.Add(operacion);
        db.Add(new Movimiento(producto.IdProducto, usuario, concepto.IdConceptoKardex, operacion.IdOperacionMovil,
            detalle.Cantidad, producto.StockActual, producto.RevisionStock, motivo, referencia, fecha)
            { IdDetalleVenta = detalle.IdDetalleVenta });
    }

    private async Task<object> ProyectarVenta(Venta venta, CancellationToken ct) => new
    {
        venta.IdVenta, venta.ClaveIdempotencia, venta.IdClienteDocumento, venta.IdMetodoPago, venta.Total, venta.EstadoVenta,
        boletaBetaDisponible = BoletasBetaHabilitadas(),
        fechaHoraVenta = DateTime.SpecifyKind(venta.FechaHoraVenta, DateTimeKind.Utc),
        fechaHoraAnulacion = venta.FechaHoraAnulacion is DateTime anulada ? DateTime.SpecifyKind(anulada, DateTimeKind.Utc) : (DateTime?)null,
        lineas = await db.Set<DetalleVenta>().Where(x => x.IdVenta == venta.IdVenta)
            .OrderBy(x => x.IdProducto).ToArrayAsync(ct)
    };
}
