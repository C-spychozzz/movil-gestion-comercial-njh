using System.Security.Cryptography;
using Inventario.Application;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

    public sealed partial class InventarioSql
{
    public const int MaximoImagen = 5 * 1024 * 1024;

    public async Task<Respuesta> Listar(string uid, long producto, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Catalogo, "IMAGEN.CONSULTAR") is { } error) return error;
        if (!await db.Set<Producto>().AnyAsync(p => p.IdProducto == producto && p.EstaActivo, ct))
            return Respuesta.Error(404, "PRODUCTO_NO_ENCONTRADO");
        if (imagenStorage.Bucket is null) return Respuesta.Error(503, "IMAGENES_NO_CONFIGURADAS");
        var ids = await db.Set<ProductoImagen>().Where(i => i.IdProducto == producto && i.Estado == "CONFIRMADA")
            .OrderBy(i => i.IdImagen).Select(i => i.IdImagen).ToArrayAsync(ct);
        var imagenes = new List<object>();
        // No se emiten nuevas URLs a partir del momento en que se reserva el retiro.
        foreach (long id in ids)
        {
            var url = await Firmar(producto, id, ct);
            if (url is not null) imagenes.Add(new { idImagen = id, url });
        }
        return new(200, imagenes);
    }

    public async Task<Respuesta> Url(string uid, long producto, long imagen, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Catalogo, "IMAGEN.CONSULTAR") is { } error) return error;
        if (imagenStorage.Bucket is null) return Respuesta.Error(503, "IMAGENES_NO_CONFIGURADAS");
        var url = await Firmar(producto, imagen, ct);
        return url is null ? Respuesta.Error(404, "IMAGEN_NO_ENCONTRADA") : new(200, new { idImagen = imagen, url });
    }

    private async Task<Uri?> Firmar(long producto, long imagen, CancellationToken ct)
    {
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        await Bloquear($"imagen:{imagen}", ct);
        var fila = await db.Set<ProductoImagen>().AsNoTracking().SingleOrDefaultAsync(i => i.IdProducto == producto &&
            i.IdImagen == imagen && i.Estado == "CONFIRMADA" &&
            db.Set<Producto>().Any(p => p.IdProducto == producto && p.EstaActivo), ct);
        if (fila is null) return null;
        var (bucket, ruta) = imagenStorage.Ubicacion(fila.ReferenciaStorage);
        var url = await imagenStorage.Firmar(bucket, ruta, ct);
        await tx.CommitAsync(ct);
        return url;
    }

    public async Task<Respuesta> Cargar(string uid, long producto, Guid carga, byte[] contenido, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Catalogo, "IMAGEN.CARGAR") is { } error) return error;
        var tipo = TipoImagen(contenido);
        if (carga == Guid.Empty || producto <= 0 || tipo is null || contenido.Length > MaximoImagen)
            return Respuesta.Error(400, "IMAGEN_INVALIDA");
        if (imagenStorage.Bucket is not string bucket) return Respuesta.Error(503, "IMAGENES_NO_CONFIGURADAS");
        var hash = Convert.ToHexString(SHA256.HashData(contenido));
        long id;
        await using (var reserva = await db.Database.BeginTransactionAsync(ct))
        {
            await Bloquear($"carga:{carga:D}", ct);
            var anterior = await db.Set<ProductoImagen>().AsNoTracking().SingleOrDefaultAsync(i => i.IdCarga == carga, ct);
            if (anterior is not null)
            {
                if (anterior.IdUsuarioCarga != acceso.IdUsuario || anterior.IdProducto != producto || anterior.HuellaContenido != hash)
                    return Respuesta.Error(409, "UUID_REUTILIZADO");
                if (anterior.Estado == "CONFIRMADA") return new(200, new { anterior.IdImagen, anterior.IdCarga });
                if (anterior.Estado != "CARGA_PENDIENTE") return Respuesta.Error(409, "CARGA_CERRADA");
                id = anterior.IdImagen;
            }
            else
            {
                var p = await BloquearProducto(producto, ct);
                if (p is null || !p.EstaActivo) return Respuesta.Error(404, "PRODUCTO_NO_ENCONTRADO");
                if (await db.Set<ProductoImagen>().CountAsync(i => i.IdProducto == producto &&
                    (i.Estado == "CONFIRMADA" || i.Estado == "CARGA_PENDIENTE"), ct) >= 8)
                    return Respuesta.Error(409, "LIMITE_IMAGENES");
                var fila = new ProductoImagen(0, producto, acceso.IdUsuario, carga, hash,
                    "CARGA_PENDIENTE", DateTime.UtcNow,
                    imagenStorage.Referencia(bucket, $"productos/{producto}/{carga:D}"));
                db.Add(fila);
                await db.SaveChangesAsync(ct);
                id = fila.IdImagen;
                db.Entry(fila).State = EntityState.Detached;
            }
            await reserva.CommitAsync(ct);
        }
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        await Bloquear($"imagen:{id}", ct);
        var i = await db.Set<ProductoImagen>().SingleAsync(i => i.IdImagen == id, ct);
        if (i.Estado == "CONFIRMADA") return new(200, new { i.IdImagen, i.IdCarga });
        if (i.Estado != "CARGA_PENDIENTE") return Respuesta.Error(409, "CARGA_CERRADA");
        var (bucketObjeto, ruta) = imagenStorage.Ubicacion(i.ReferenciaStorage);
        var enviado = await imagenStorage.Subir(bucketObjeto, ruta, contenido, tipo, ct);
        if (!enviado && await imagenStorage.Huella(bucketObjeto, ruta, ct) != hash)
            return Respuesta.Error(409, "OBJETO_DISTINTO");
        db.Entry(i).CurrentValues.SetValues(i with { Estado = "CONFIRMADA", ActualizadaEnUtc = DateTime.UtcNow });
        Auditar(acceso.IdUsuario, "CARGAR_IMAGEN", "PRODUCTO_IMAGEN", id.ToString());
        await db.SaveChangesAsync(ct);
        await tx.CommitAsync(ct);
        return new(201, new { i.IdImagen, i.IdCarga });
    }

    public async Task<Respuesta> Retirar(string uid, long producto, long imagen, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Catalogo, "IMAGEN.RETIRAR") is { } error) return error;
        await using (var reserva = await db.Database.BeginTransactionAsync(ct))
        {
            await Bloquear($"imagen:{imagen}", ct);
            var i = await db.Set<ProductoImagen>().SingleOrDefaultAsync(i => i.IdImagen == imagen && i.IdProducto == producto, ct);
            if (i is null || i.Estado is "CARGA_PENDIENTE" or "ABANDONADA")
                return Respuesta.Error(404, "IMAGEN_NO_ENCONTRADA");
            if (i.Estado == "RETIRADA") return new(200, new { idImagen = imagen, estado = "RETIRADA" });
            if (i.Estado == "CONFIRMADA")
            {
                db.Entry(i).CurrentValues.SetValues(i with { Estado = "RETIRO_PENDIENTE", ActualizadaEnUtc = DateTime.UtcNow });
                Auditar(acceso.IdUsuario, "RETIRAR_IMAGEN", "PRODUCTO_IMAGEN", imagen.ToString());
                await db.SaveChangesAsync(ct);
            }
            db.Entry(i).State = EntityState.Detached;
            await reserva.CommitAsync(ct);
        }
        if (imagenStorage.Bucket is null) return new(202, new { idImagen = imagen, estado = "RETIRO_PENDIENTE" });
        try
        {
            await Limpiar(imagen, DateTime.UtcNow, ct);
            return new(200, new { idImagen = imagen, estado = "RETIRADA" });
        }
        catch (HttpRequestException) { return new(202, new { idImagen = imagen, estado = "RETIRO_PENDIENTE" }); }
    }

    public async Task Conciliar(CancellationToken ct)
    {
        if (imagenStorage.Bucket is null) return;
        var vencimiento = DateTime.UtcNow.AddHours(-24);
        var pendientes = await db.Set<ProductoImagen>().Where(i => i.Estado == "RETIRO_PENDIENTE" ||
            i.Estado == "CARGA_PENDIENTE" && i.ActualizadaEnUtc < vencimiento)
            .OrderBy(i => i.ActualizadaEnUtc).Take(30).Select(i => i.IdImagen).ToArrayAsync(ct);
        foreach (long id in pendientes)
        {
            try { await Limpiar(id, vencimiento, ct); }
            catch (HttpRequestException)
            {
                await db.Set<ProductoImagen>().Where(i => i.IdImagen == id && i.Estado == "RETIRO_PENDIENTE")
                    .ExecuteUpdateAsync(s => s.SetProperty(i => i.ActualizadaEnUtc, DateTime.UtcNow), ct);
            }
        }
    }

    private async Task Limpiar(long id, DateTime vencimiento, CancellationToken ct)
    {
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        await Bloquear($"imagen:{id}", ct);
        var i = await db.Set<ProductoImagen>().SingleAsync(i => i.IdImagen == id, ct);
        try
        {
            bool abandono = i.Estado == "CARGA_PENDIENTE" && i.ActualizadaEnUtc < vencimiento;
            if (!abandono && i.Estado != "RETIRO_PENDIENTE") return;
            var (bucket, ruta) = imagenStorage.Ubicacion(i.ReferenciaStorage);
            if (!abandono || await imagenStorage.Huella(bucket, ruta, ct) == i.HuellaContenido)
                await imagenStorage.Borrar(bucket, ruta, ct);
            db.Entry(i).CurrentValues.SetValues(i with { Estado = abandono ? "ABANDONADA" : "RETIRADA", ActualizadaEnUtc = DateTime.UtcNow });
            await db.SaveChangesAsync(ct);
            await tx.CommitAsync(ct);
        }
        finally { db.Entry(i).State = EntityState.Detached; }
    }

    public static string? TipoImagen(ReadOnlySpan<byte> bytes)
    {
        if (bytes.StartsWith(new byte[]{137, 80, 78, 71, 13, 10, 26, 10})) return "image/png";
        if (bytes.StartsWith(new byte[]{255, 216, 255})) return "image/jpeg";
        return bytes.Length >= 12 && bytes[..4].SequenceEqual("RIFF"u8) && bytes[8..12].SequenceEqual("WEBP"u8) ? "image/webp" : null;
    }
}
