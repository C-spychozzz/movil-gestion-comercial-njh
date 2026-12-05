using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text.Json;
using Inventario.Application;

namespace Inventario.Infrastructure;

public sealed class SupabaseImagenStorage(HttpClient client, string? bucket, string? clave) : IImagenStorage
{
    public string? Bucket => client.BaseAddress is not null && !string.IsNullOrWhiteSpace(clave) ? bucket : null;

    public string Referencia(string contenedor, string ruta)
    {
        if (client.BaseAddress is not { Scheme: "https" } || contenedor != Bucket)
            throw new HttpRequestException("Bucket de Supabase inválido.");
        return new Uri(client.BaseAddress, $"object/authenticated/{ClaveObjeto(contenedor, ruta)}").AbsoluteUri;
    }

    public (string Bucket, string Ruta) Ubicacion(string referencia)
    {
        if (Bucket is not string contenedor) throw new HttpRequestException("Storage no configurado.");
        var prefijoUrl = Referencia(contenedor, "");
        var prefijoAnterior = contenedor + "/";
        bool esUrl = referencia.StartsWith(prefijoUrl, StringComparison.Ordinal);
        var ruta = esUrl ? Uri.UnescapeDataString(referencia[prefijoUrl.Length..])
            : referencia.StartsWith(prefijoAnterior, StringComparison.Ordinal) ? referencia[prefijoAnterior.Length..] : "";
        if (ruta.Split('/').Any(parte => parte.Length == 0 || parte is "." or ".." ||
            parte.Any(c => !char.IsAsciiLetterOrDigit(c) && c is not ('-' or '_' or '.'))) ||
            esUrl && referencia != Referencia(contenedor, ruta))
            throw new HttpRequestException("Referencia de Supabase inválida.");
        return (contenedor, ruta);
    }

    public async Task<bool> Subir(string bucket, string ruta, byte[] contenido, string tipo, CancellationToken ct)
    {
        using var pedido = Crear(HttpMethod.Post, $"object/{ClaveObjeto(bucket, ruta)}");
        pedido.Content = new ByteArrayContent(contenido);
        pedido.Content.Headers.ContentType = new MediaTypeHeaderValue(tipo);
        pedido.Headers.Add("x-upsert", "false");
        using var respuesta = await Enviar(pedido, ct);
        if (respuesta.StatusCode == HttpStatusCode.Conflict) return false;
        if (respuesta.StatusCode == HttpStatusCode.BadRequest)
        {
            // Algunas versiones de Storage responden 400 para un objeto que ya existe.
            if (await Huella(bucket, ruta, ct) is not null) return false;
        }
        respuesta.EnsureSuccessStatusCode();
        return true;
    }

    public async Task<string?> Huella(string bucket, string ruta, CancellationToken ct)
    {
        using var pedido = Crear(HttpMethod.Get, $"object/authenticated/{ClaveObjeto(bucket, ruta)}");
        using var respuesta = await Enviar(pedido, ct);
        if (respuesta.StatusCode is HttpStatusCode.NotFound or HttpStatusCode.BadRequest) return null;
        respuesta.EnsureSuccessStatusCode();
        if (respuesta.Content.Headers.ContentLength > InventarioSql.MaximoImagen) return "";
        await using var contenido = await respuesta.Content.ReadAsStreamAsync(ct);
        using var hash = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
        var bytes = new byte[16 * 1024];
        int total = 0;
        int leido;
        while ((leido = await contenido.ReadAsync(bytes, ct)) > 0)
        {
            total += leido;
            if (total > InventarioSql.MaximoImagen) return "";
            hash.AppendData(bytes, 0, leido);
        }
        return Convert.ToHexString(hash.GetHashAndReset());
    }

    public async Task<Uri> Firmar(string bucket, string ruta, CancellationToken ct)
    {
        using var pedido = Crear(HttpMethod.Post, $"object/sign/{ClaveObjeto(bucket, ruta)}");
        pedido.Content = JsonContent.Create(new { expiresIn = 120, });
        using var respuesta = await Enviar(pedido, ct);
        respuesta.EnsureSuccessStatusCode();
        var json = await respuesta.Content.ReadFromJsonAsync<JsonElement>(ct);
        var firmada = json.TryGetProperty("signedURL", out var url) ? url.GetString() : null;
        var prefijo = $"/object/sign/{ClaveObjeto(bucket, ruta)}?token=";
        if (firmada is null || !firmada.StartsWith(prefijo, StringComparison.Ordinal) ||
            firmada.Length == prefijo.Length)
            throw new HttpRequestException("Storage no devolvió una URL firmada válida.");
        return new Uri(client.BaseAddress!, firmada.TrimStart('/'));
    }

    public async Task<byte[]> Leer(string bucket, string ruta, CancellationToken ct)
    {
        using var pedido = Crear(HttpMethod.Get, $"object/authenticated/{ClaveObjeto(bucket, ruta)}");
        using var respuesta = await Enviar(pedido, ct);
        respuesta.EnsureSuccessStatusCode();
        if (respuesta.Content.Headers.ContentLength > InventarioSql.MaximoImagen)
            throw new HttpRequestException("El documento supera el límite permitido.");
        return await respuesta.Content.ReadAsByteArrayAsync(ct);
    }

    public async Task Borrar(string bucket, string ruta, CancellationToken ct)
    {
        using var pedido = Crear(HttpMethod.Delete, $"object/{Uri.EscapeDataString(bucket)}");
        pedido.Content = JsonContent.Create(new { prefixes = new[] { ruta } });
        using var respuesta = await Enviar(pedido, ct);
        if (respuesta.StatusCode != HttpStatusCode.NotFound) respuesta.EnsureSuccessStatusCode();
    }

    private async Task<HttpResponseMessage> Enviar(HttpRequestMessage pedido, CancellationToken ct)
    {
        try { return await client.SendAsync(pedido, ct); }
        catch (OperationCanceledException e) when (!ct.IsCancellationRequested)
        {
            throw new HttpRequestException("Storage no respondió a tiempo.", e);
        }
    }

    private HttpRequestMessage Crear(HttpMethod metodo, string ruta)
    {
        var pedido = new HttpRequestMessage(metodo, ruta);
        if (clave?.StartsWith("eyJ", StringComparison.Ordinal) == true)
            pedido.Headers.Authorization = new AuthenticationHeaderValue("Bearer", clave);
        pedido.Headers.Add("apikey", clave);
        return pedido;
    }

    private static string ClaveObjeto(string bucket, string ruta) =>
        Uri.EscapeDataString(bucket) + "/" + string.Join('/', ruta.Split('/').Select(Uri.EscapeDataString));
}
