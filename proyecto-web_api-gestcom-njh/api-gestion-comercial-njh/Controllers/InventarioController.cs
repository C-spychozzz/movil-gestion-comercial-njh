using System.Security.Cryptography;
using System.Text.Json;
using Inventario.Application;
using Microsoft.AspNetCore.Authentication.BearerToken;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Net.Http.Headers;

namespace api_gestion_comercial_njh.Controllers;

[ApiController, Authorize, Route("api/v1")]
public sealed class InventarioController(IInventario inventario) : ControllerBase
{
    private string Uid => User.FindFirst("sub")!.Value;

    [AllowAnonymous, HttpGet("configuracion/inicial/estado")]
    public async Task<IActionResult> Estado(CancellationToken ct) => Ok(new { estado = await inventario.EstadoInicial(ct) });

    [HttpGet("me")]
    public async Task<IActionResult> Me(CancellationToken ct)
    {
        var acceso = await inventario.ConsultarAcceso(Uid, ct);
        return acceso.Estado == "SIN_VINCULAR" && User.Identity?.AuthenticationType == BearerTokenDefaults.AuthenticationScheme
            ? Unauthorized() : Ok(acceso);
    }

    [HttpPost("configuracion/inicial/propietario")]
    public async Task<IActionResult> Vincular(Vinculo entrada, CancellationToken ct) =>
        Traducir(await inventario.Vincular(new(Uid, User.FindFirst("email")?.Value,
            string.Equals(User.FindFirst("email_verified")?.Value, "true", StringComparison.OrdinalIgnoreCase)), entrada, ct));

    [HttpGet("configuracion/inicial/roles")]
    public async Task<IActionResult> Roles(CancellationToken ct)
    {
        var acceso = await inventario.ConsultarAcceso(Uid, ct);
        return acceso.EsPropietarioInicial && !acceso.ConfiguracionInicialCompleta && acceso.Permisos.Contains(Permisos.Configurar)
            ? Ok(new[] { new SeleccionRol("", Permisos.Delegables) })
            : Traducir(await inventario.RolesDisponibles(Uid, ct));
    }

    [HttpPost("usuarios/registro")]
    public async Task<IActionResult> RegistrarTrabajador(Vinculo entrada, CancellationToken ct) =>
        Traducir(await inventario.RegistrarTrabajador(new(Uid, User.FindFirst("email")?.Value,
            string.Equals(User.FindFirst("email_verified")?.Value, "true", StringComparison.OrdinalIgnoreCase)), entrada, ct));

    [HttpPost("configuracion/inicial")]
    public async Task<IActionResult> Configurar(Configuracion entrada, CancellationToken ct) =>
        Traducir(await inventario.Configurar(Uid, entrada, ct));

    [HttpGet("catalogo")]
    public async Task<IActionResult> Catalogo(CancellationToken ct)
    {
        var respuesta = await inventario.Catalogo(Uid, ct);
        if (respuesta.Codigo is not null) return Traducir(respuesta);
        var hash = Convert.ToHexString(SHA256.HashData(JsonSerializer.SerializeToUtf8Bytes(new { Uid, respuesta.Datos })));
        var etag = new EntityTagHeaderValue($"\"{hash}\"", true);
        Response.GetTypedHeaders().ETag = etag;
        Response.Headers.CacheControl = "private, no-cache";
        if (Request.GetTypedHeaders().IfNoneMatch.Any(e => e == EntityTagHeaderValue.Any || e.Compare(etag, false)))
            return StatusCode(304);
        return Ok(new { obtenidoEnUtc = DateTime.UtcNow, productos = ((CatalogoAutorizado)respuesta.Datos!).Productos });
    }

    [HttpGet("negocio")]
    public async Task<IActionResult> Negocio(CancellationToken ct) => Traducir(await inventario.Negocio(Uid, ct));

    [HttpPost("categorias")]
    public async Task<IActionResult> Categoria(NuevaCategoria entrada, CancellationToken ct) =>
        Traducir(await inventario.CrearCategoria(Uid, entrada, ct));

    [HttpGet("categorias")]
    public async Task<IActionResult> Categorias(CancellationToken ct) => Traducir(await inventario.Categorias(Uid, ct));

    [HttpPost("productos")]
    public async Task<IActionResult> Producto(NuevoProducto entrada, CancellationToken ct) =>
        Traducir(await inventario.CrearProducto(Uid, entrada, ct));

    [HttpPost("movimientos")]
    public async Task<IActionResult> Movimiento(NuevoMovimiento entrada, CancellationToken ct) =>
        Traducir(await inventario.Registrar(Uid, entrada, ct));

