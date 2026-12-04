using Inventario.Application;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace api_gestion_comercial_njh.Controllers;

[ApiController, Authorize, Route("api/v1")]
public sealed class ConsultasController(IInventario inventario) : ControllerBase
{
    private string Uid => User.FindFirst("sub")!.Value;

    [HttpGet("dashboard")]
    public async Task<IActionResult> Dashboard(CancellationToken ct) => Traducir(await inventario.Dashboard(Uid, ct));

    [HttpGet("reportes/stock")]
    public async Task<IActionResult> Stock(CancellationToken ct, long? producto = null, long? cursor = null, int limite = 30) =>
        Traducir(await inventario.ReporteStock(Uid, producto, cursor, limite, ct));

    [HttpGet("reportes/movimientos")]
    public async Task<IActionResult> Movimientos(CancellationToken ct, long? producto = null, DateOnly? desde = null,
        DateOnly? hasta = null, long? cursor = null, int limite = 30) =>
        Traducir(await inventario.ReporteMovimientos(Uid, producto, desde, hasta, cursor, limite, ct));

    [HttpGet("auditoria")]
    public async Task<IActionResult> Eventos(CancellationToken ct, long? cursor = null, int limite = 30) =>
        Traducir(await inventario.Eventos(Uid, cursor, limite, ct));

    [HttpPost("reportes/pdf")]
    public async Task<IActionResult> GenerarPdf(SolicitudReportePdf entrada, CancellationToken ct) =>
        Traducir(await inventario.GenerarReportePdf(Uid, entrada, ct));

    [HttpGet("reportes/pdf/{id:long}/url")]
    public async Task<IActionResult> UrlPdf(long id, CancellationToken ct)
    {
        Response.Headers.CacheControl = "private, no-store";
        return Traducir(await inventario.UrlReportePdf(Uid, id, ct));
    }

    [HttpGet("auditoria/{id:long}")]
    public async Task<IActionResult> Evento(long id, CancellationToken ct) => Traducir(await inventario.Evento(Uid, id, ct));

    [HttpPut("negocio")]
    public async Task<IActionResult> Editar(DatosNegocio datos, CancellationToken ct) =>
        Traducir(await inventario.EditarNegocio(Uid, datos, ct));

    private ObjectResult Traducir(Respuesta r) => r.Codigo is null ? StatusCode(r.Estado, r.Datos)
        : Problem(statusCode: r.Estado, title: "No se pudo completar la consulta.",
            extensions: new Dictionary<string, object?> { ["codigo"] = r.Codigo });
}
