using System.Security.Cryptography;
using System.Text.RegularExpressions;
using Inventario.Application;
using Inventario.Infrastructure;
using Microsoft.AspNetCore.DataProtection;

namespace api_gestion_comercial_njh;

internal sealed class ArchivosLocales(IDataProtectionProvider proteccion, IConfiguration configuracion) : IImagenStorage
{
    private readonly ITimeLimitedDataProtector firmas = proteccion.CreateProtector("NJH.ArchivosLocales.v1").ToTimeLimitedDataProtector();
    private readonly string raiz = configuracion["ArchivosLocales:Directorio"] ??
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "NJH", "archivos");
    private readonly int puerto = configuracion.GetValue("ArchivosLocales:Puerto", 5044);

    public string Bucket => "njh-local";

    public async Task<bool> Subir(string bucket, string ruta, byte[] contenido, string tipo, CancellationToken ct)
    {
        var destino = Ruta(bucket, ruta);
        Directory.CreateDirectory(Path.GetDirectoryName(destino)!);
        var temporal = destino + "." + Guid.NewGuid().ToString("N") + ".tmp";
        try
        {
            await File.WriteAllBytesAsync(temporal, contenido, ct);
            File.Move(temporal, destino);
            return true;
        }
        catch (IOException) when (File.Exists(destino)) { return false; }
        finally { File.Delete(temporal); }
    }

    public async Task<string?> Huella(string bucket, string ruta, CancellationToken ct)
    {
        try
        {
            await using var archivo = File.OpenRead(Ruta(bucket, ruta));
            return Convert.ToHexString(await SHA256.HashDataAsync(archivo, ct));
        }
        catch (FileNotFoundException) { return null; }
        catch (DirectoryNotFoundException) { return null; }
    }

    public Task<byte[]> Leer(string bucket, string ruta, CancellationToken ct) =>
        File.ReadAllBytesAsync(Ruta(bucket, ruta), ct);

    public Task Borrar(string bucket, string ruta, CancellationToken ct)
    {
        try { File.Delete(Ruta(bucket, ruta)); }
        catch (DirectoryNotFoundException) { }
        return Task.CompletedTask;
    }

    public Task<Uri> Firmar(string bucket, string ruta, CancellationToken ct)
    {
        if (!File.Exists(Ruta(bucket, ruta))) throw new HttpRequestException("Archivo local no disponible.");
        var firma = firmas.Protect(ruta, TimeSpan.FromMinutes(2));
        return Task.FromResult(new UriBuilder("http", "127.0.0.1", puerto, "/api/v1/local/archivo")
        {
            Query = $"firma={Uri.EscapeDataString(firma)}"
        }.Uri);
    }

    internal IResult Abrir(string? firma, HttpResponse respuesta)
    {
        if (string.IsNullOrEmpty(firma) || firma.Length > 2048) return Results.NotFound();
        string ruta;
        try { ruta = firmas.Unprotect(firma); }
        catch (CryptographicException) { return Results.NotFound(); }
        var archivo = Ruta(Bucket, ruta);
        if (!File.Exists(archivo)) return Results.NotFound();
        FileStream datos;
        try { datos = File.OpenRead(archivo); }
        catch (FileNotFoundException) { return Results.NotFound(); }
        catch (DirectoryNotFoundException) { return Results.NotFound(); }
        var tipo = "application/octet-stream";
        if (Path.GetExtension(archivo).Equals(".pdf", StringComparison.OrdinalIgnoreCase)) tipo = "application/pdf";
        else if (ruta.StartsWith("productos/", StringComparison.Ordinal))
        {
            Span<byte> cabecera = stackalloc byte[12];
            var leidos = datos.ReadAtLeast(cabecera, cabecera.Length, false);
            tipo = InventarioSql.TipoImagen(cabecera[..leidos]) ?? tipo;
            datos.Position = 0;
        }
        respuesta.Headers.CacheControl = "no-store";
        respuesta.Headers.XContentTypeOptions = "nosniff";
        return Results.File(datos, tipo, enableRangeProcessing: true);
    }

    private string Ruta(string bucket, string ruta)
    {
        if (bucket != Bucket || ruta.Length > 500 ||
            ruta.Split('/').Any(x => !Regex.IsMatch(x, @"\A[A-Za-z0-9][A-Za-z0-9._-]*\z")))
            throw new HttpRequestException("Referencia de archivo local no válida.");
        return Path.GetFullPath(Path.Combine(raiz, ruta));
    }
}