    [HttpGet("ventas/metodos-pago")]
    public async Task<IActionResult> MetodosPago(CancellationToken ct) =>
        Traducir(await inventario.MetodosPago(Uid, ct));

    [HttpPost("ventas")]
    public async Task<IActionResult> RegistrarVenta(NuevaVenta entrada, CancellationToken ct) =>
        Traducir(await inventario.RegistrarVenta(Uid, entrada, ct));

    [HttpGet("ventas/{id:int}")]
    public async Task<IActionResult> ConsultarVenta(int id, CancellationToken ct) =>
        Traducir(await inventario.ConsultarVenta(Uid, id, ct));

    [HttpPost("ventas/{id:int}/anulacion")]
    public async Task<IActionResult> AnularVenta(int id, AnulacionVenta entrada, CancellationToken ct) =>
        Traducir(await inventario.AnularVenta(Uid, id, entrada, ct));

    [HttpPost("ventas/{id:int}/boleta-beta")]
    public async Task<IActionResult> BoletaBeta(int id, CancellationToken ct) =>
        Traducir(await inventario.PrepararBoletaBeta(Uid, id, ct));

    [HttpGet("ventas/{id:int}/boleta-beta/{boleta:long}/{tipo}")]
    public async Task<IActionResult> ArchivoBoletaBeta(int id, long boleta, string tipo, CancellationToken ct)
    {
        Response.Headers.CacheControl = "private, no-store";
        return Traducir(await inventario.UrlBoletaBeta(Uid, id, boleta, tipo, ct));
    }

    [HttpPost("ventas/{id:int}/boleta-beta/{boleta:long}/procesar")]
    public async Task<IActionResult> ProcesarBoletaBeta(int id, long boleta, CancellationToken ct) =>
        Traducir(await inventario.ProcesarBoletaBeta(Uid, id, boleta, ct));
    [HttpGet("movimientos/operaciones/{idOperacionMovil:guid}")]
    public async Task<IActionResult> Confirmacion(Guid idOperacionMovil, CancellationToken ct) =>
        Traducir(await inventario.Confirmar(Uid, idOperacionMovil, ct));

    [HttpGet("productos/{producto:long}/movimientos")]
    public async Task<IActionResult> Historial(long producto, CancellationToken ct, int limite = 30, long? antesDe = null) =>
        Traducir(await inventario.Historial(Uid, producto, limite, antesDe, ct));

    [HttpGet("usuarios")]
    public async Task<IActionResult> Trabajadores(CancellationToken ct) => Traducir(await inventario.Trabajadores(Uid, ct));

    [HttpGet("roles/permisos")]
    public async Task<IActionResult> RolesEditables(CancellationToken ct) =>
        Traducir(await inventario.RolesEditables(Uid, ct));

    [HttpPut("roles/{codigo}/permisos")]
    public async Task<IActionResult> EditarRol(string codigo, PermisosRol entrada, CancellationToken ct) =>
        Traducir(await inventario.EditarRol(Uid, codigo, entrada, ct));

    [HttpPost("usuarios/{trabajador:int}/estado")]
    public async Task<IActionResult> GestionarTrabajador(int trabajador, GestionTrabajador gestion, CancellationToken ct) =>
        Traducir(await inventario.GestionarTrabajador(Uid, trabajador, gestion, ct));

    private ObjectResult Traducir(Respuesta respuesta)
    {
        if (respuesta.Codigo is null) return StatusCode(respuesta.Estado, respuesta.Datos);
        var problema = new ProblemDetails
        {
            Status = respuesta.Estado,
            Title = respuesta.Codigo switch
            {
                "STOCK_INSUFICIENTE" => "El stock actual no alcanza para esta salida.",
                "REVISION_DESACTUALIZADA" => "El stock cambió. Revísalo antes de registrar.",
                "PRODUCTO_INACTIVO" => "El producto está inactivo.",
                "PERMISO_INSUFICIENTE" => "No tienes permiso para esta operación.",
                _ => "No se pudo completar la operación."
            },
            Extensions = { ["codigo"] = respuesta.Codigo }
        };
        if (respuesta.Datos is StockVigente stock)
        {
            problema.Extensions["stockConfirmado"] = stock.StockConfirmado;
            problema.Extensions["revisionStock"] = stock.RevisionStock;
        }
        return new ObjectResult(problema)
        {
            StatusCode = respuesta.Estado,
            ContentTypes = { "application/problem+json" }
        };
    }
}
