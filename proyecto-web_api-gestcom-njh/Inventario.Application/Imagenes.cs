namespace Inventario.Application;

public interface IImagenes
{
    Task<Respuesta> Listar(string uid, long producto, CancellationToken ct);
    Task<Respuesta> Url(string uid, long producto, long imagen, CancellationToken ct);
    Task<Respuesta> Cargar(string uid, long producto, Guid carga, byte[] contenido, CancellationToken ct);
    Task<Respuesta> Retirar(string uid, long producto, long imagen, CancellationToken ct);
    Task Conciliar(CancellationToken ct);
}

public interface IImagenStorage
{
    string? Bucket { get; }
    string Referencia(string bucket, string ruta) => $"{bucket}/{ruta}";
    (string Bucket, string Ruta) Ubicacion(string referencia)
    {
        int separador = referencia.IndexOf('/');
        if (separador <= 0 || separador == referencia.Length - 1)
            throw new HttpRequestException("Referencia de almacenamiento inválida.");
        return (referencia[..separador], referencia[(separador + 1)..]);
    }
    Task<bool> Subir(string bucket, string ruta, byte[] contenido, string tipo, CancellationToken ct);
    Task<string?> Huella(string bucket, string ruta, CancellationToken ct);
    Task<Uri> Firmar(string bucket, string ruta, CancellationToken ct);
    Task<byte[]> Leer(string bucket, string ruta, CancellationToken ct);
    Task Borrar(string bucket, string ruta, CancellationToken ct);
}
