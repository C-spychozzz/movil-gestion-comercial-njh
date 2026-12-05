#if DEBUG
using System.Net;
using System.Net.Http.Headers;
using System.Text.Json;
using Google.Apis.Auth.OAuth2;
using Inventario.Infrastructure;
using Microsoft.AspNetCore.Authentication.BearerToken;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace api_gestion_comercial_njh.Controllers;

[ApiController, Authorize, Route("api/v1/depuracion/reinicio")]
public sealed class ReinicioPruebasController(InventarioSql inventario, IWebHostEnvironment entorno,
    IConfiguration configuracion, IHttpClientFactory clientes) : ControllerBase
{
    [HttpPost]
    public async Task<IActionResult> Reiniciar(CancellationToken ct)
    {
        var baseAutorizada = configuracion["ReinicioPruebas:Base"];
        var soloLocal = configuracion.GetValue<bool>("ModoLocal");
        var sesionLocal = soloLocal && configuracion.GetValue<bool>("AutenticacionLocal") &&
            User.Identity?.AuthenticationType == BearerTokenDefaults.AuthenticationScheme;
        var clave = configuracion["ReinicioPruebas:FirebaseApiKey"];
        var proyecto = configuracion["Firebase:ProjectId"];
        if (!entorno.IsDevelopment() || !configuracion.GetValue<bool>("DepuracionUsb") ||
            HttpContext.Connection.RemoteIpAddress is not { } origen || !IPAddress.IsLoopback(origen) ||
            string.IsNullOrWhiteSpace(baseAutorizada) || (!soloLocal && (string.IsNullOrWhiteSpace(clave) || string.IsNullOrWhiteSpace(proyecto))))
            return NotFound();
        if (!AuthenticationHeaderValue.TryParse(Request.Headers.Authorization, out var cabecera) ||
            !string.Equals(cabecera.Scheme, "Bearer", StringComparison.OrdinalIgnoreCase) ||
            string.IsNullOrWhiteSpace(cabecera.Parameter) ||
            (!sesionLocal && !string.Equals(User.FindFirst("email_verified")?.Value, "true", StringComparison.OrdinalIgnoreCase)))
            return Forbid();

        using var cliente = clientes.CreateClient("ReinicioPruebas");
        cliente.Timeout = TimeSpan.FromSeconds(8);
        var uid = User.FindFirst("sub")!.Value;
        var destino = "https://identitytoolkit.googleapis.com/v1/accounts:delete?key=" + Uri.EscapeDataString(clave ?? "");
        var listado = $"https://identitytoolkit.googleapis.com/v1/projects/{Uri.EscapeDataString(proyecto ?? "")}/accounts:batchGet?maxResults=2";
        var resultado = await inventario.ReiniciarPruebas(uid, baseAutorizada, async (datosProtegidos, cancelacion) =>
        {
            try
            {
                using var preparacion = CancellationTokenSource.CreateLinkedTokenSource(cancelacion);
                preparacion.CancelAfter(TimeSpan.FromSeconds(8));
                var credencial = await GoogleCredential.GetApplicationDefaultAsync(preparacion.Token);
                var token = await credencial.CreateScoped("https://www.googleapis.com/auth/cloud-platform")
                    .UnderlyingCredential.GetAccessTokenForRequestAsync(cancellationToken: preparacion.Token);
                var antes = await ListarUsuarios(cliente, listado, proyecto!, token, preparacion.Token);
                if (datosProtegidos && antes.All(id => id == uid))
                    return EstadoReinicioFirebase.DatosProtegidos;

                using var respuesta = await cliente.PostAsJsonAsync(destino, new { idToken = cabecera.Parameter });
                if (!respuesta.IsSuccessStatusCode)
                {
                    var error = await respuesta.Content.ReadFromJsonAsync<JsonElement>();
                    if (!error.TryGetProperty("error", out var detalle) ||
                        !detalle.TryGetProperty("message", out var mensaje) || mensaje.GetString() != "USER_NOT_FOUND")
                        return EstadoReinicioFirebase.SinConfirmar;
                }
                var despues = await ListarUsuarios(cliente, listado, proyecto!, token, CancellationToken.None);
                if (despues.Contains(uid)) return EstadoReinicioFirebase.SinConfirmar;
                return despues.Length == 0 ? EstadoReinicioFirebase.Vacio : EstadoReinicioFirebase.OtrasCuentas;
            }
            catch (Exception ex) when (ex is HttpRequestException or OperationCanceledException or JsonException
                or InvalidOperationException or Google.Apis.Auth.OAuth2.Responses.TokenResponseException or IOException)
            {
                return EstadoReinicioFirebase.SinConfirmar;
            }
        }, ct, soloLocal);
        return resultado.Codigo is null ? StatusCode(resultado.Estado, resultado.Datos) :
            Problem(statusCode: resultado.Estado, extensions: new Dictionary<string, object?> { ["codigo"] = resultado.Codigo });
    }

    private static async Task<string[]> ListarUsuarios(HttpClient cliente, string url, string proyecto, string token,
        CancellationToken ct)
    {
        using var solicitud = new HttpRequestMessage(HttpMethod.Get, url);
        solicitud.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
        solicitud.Headers.Add("x-goog-user-project", proyecto);
        using var respuesta = await cliente.SendAsync(solicitud, ct);
        respuesta.EnsureSuccessStatusCode();
        var datos = await respuesta.Content.ReadFromJsonAsync<JsonElement>(ct);
        return datos.TryGetProperty("users", out var usuarios)
            ? usuarios.EnumerateArray().Select(u => u.GetProperty("localId").GetString()!).ToArray() : [];
    }
}
#endif
