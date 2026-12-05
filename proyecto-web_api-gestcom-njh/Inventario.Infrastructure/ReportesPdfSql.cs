using System.Globalization;
using System.Text.Json;
using Inventario.Application;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed partial class InventarioSql
{
    private const int MaxFilasReportePdf = 1000;

    public async Task<Respuesta> GenerarReportePdf(string uid, SolicitudReportePdf entrada, CancellationToken ct)
    {
        var tipo = entrada.TipoReporte.Trim().ToUpperInvariant();
        if (tipo is not ("STOCK" or "MOVIMIENTOS") || entrada.IdSolicitud == Guid.Empty ||
            entrada.IdProducto is <= 0 || entrada.Desde > entrada.Hasta ||
            tipo == "STOCK" && (entrada.Desde.HasValue || entrada.Hasta.HasValue)) return Invalido();
        var acceso = await LeerAcceso(uid, ct);
        if (PermisoReporte(acceso, tipo) is { } error) return error;
        if (imagenStorage.Bucket is not string bucket) return Respuesta.Error(503, "DOCUMENTOS_NO_CONFIGURADOS");
        string filtros = JsonSerializer.Serialize(new { entrada.IdProducto, entrada.Desde, entrada.Hasta });
        var bloqueo = $"reporte-pdf:{entrada.IdSolicitud:D}";
        bool nuevo;
        byte[]? preparado = null;
        await using (var reserva = await db.Database.BeginTransactionAsync(ct))
        {
            await Bloquear(bloqueo, ct);
            var anterior = await db.Set<ReportePdf>().SingleOrDefaultAsync(x => x.IdSolicitud == entrada.IdSolicitud, ct);
            if (anterior is not null && (anterior.IdUsuario != acceso.IdUsuario ||
                anterior.TipoReporte != tipo || anterior.FiltrosJson != filtros))
                return Respuesta.Error(409, "UUID_REUTILIZADO");
            nuevo = anterior is null;
            if (nuevo)
            {
                var registro = new ReportePdf(acceso.IdUsuario, entrada.IdSolicitud, tipo, filtros, "PENDIENTE",
                    imagenStorage.Referencia(bucket, $"documentos/reportes/{Guid.NewGuid():D}.pdf"), DateTime.UtcNow);
                var (pdf, problema) = await RenderizarReporte(entrada, registro, ct);
                if (problema is not null) return Respuesta.Error(422, problema);
                preparado = pdf;
                db.Add(registro);
                await db.SaveChangesAsync(ct);
            }
            await reserva.CommitAsync(ct);
        }

        await using var transaccion = await db.Database.BeginTransactionAsync(ct);
        await Bloquear(bloqueo, ct);
        var reporte = await db.Set<ReportePdf>().AsNoTracking().SingleAsync(x => x.IdSolicitud == entrada.IdSolicitud, ct);
        if (reporte.Estado == "DISPONIBLE") return new(200, ProyectarReporte(reporte));
        try
        {
            var (bucketObjeto, ruta) = imagenStorage.Ubicacion(reporte.ReferenciaStorage);
            if (await imagenStorage.Huella(bucketObjeto, ruta, ct) is null)
            {
                if (preparado is null)
                {
                    var (pdf, problema) = await RenderizarReporte(entrada, reporte, ct);
                    if (problema is not null) return Respuesta.Error(422, problema);
                    preparado = pdf;
                }
                await imagenStorage.Subir(bucketObjeto, ruta, preparado!, "application/pdf", ct);
            }
        }
        catch (HttpRequestException)
        {
            await db.Set<ReportePdf>().Where(x => x.IdReportePdf == reporte.IdReportePdf)
                .ExecuteUpdateAsync(x => x.SetProperty(p => p.Estado, "ERROR"), ct);
            await transaccion.CommitAsync(ct);
            return Respuesta.Error(503, "ALMACENAMIENTO_NO_DISPONIBLE");
        }
        var generado = DateTime.UtcNow;
        await db.Set<ReportePdf>().Where(x => x.IdReportePdf == reporte.IdReportePdf).ExecuteUpdateAsync(x =>
            x.SetProperty(p => p.Estado, "DISPONIBLE").SetProperty(p => p.GeneradoEnUtc, generado), ct);
        Auditar(acceso.IdUsuario, "GENERAR_REPORTE_PDF", "REPORTE_PDF", reporte.IdReportePdf.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(nuevo ? 201 : 200, ProyectarReporte(reporte with { Estado = "DISPONIBLE", GeneradoEnUtc = generado }));
    }

    public async Task<Respuesta> UrlReportePdf(string uid, long id, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.DenegacionNormal() is { } denegado) return denegado;
        var reporte = await db.Set<ReportePdf>().SingleOrDefaultAsync(x => x.IdReportePdf == id &&
            x.IdUsuario == acceso.IdUsuario && x.Estado == "DISPONIBLE", ct);
        if (reporte is null) return Respuesta.Error(404, "REPORTE_NO_ENCONTRADO");
        if (PermisoReporte(acceso, reporte.TipoReporte) is { } error) return error;
        try
        {
            var (bucket, ruta) = imagenStorage.Ubicacion(reporte.ReferenciaStorage);
            return new(200, new { url = await imagenStorage.Firmar(bucket, ruta, ct) });
        }
        catch (HttpRequestException) { return Respuesta.Error(503, "ALMACENAMIENTO_NO_DISPONIBLE"); }
    }

    private static Respuesta? PermisoReporte(BloqueAcceso acceso, string tipo) => tipo == "STOCK"
        ? acceso.Requiere("REPORTES.CONSULTAR_STOCK", Permisos.Stock)
        : acceso.Requiere("REPORTES.CONSULTAR_MOVIMIENTOS");

    private static object ProyectarReporte(ReportePdf x) => new
    {
        x.IdReportePdf, x.IdSolicitud, x.TipoReporte, x.Estado, x.GeneradoEnUtc
    };

    private async Task<(byte[]? Pdf, string? Problema)> RenderizarReporte(
        SolicitudReportePdf entrada, ReportePdf reporte, CancellationToken ct)
    {
        var notas = new List<string> { $"Solicitado: {reporte.SolicitadoEnUtc:yyyy-MM-dd HH:mm} UTC" };
        if (entrada.IdProducto is long producto) notas.Add($"Producto: {producto}");
        if (entrada.Desde is DateOnly desde) notas.Add($"Desde: {desde:yyyy-MM-dd} UTC");
        if (entrada.Hasta is DateOnly hasta) notas.Add($"Hasta: {hasta:yyyy-MM-dd} UTC");
        if (reporte.TipoReporte == "STOCK")
        {
            var filas = await db.Set<Producto>().Where(p => p.EstaActivo &&
                (entrada.IdProducto == null || p.IdProducto == entrada.IdProducto))
                .OrderBy(p => p.IdProducto).Take(MaxFilasReportePdf + 1).ToArrayAsync(ct);
            if (filas.Length == 0) return (null, "REPORTE_SIN_DATOS");
            if (filas.Length > MaxFilasReportePdf) return (null, "REPORTE_DEMASIADO_AMPLIO");
            return LimitarPdf(DocumentosPdf.Crear("Existencias confirmadas", notas, ["SKU", "Producto", "Stock", "Mínimo"],
                [3.7, 8, 2.8, 2.8], filas.Select(p => new[] { p.Sku, p.Nombre,
                    p.StockActual.ToString(CultureInfo.InvariantCulture), p.StockMinimo.ToString(CultureInfo.InvariantCulture) })));
        }
        var inicio = entrada.Desde?.ToDateTime(TimeOnly.MinValue);
        var cierre = entrada.Hasta?.ToDateTime(TimeOnly.MaxValue);
        var movimientos = await MovimientosConsulta().Where(x =>
                (entrada.IdProducto == null || x.Movimiento.IdProducto == entrada.IdProducto) &&
                (inicio == null || x.Movimiento.FechaHoraUtc >= inicio) &&
                (cierre == null || x.Movimiento.FechaHoraUtc <= cierre))
            .OrderByDescending(x => x.Movimiento.FechaHoraUtc).ThenByDescending(x => x.Movimiento.IdKardex)
            .Take(MaxFilasReportePdf + 1).ToArrayAsync(ct);
        if (movimientos.Length == 0) return (null, "REPORTE_SIN_DATOS");
        if (movimientos.Length > MaxFilasReportePdf) return (null, "REPORTE_DEMASIADO_AMPLIO");
        return LimitarPdf(DocumentosPdf.Crear("Movimientos confirmados", notas, ["Fecha UTC", "Producto", "Concepto", "Cantidad"],
            [3.4, 5.9, 5.3, 2.7], movimientos.Select(x => new[] { $"{x.Movimiento.FechaHoraUtc:yyyy-MM-dd HH:mm}",
                $"{x.Producto} ({x.Sku})", x.Concepto.Replace('_', ' '), (x.Tipo == "ENTRADA"
                    ? x.Movimiento.Cantidad : -x.Movimiento.Cantidad).ToString(CultureInfo.InvariantCulture) })));
    }

    private static (byte[]? Pdf, string? Problema) LimitarPdf(byte[] pdf) =>
        pdf.Length > MaximoImagen ? (null, "REPORTE_DEMASIADO_AMPLIO") : (pdf, null);
}
