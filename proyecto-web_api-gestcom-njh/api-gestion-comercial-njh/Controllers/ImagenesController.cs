using Inventario.Application;
using Inventario.Infrastructure;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace api_gestion_comercial_njh.Controllers;

[Authorize, ApiController, Route("api/v1/productos/{producto:long}/imagenes")]
public sealed class ImagenesController(IImagenes imagenes) : ControllerBase
{
    private string Uid => User.FindFirst("sub")!.Value;

    [HttpGet]
    public Task<IActionResult> Listar(long producto, CancellationToken ct) =>
        Ejecutar(() => imagenes.Listar(Uid, producto, ct));

    [HttpGet("{imagen:long}/url")]
    public Task<IActionResult> ObtenerUrlFirmada(long producto, long imagen, CancellationToken ct) =>
        Ejecutar(() => imagenes.Url(Uid, producto, imagen, ct));

    [HttpPost, Consumes("multipart/form-data")]
    [RequestSizeLimit(InventarioSql.MaximoImagen + 65_536)]
    [RequestFormLimits(MultipartBodyLengthLimit = InventarioSql.MaximoImagen)]
    public async Task<IActionResult> Cargar(long producto, [FromForm] Guid idCarga, IFormFile archivo, CancellationToken ct)
    {
        if (archivo.Length is not (> 0 and <= InventarioSql.MaximoImagen))
            return Traducir(Respuesta.Error(400, "IMAGEN_INVALIDA"));
        using var buffer = new MemoryStream((int)archivo.Length);
        await archivo.CopyToAsync(buffer, ct);
        return await Ejecutar(() => imagenes.Cargar(Uid, producto, idCarga, buffer.ToArray(), ct));
    }

    [HttpDelete("{imagen:long}")]
    public Task<IActionResult> Retirar(long producto, long imagen, CancellationToken ct) =>
        Ejecutar(() => imagenes.Retirar(Uid, producto, imagen, ct));

    private async Task<IActionResult> Ejecutar(Func<Task<Respuesta>> accion)
    {
        try { return Traducir(await accion()); }
        catch (HttpRequestException) { return Traducir(Respuesta.Error(503, "ALMACENAMIENTO_NO_DISPONIBLE")); }
    }

    private ObjectResult Traducir(Respuesta r)
    {
        Response.Headers.CacheControl = "no-store";
        return r.Codigo is null ? StatusCode(r.Estado, r.Datos) : Problem(statusCode: r.Estado,
            title: "No se pudo completar la operación de imagen.",
            extensions: new Dictionary<string, object?> { ["codigo"] = r.Codigo });
    }
}
