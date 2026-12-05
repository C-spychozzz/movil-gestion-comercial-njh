using System.Net.Mail;
using System.Security.Claims;
using System.Text.RegularExpressions;
using Inventario.Application;
using Inventario.Infrastructure;
using Microsoft.AspNetCore.Authentication.BearerToken;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;

namespace api_gestion_comercial_njh;

internal static class CuentasLocales
{
    private static readonly PasswordHasher<string> Hash = new();
    private static readonly string HashAusente = Hash.HashPassword("", Guid.NewGuid().ToString("N"));

    internal sealed record Entrada(string Correo, string Clave, string? Nombres = null, string? Apellidos = null,
        bool Trabajador = false);

    internal static void Mapear(WebApplication app)
    {
        var grupo = app.MapGroup("/api/v1/local").RequireRateLimiting("cuentas-locales");
        grupo.MapPost("/sesion", async (Entrada entrada, InventarioSql sql, CancellationToken ct) =>
        {
            if (Correo(entrada.Correo) is not { } correo || entrada.Clave is not { Length: > 0 and <= 128 })
                return Error(400, "DATOS_INVALIDOS");
            var cuenta = await sql.BuscarCuentaLocal(correo, ct);
            var resultado = Hash.VerifyHashedPassword(correo, cuenta?.Hash ?? HashAusente, entrada.Clave);
            return cuenta is { } datos && resultado != PasswordVerificationResult.Failed
                ? Sesion(datos.Uid) : Error(400, "ERROR_INVALID_CREDENTIAL");
        });
        grupo.MapPost("/registro", async (Entrada entrada, InventarioSql sql, CancellationToken ct) =>
        {
            if (Correo(entrada.Correo) is not { } correo || entrada.Clave is not { } clave || !ClaveDeAlta(clave) ||
                new Vinculo(entrada.Nombres, entrada.Apellidos).Normalizar(canonico: true) is not { } nombre)
                return Error(400, "DATOS_INVALIDOS");
            var uid = Guid.NewGuid().ToString("N");
            var respuesta = await sql.RegistrarCuentaLocal(uid, correo, Hash.HashPassword(correo, entrada.Clave),
                nombre, entrada.Trabajador, ct);
            return respuesta.Codigo is null ? Sesion(uid) : Error(respuesta.Estado, respuesta.Codigo);
        });
    }

    internal static async Task ConfigurarExistente(WebApplication app, int id)
    {
        if (Console.IsInputRedirected) throw new InvalidOperationException("Usa una terminal interactiva.");
        await using var scope = app.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<InventarioDbContext>();
        Console.WriteLine($"Vincular credencial local al usuario {id} en {db.Database.GetDbConnection().Database}.");
        Console.Write("Correo local: ");
        if (Correo(Console.ReadLine()) is not { } correo) throw new InvalidOperationException("Correo no válido.");
        var clave = LeerClave("Contraseña local: ");
        if (clave.Length is < 6 or > 128 || clave != LeerClave("Confirma la contraseña: "))
            throw new InvalidOperationException("Contraseña no válida o distinta de la confirmación.");
        if (!await scope.ServiceProvider.GetRequiredService<InventarioSql>()
                .VincularCredencialExistente(id, correo, Hash.HashPassword(correo, clave), CancellationToken.None))
            throw new InvalidOperationException("Usuario inexistente, correo ocupado o usuario ya vinculado.");
        Console.WriteLine("Credencial local vinculada.");
    }

    private static string? Correo(string? valor) =>
        valor?.Trim() is { Length: <= 254 } texto && MailAddress.TryCreate(texto, out var email) &&
        email.Address == texto ? texto.ToUpperInvariant() : null;

    private static bool ClaveDeAlta(string clave) => Regex.IsMatch(clave,
        @"\A(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[\x21-\x2F\x3A-\x40\x5B-\x60\x7B-\x7E])[\x21-\x7E]{8,16}\z");

    private static string LeerClave(string etiqueta)
    {
        Console.Write(etiqueta);
        var texto = new System.Text.StringBuilder();
        for (var tecla = Console.ReadKey(intercept: true); tecla.Key != ConsoleKey.Enter; tecla = Console.ReadKey(intercept: true))
        {
            if (tecla.Key == ConsoleKey.Backspace && texto.Length > 0) texto.Length--;
            else if (!char.IsControl(tecla.KeyChar)) texto.Append(tecla.KeyChar);
        }
        Console.WriteLine();
        return texto.ToString();
    }

    private static IResult Sesion(string uid) => Results.SignIn(
        new ClaimsPrincipal(new ClaimsIdentity([new Claim("sub", uid)], BearerTokenDefaults.AuthenticationScheme)),
        authenticationScheme: BearerTokenDefaults.AuthenticationScheme);

    private static IResult Error(int estado, string codigo) => Results.Problem(statusCode: estado,
        extensions: new Dictionary<string, object?> { ["codigo"] = codigo });
}
