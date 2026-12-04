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
    Task<bool> Subir(string bucket, string ruta, byte[] contenido, string tipo, CancellationToken ct);
    Task<string?> Huella(string bucket, string ruta, CancellationToken ct);
    Task<Uri> Firmar(string bucket, string ruta, CancellationToken ct);
    Task<byte[]> Leer(string bucket, string ruta, CancellationToken ct);
    Task Borrar(string bucket, string ruta, CancellationToken ct);
}
