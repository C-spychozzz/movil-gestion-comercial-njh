using Inventario.Application;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace api_gestion_comercial_njh.Controllers;

[Authorize, ApiController, Route("api/v1")]
public sealed class CatalogoGestionController(IInventario inventario) : ControllerBase
{
    private string Uid => User.FindFirst("sub")!.Value;

    [HttpGet("catalogo/gestion")]
    public async Task<IActionResult> Gestion(CancellationToken ct) => Traducir(await inventario.GestionCatalogo(Uid, ct));

    [HttpGet("productos/{id:long}/detalle")]
    public async Task<IActionResult> Detalle(long id, CancellationToken ct) => Traducir(await inventario.GestionProducto(Uid, id, ct));

    [HttpPut("productos/{id:long}")]
    public async Task<IActionResult> Producto(long id, NuevoProducto datos, CancellationToken ct) =>
        Traducir(await inventario.EditarProducto(Uid, id, datos, ct));

    [HttpPut("productos/{id:long}/estado")]
    public async Task<IActionResult> EstadoProducto(long id, EstadoRecurso datos, CancellationToken ct) =>
        Traducir(await inventario.CambiarEstadoProducto(Uid, id, datos.Activo, ct));

    [HttpPut("categorias/{id:int}")]
    public async Task<IActionResult> Categoria(short id, NuevaCategoria datos, CancellationToken ct) =>
        Traducir(await inventario.EditarCategoria(Uid, id, datos, ct));

    [HttpPut("categorias/{id:int}/estado")]
    public async Task<IActionResult> EstadoCategoria(short id, EstadoRecurso datos, CancellationToken ct) =>
        Traducir(await inventario.CambiarEstadoCategoria(Uid, id, datos.Activo, ct));

    [HttpPost("atributos")]
    public async Task<IActionResult> NuevoAtributo(DatosAtributo datos, CancellationToken ct) =>
        Traducir(await inventario.GuardarAtributo(Uid, null, datos, ct));

    [HttpPut("atributos/{id:int}")]
    public async Task<IActionResult> Atributo(int id, DatosAtributo datos, CancellationToken ct) =>
        Traducir(await inventario.GuardarAtributo(Uid, id, datos, ct));

    [HttpPut("categorias/{id:int}/atributos/{atributo:int}")]
    public async Task<IActionResult> Vincular(short id, int atributo, VínculoAtributo datos, CancellationToken ct) =>
        Traducir(await inventario.VincularAtributo(Uid, id, atributo, datos, ct));

    [HttpDelete("categorias/{id:int}/atributos/{atributo:int}")]
    public async Task<IActionResult> Retirar(short id, int atributo, CancellationToken ct) =>
        Traducir(await inventario.VincularAtributo(Uid, id, atributo, null, ct));

    private ObjectResult Traducir(Respuesta r) => r.Codigo is null ? StatusCode(r.Estado, r.Datos)
        : Problem(statusCode: r.Estado, title: "No se pudo guardar el cambio de catálogo.",
            extensions: new Dictionary<string, object?> { ["codigo"] = r.Codigo });
}
