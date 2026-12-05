using System.Data;
using Inventario.Application;
using Microsoft.Data.SqlClient;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed partial class InventarioSql
{
    public async Task<Respuesta> GestionCatalogo(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Catalogo) is { } error) return error;
        bool gestionarCategorias = acceso.Permisos.Any(p => p.StartsWith("CATEGORIA.") || p.StartsWith("ATRIBUTO."));
        var categorias = await db.Set<Categoria>().Where(x => gestionarCategorias || x.EstaActiva)
            .OrderBy(x => x.Nombre).ToArrayAsync(ct);
        var atributos = await db.Set<Atributo>().OrderBy(x => x.Nombre).ToArrayAsync(ct);
        var vinculados = await db.Set<CategoriaAtributo>().Where(x => categorias.Select(c => c.IdCategoria).Contains(x.IdCategoria))
            .ToArrayAsync(ct);
        var inactivos = acceso.Permisos.Contains("PRODUCTO.CAMBIAR_ESTADO") ? await db.Set<Producto>()
            .Where(p => !p.EstaActivo).OrderBy(p => p.Nombre).Select(p => new { p.IdProducto, p.Nombre, p.Sku }).ToListAsync(ct) : [];
        return new(200, new { categorias, atributos = gestionarCategorias ? atributos : [], vinculados = vinculados.Select(v => new
        {
            v.IdCategoria, v.IdAtributo, v.EsObligatorio,
            atributos.Single(a => a.IdAtributo == v.IdAtributo).Nombre,
            atributos.Single(a => a.IdAtributo == v.IdAtributo).TipoDato
        }), inactivos });
    }

    public async Task<Respuesta> GestionProducto(string uid, long producto, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Catalogo) is { } error) return error;
        var fila = await db.Set<Producto>().SingleOrDefaultAsync(p => p.IdProducto == producto, ct);
        if (fila is null || !fila.EstaActivo && !acceso.Permisos.Contains("PRODUCTO.CAMBIAR_ESTADO"))
            return Respuesta.Error(404, "PRODUCTO_NO_ENCONTRADO");
        var valores = await (from pa in db.Set<ProductoAtributo>()
            join a in db.Set<Atributo>() on pa.IdAtributo equals a.IdAtributo
            where pa.IdProducto == producto
            orderby a.Nombre
            select new { a.IdAtributo, a.Nombre, pa.Valor }).ToArrayAsync(ct);
        return new(200, new { fila.IdProducto, fila.IdCategoria, fila.Sku, fila.Nombre, fila.PrecioVenta,
            stockMinimo = acceso.Permisos.Contains(Permisos.Stock) || acceso.Permisos.Contains("PRODUCTO.EDITAR") ? fila.StockMinimo : (int?)null,
            activo = fila.EstaActivo, atributos = valores });
    }

    public async Task<Respuesta> EditarProducto(string uid, long producto, NuevoProducto datos, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("PRODUCTO.EDITAR") is { } error) return error;
        var fila = await BloquearProducto(producto, ct);
        if (fila is null) return Respuesta.Error(404, "PRODUCTO_NO_ENCONTRADO");
        if (await ValidarProducto(datos, ct, fila.PrecioVenta) is { } invalido) return invalido;
        await db.Set<ProductoAtributo>().Where(v => v.IdProducto == producto).ExecuteDeleteAsync(ct);
        try
        {
            await db.Set<Producto>().Where(p => p.IdProducto == producto).ExecuteUpdateAsync(p => p
                .SetProperty(x => x.IdCategoria, datos.IdCategoria)
                .SetProperty(x => x.Sku, datos.Sku.Trim().ToUpperInvariant())
                .SetProperty(x => x.Nombre, Normalizar(datos.Nombre)!)
                .SetProperty(x => x.PrecioVenta, datos.PrecioVenta!.Value)
                .SetProperty(x => x.StockMinimo, datos.StockMinimo), ct);
        }
        catch (SqlException e) when (Duplicado(e)) { return Respuesta.Error(409, "SKU_DUPLICADO"); }
        db.AddRange((datos.Atributos ?? []).Select(v => new ProductoAtributo(producto, v.IdAtributo, datos.IdCategoria, v.Valor.Trim())));
        Auditar(acceso.IdUsuario, "EDITAR_PRODUCTO", "PRODUCTO", producto.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(200, new { idProducto = producto });
    }

    public async Task<Respuesta> CambiarEstadoProducto(string uid, long producto, bool activo, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("PRODUCTO.CAMBIAR_ESTADO") is { } error) return error;
        var fila = await BloquearProducto(producto, ct);
        if (fila is null) return Respuesta.Error(404, "PRODUCTO_NO_ENCONTRADO");
        if (fila.EstaActivo != activo)
        {
            if (activo && !await db.Set<Categoria>().AnyAsync(c => c.IdCategoria == fila.IdCategoria && c.EstaActiva, ct))
                return Respuesta.Error(409, "CATEGORIA_NO_DISPONIBLE");
            db.Entry(fila).CurrentValues.SetValues(fila with { EstaActivo = activo });
            Auditar(acceso.IdUsuario, activo ? "ACTIVAR_PRODUCTO" : "DESACTIVAR_PRODUCTO", "PRODUCTO", producto.ToString());
            await db.SaveChangesAsync(ct);
        }
        await transaccion.CommitAsync(ct);
        return new(200, new { idProducto = producto, activo });
    }

    public async Task<Respuesta> EditarCategoria(string uid, short categoria, NuevaCategoria datos, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("CATEGORIA.EDITAR") is { } error) return error;
        if (!TextoRequerido(datos.Nombre, 150)) return Invalido();
        var fila = await db.Set<Categoria>().FindAsync([categoria], ct);
        if (fila is null) return Respuesta.Error(404, "CATEGORIA_NO_ENCONTRADA");
        db.Entry(fila).CurrentValues.SetValues(fila with { Nombre = Normalizar(datos.Nombre)! });
        Auditar(acceso.IdUsuario, "EDITAR_CATEGORIA", "CATEGORIA", categoria.ToString());
        try { await db.SaveChangesAsync(ct); }
        catch (DbUpdateException e) when (Duplicado(e)) { return Respuesta.Error(409, "CATEGORIA_DUPLICADA"); }
        return new(200, new { idCategoria = categoria });
    }

    public async Task<Respuesta> CambiarEstadoCategoria(string uid, short categoria, bool activo, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("CATEGORIA.CAMBIAR_ESTADO") is { } error) return error;
        var fila = await db.Set<Categoria>().FindAsync([categoria], ct);
        if (fila is null) return Respuesta.Error(404, "CATEGORIA_NO_ENCONTRADA");
        if (!activo && await db.Set<Producto>().AnyAsync(p => p.IdCategoria == categoria && p.EstaActivo, ct))
            return Respuesta.Error(409, "CATEGORIA_CON_PRODUCTOS_ACTIVOS");
        if (fila.EstaActiva != activo)
        {
            db.Entry(fila).CurrentValues.SetValues(fila with { EstaActiva = activo });
            Auditar(acceso.IdUsuario, activo ? "ACTIVAR_CATEGORIA" : "DESACTIVAR_CATEGORIA", "CATEGORIA", categoria.ToString());
            await db.SaveChangesAsync(ct);
        }
        await transaccion.CommitAsync(ct);
        return new(200, new { idCategoria = categoria, activo });
    }

    public async Task<Respuesta> GuardarAtributo(string uid, int? atributo, DatosAtributo datos, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(atributo is null ? "ATRIBUTO.CREAR" : "ATRIBUTO.EDITAR") is { } error) return error;
        if (!TextoRequerido(datos.Nombre, 150) || datos.TipoDato is not ("CADENA" or "ENTERO" or "DECIMAL" or "BOOLEANO" or "FECHA"))
            return Invalido();
        Atributo fila;
        if (atributo is int id)
        {
            var actual = await db.Set<Atributo>().FindAsync([id], ct);
            if (actual is null) return Respuesta.Error(404, "ATRIBUTO_NO_ENCONTRADO");
            if (actual.TipoDato != datos.TipoDato && await db.Set<ProductoAtributo>().AnyAsync(v => v.IdAtributo == id, ct))
                return Respuesta.Error(409, "ATRIBUTO_CON_VALORES");
            fila = actual;
            db.Entry(fila).CurrentValues.SetValues(fila with { Nombre = Normalizar(datos.Nombre)!, TipoDato = datos.TipoDato });
        }
        else
        {
            fila = new Atributo(0, Normalizar(datos.Nombre)!, datos.TipoDato);
            db.Add(fila);
        }
        try { await db.SaveChangesAsync(ct); }
        catch (DbUpdateException e) when (Duplicado(e)) { return Respuesta.Error(409, "ATRIBUTO_DUPLICADO"); }
        var codigo = atributo is null ? "CREAR_ATRIBUTO" : "EDITAR_ATRIBUTO";
        Auditar(acceso.IdUsuario, codigo, "ATRIBUTO", fila.IdAtributo.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(atributo is null ? 201 : 200, fila);
    }

    public async Task<Respuesta> VincularAtributo(string uid, short categoria, int atributo, VínculoAtributo? datos, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(datos is null ? "CATEGORIA.RETIRAR_ATRIBUTO" : "CATEGORIA.ASIGNAR_ATRIBUTO") is { } error) return error;
        await Bloquear($"atributos:{categoria}", ct);
        if (!await db.Set<Categoria>().AnyAsync(c => c.IdCategoria == categoria, ct) ||
            !await db.Set<Atributo>().AnyAsync(a => a.IdAtributo == atributo, ct))
            return Respuesta.Error(404, "CATEGORIA_O_ATRIBUTO_NO_ENCONTRADO");
        var vinculo = await db.Set<CategoriaAtributo>().FindAsync([categoria, atributo], ct);
        if (datos is null)
        {
            if (vinculo is null) return new(200, new { idCategoria = categoria, idAtributo = atributo });
            if (await db.Set<ProductoAtributo>().AnyAsync(v => v.IdCategoria == categoria && v.IdAtributo == atributo, ct))
                return Respuesta.Error(409, "ATRIBUTO_CON_VALORES");
            db.Remove(vinculo);
        }
        else
        {
            if (datos.Obligatorio && await db.Set<Producto>().AnyAsync(p => p.IdCategoria == categoria &&
                !db.Set<ProductoAtributo>().Any(v => v.IdProducto == p.IdProducto && v.IdAtributo == atributo), ct))
                return Respuesta.Error(409, "PRODUCTOS_SIN_ATRIBUTO");
            if (vinculo is null) db.Add(new CategoriaAtributo(categoria, atributo, datos.Obligatorio));
            else db.Entry(vinculo).CurrentValues.SetValues(vinculo with { EsObligatorio = datos.Obligatorio });
        }
        Auditar(acceso.IdUsuario, datos is null ? "RETIRAR_ATRIBUTO" : "ASIGNAR_ATRIBUTO", "CATEGORIA", categoria.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(200, new { idCategoria = categoria, idAtributo = atributo });
    }

    private Task<Producto?> BloquearProducto(long producto, CancellationToken ct) =>
        db.Set<Producto>().FromSqlInterpolated(
            $"SELECT * FROM dbo.PRODUCTO WITH (UPDLOCK, ROWLOCK) WHERE id_producto = {producto}").SingleOrDefaultAsync(ct);
}
