using Inventario.Application;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed partial class InventarioSql
{
    public async Task<Respuesta> Dashboard(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("DASHBOARD.CONSULTAR") is { } error) return error;
        object? existencias = null;
        if (acceso.Permisos.Contains(Permisos.Stock))
        {
            existencias = await db.Set<Producto>().Where(p => p.EstaActivo).GroupBy(_ => 1).Select(g => new
            {
                productosActivos = g.Count(),
                unidades = g.Sum(p => (long)p.StockActual),
                agotados = g.Count(p => p.StockActual == 0),
                stockBajo = g.Count(p => p.StockActual > 0 && p.StockActual <= p.StockMinimo)
            }).SingleOrDefaultAsync(ct);
        }
        bool todos = acceso.Permisos.Contains(Permisos.Todos);
        bool consultar = todos || acceso.Permisos.Contains(Permisos.Propio);
        var movimientos = MovimientosConsulta().Where(x => todos || x.Movimiento.IdUsuario == acceso.IdUsuario);
        var recientes = consultar ? await movimientos
            .OrderByDescending(x => x.Movimiento.FechaHoraUtc).ThenByDescending(x => x.Movimiento.IdKardex)
            .Take(5).ToArrayAsync(ct) : [];
        bool mostrarValor = acceso.Permisos.Contains(Permisos.Catalogo);
        const int horaPeru = -5;
        var primerDia = DateTime.UtcNow.AddHours(horaPeru).Date.AddDays(-6);
        var desde = primerDia.AddHours(-horaPeru);
        var hasta = desde.AddDays(7);
        var actividad = consultar ? await movimientos.Where(x => x.Movimiento.FechaHoraUtc >= desde &&
                x.Movimiento.FechaHoraUtc < hasta)
            .GroupBy(x => x.Movimiento.FechaHoraUtc.AddHours(horaPeru).Date).Select(g => new
            {
                dia = g.Key,
                entradas = g.Sum(x => x.Tipo == "ENTRADA" ? (long)x.Movimiento.Cantidad : 0L),
                ventas = g.Sum(x => x.Concepto == PermisosSalidaVenta ? (long)x.Movimiento.Cantidad : 0L),
                valorEstimado = mostrarValor
                    ? g.Sum(x => x.Concepto == PermisosSalidaVenta && x.Movimiento.IdDetalleVenta == null
                        ? x.Precio * x.Movimiento.Cantidad : 0m)
                    : (decimal?)null
            }).OrderBy(x => x.dia).ToArrayAsync(ct) : [];
        var ventasDiarias = consultar && mostrarValor
            ? await db.Set<Venta>().Where(v => v.EstadoVenta == "REGISTRADA" && v.FechaHoraVenta >= desde &&
                v.FechaHoraVenta < hasta && (todos || v.IdUsuario == acceso.IdUsuario))
                .GroupBy(v => v.FechaHoraVenta.AddHours(horaPeru).Date)
                .Select(g => new { dia = g.Key, total = g.Sum(v => v.Total), cantidad = g.Count() })
                .ToDictionaryAsync(x => x.dia, ct)
            : null;
        var periodos = Enumerable.Range(0, 7).Select(i => primerDia.AddDays(i)).ToArray();
        var porDia = actividad.ToDictionary(x => x.dia);
        var serieActividad = consultar ? periodos.Select(dia =>
        {
            var fila = porDia.GetValueOrDefault(dia);
            return new { dia, entradas = fila?.entradas ?? 0, ventas = fila?.ventas ?? 0,
                valorEstimado = mostrarValor ? fila?.valorEstimado ?? 0m : (decimal?)null };
        }).ToArray() : [];
        var serieVentas = ventasDiarias is null ? null : periodos.Select(dia =>
        {
            var fila = ventasDiarias.GetValueOrDefault(dia);
            return new { dia, total = fila?.total ?? 0m, cantidad = fila?.cantidad ?? 0 };
        }).ToArray();
        decimal? totalVentasRegistradas = ventasDiarias?.Values.Sum(fila => fila.total);
        return new(200, new { existencias, consultaMovimientos = consultar, actividad = serieActividad, zonaHoraria = "America/Lima",
            ventasDiarias = serieVentas, totalVentasRegistradas,
            consultaValorVentas = consultar && mostrarValor, movimientos = recientes.Select(ProyectarMovimiento) });
    }

    private const string PermisosSalidaVenta = "SALIDA_VENTA";

    public async Task<Respuesta> ReporteStock(string uid, long? producto, long? cursor, int limite, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("REPORTES.CONSULTAR_STOCK", Permisos.Stock) is { } error) return error;
        if (producto is <= 0 || cursor is <= 0 || limite is < 1 or > 100) return Invalido();
        var filas = await (from p in db.Set<Producto>()
            join c in db.Set<Categoria>() on p.IdCategoria equals c.IdCategoria
            where p.EstaActivo && (!producto.HasValue || p.IdProducto == producto) && (!cursor.HasValue || p.IdProducto > cursor)
            orderby p.IdProducto
            select new { p.IdProducto, p.Nombre, p.Sku, categoria = c.Nombre, stockConfirmado = p.StockActual, p.StockMinimo })
            .Take(limite + 1).ToListAsync(ct);
        return new(200, new { siguiente = filas.Count > limite ? filas[limite - 1].IdProducto : (long?)null, productos = filas.Take(limite) });
    }

    public async Task<Respuesta> ReporteMovimientos(string uid, long? producto, DateOnly? desde, DateOnly? hasta,
        long? cursor, int limite, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("REPORTES.CONSULTAR_MOVIMIENTOS") is { } error) return error;
        if (producto is <= 0 || cursor is <= 0 || limite is < 1 or > 100 || desde > hasta) return Invalido();
        var inicio = desde?.ToDateTime(TimeOnly.MinValue);
        var cierre = hasta?.ToDateTime(TimeOnly.MaxValue);
        var consulta = MovimientosConsulta().Where(x =>
            (!producto.HasValue || x.Movimiento.IdProducto == producto) &&
            (!inicio.HasValue || x.Movimiento.FechaHoraUtc >= inicio) &&
            (!cierre.HasValue || x.Movimiento.FechaHoraUtc <= cierre));
        if (cursor is long id)
        {
            var anterior = await consulta.Where(x => x.Movimiento.IdKardex == id)
                .Select(x => (DateTime?)x.Movimiento.FechaHoraUtc).SingleOrDefaultAsync(ct);
            if (anterior is null) return Respuesta.Error(404, "CURSOR_NO_ENCONTRADO");
            consulta = consulta.Where(x => x.Movimiento.FechaHoraUtc < anterior ||
                x.Movimiento.FechaHoraUtc == anterior && x.Movimiento.IdKardex < id);
        }
        var filas = await consulta.OrderByDescending(x => x.Movimiento.FechaHoraUtc).ThenByDescending(x => x.Movimiento.IdKardex)
            .Take(limite + 1).ToListAsync(ct);
        return new(200, new { siguiente = filas.Count > limite ? filas[limite - 1].Movimiento.IdKardex : (long?)null,
            movimientos = filas.Take(limite).Select(ProyectarMovimiento) });
    }

    public async Task<Respuesta> Eventos(string uid, long? cursor, int limite, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("AUDITORIA.CONSULTAR") is { } error) return error;
        if (cursor is <= 0 || limite is < 1 or > 100) return Invalido();
        var consulta = EventosConsulta();
        if (cursor is long id)
        {
            var fecha = await consulta.Where(x => x.Evento.IdEvento == id)
                .Select(x => (DateTime?)x.Evento.FechaHoraUtc).SingleOrDefaultAsync(ct);
            if (fecha is null) return Respuesta.Error(404, "CURSOR_NO_ENCONTRADO");
            consulta = consulta.Where(x => x.Evento.FechaHoraUtc < fecha ||
                x.Evento.FechaHoraUtc == fecha && x.Evento.IdEvento < id);
        }
        var filas = await consulta.OrderByDescending(x => x.Evento.FechaHoraUtc).ThenByDescending(x => x.Evento.IdEvento)
            .Take(limite + 1).ToListAsync(ct);
        return new(200, new { siguiente = filas.Count > limite ? filas[limite - 1].Evento.IdEvento : (long?)null,
            eventos = filas.Take(limite).Select(ProyectarEvento) });
    }

    public async Task<Respuesta> Evento(string uid, long id, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("AUDITORIA.CONSULTAR") is { } error) return error;
        var evento = await EventosConsulta().SingleOrDefaultAsync(x => x.Evento.IdEvento == id, ct);
        return evento is null ? Respuesta.Error(404, "EVENTO_NO_ENCONTRADO") : new(200, ProyectarEvento(evento));
    }

    public async Task<Respuesta> EditarNegocio(string uid, DatosNegocio datos, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Negocio, "NEGOCIO.EDITAR") is { } error) return error;
        if (!DatosNegocioValidos(datos.NombreComercial, datos.DireccionFisica, datos.Latitud, datos.Longitud) ||
            !CelularValido(datos.Celular)) return Invalido();
        var negocio = await db.Set<Negocio>().SingleAsync(ct);
        var actualizado = negocio with { NombreComercial = Normalizar(datos.NombreComercial)!,
            DireccionFisica = Normalizar(datos.DireccionFisica), Ubicacion = Punto(datos.Latitud, datos.Longitud),
            NumCelular = datos.Celular!.Trim() };
        db.Entry(negocio).CurrentValues.SetValues(actualizado);
        Auditar(acceso.IdUsuario, "EDITAR_NEGOCIO", "NEGOCIO", negocio.IdNegocio.ToString());
        await db.SaveChangesAsync(ct);
        return new(200, actualizado.ParaAndroid());
    }

    private static bool DatosNegocioValidos(string nombre, string? direccion, decimal? latitud, decimal? longitud) =>
        TextoRequerido(nombre, 150) && ValidacionCampos.Direccion(direccion) && CoordenadasValidas(latitud, longitud);

    private static bool CoordenadasValidas(decimal? latitud, decimal? longitud) =>
        latitud.HasValue == longitud.HasValue &&
        latitud is not (< -90 or > 90) && longitud is not (< -180 or > 180) &&
        (!latitud.HasValue || decimal.Round(latitud.Value, 6) == latitud && decimal.Round(longitud!.Value, 6) == longitud);

    private static NetTopologySuite.Geometries.Point? Punto(decimal? latitud, decimal? longitud) =>
        latitud is null || longitud is null ? null :
            new NetTopologySuite.Geometries.Point((double)longitud.Value, (double)latitud.Value) { SRID = 4326 };

    private static bool CelularValido(string? celular) => celular?.Trim() is { Length: 9 } numero &&
        numero.All(c => c is >= '0' and <= '9') && numero.Any(c => c != numero[0]);

    private sealed class FilaMovimiento
    {
        public required Movimiento Movimiento { get; init; }
        public required string Tipo { get; init; }
        public required string Concepto { get; init; }
        public required string Producto { get; init; }
        public required string Sku { get; init; }
        public decimal Precio { get; init; }
    }
    private IQueryable<FilaMovimiento> MovimientosConsulta() =>
        from m in db.Set<Movimiento>()
        join c in db.Set<ConceptoKardex>() on m.IdConceptoKardex equals c.IdConceptoKardex
        join p in db.Set<Producto>() on m.IdProducto equals p.IdProducto
        select new FilaMovimiento { Movimiento = m, Tipo = c.TipoMovimiento, Concepto = c.Codigo, Producto = p.Nombre,
            Sku = p.Sku, Precio = p.PrecioVenta };

    private static object ProyectarMovimiento(FilaMovimiento x) => new
    {
        idMovimiento = x.Movimiento.IdKardex,
        x.Movimiento.IdProducto, x.Producto, x.Sku,
        codigoConcepto = x.Concepto,
        cantidad = x.Tipo == "ENTRADA" ? x.Movimiento.Cantidad : -x.Movimiento.Cantidad,
        confirmadoEnUtc = DateTime.SpecifyKind(x.Movimiento.FechaHoraUtc, DateTimeKind.Utc)
    };

    private sealed class FilaEvento
    {
        public required Auditoria Evento { get; init; }
        public required string Autor { get; init; }
    }
    private IQueryable<FilaEvento> EventosConsulta() =>
        from e in db.Set<Auditoria>() join u in db.Set<Usuario>() on e.IdUsuario equals u.IdUsuario
        select new FilaEvento { Evento = e, Autor = u.NombreParaMostrar };

    private static object ProyectarEvento(FilaEvento x) => new
    {
        x.Evento.IdEvento, x.Evento.Accion, x.Evento.Recurso, x.Evento.IdRecurso, x.Autor,
        fechaHoraUtc = DateTime.SpecifyKind(x.Evento.FechaHoraUtc, DateTimeKind.Utc)
    };
}
