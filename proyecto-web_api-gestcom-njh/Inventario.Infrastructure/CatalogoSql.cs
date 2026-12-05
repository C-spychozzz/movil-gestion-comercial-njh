using System.Data;
using System.Globalization;
using Inventario.Application;
using Microsoft.Data.SqlClient;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed partial class InventarioSql
{
    public async Task<Respuesta> Categorias(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Catalogo) is { } error) return error;
        return new(200, await db.Set<Categoria>().Where(c => c.EstaActiva).OrderBy(c => c.Nombre).ToListAsync(ct));
    }

    public async Task<Respuesta> Catalogo(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Catalogo) is { } error) return error;
        var stock = acceso.Permisos.Contains(Permisos.Stock);
        var imagenes = acceso.Permisos.Contains("IMAGEN.CONSULTAR");
        var consulta = from p in db.Set<Producto>()
                       join c in db.Set<Categoria>() on p.IdCategoria equals c.IdCategoria
                       orderby p.IdProducto
                       select new ProductoCatalogo(p.IdProducto, p.Sku, p.Nombre, new(c.IdCategoria, c.Nombre), p.PrecioVenta,
                           p.EstaActivo, stock ? p.StockActual : null, stock ? p.RevisionStock : null, stock ? p.StockMinimo : null,
                           imagenes ? db.Set<ProductoImagen>().Where(i => i.IdProducto == p.IdProducto && i.Estado == "CONFIRMADA")
                               .Min(i => (long?)i.IdImagen) : null);
        return new(200, new CatalogoAutorizado(stock, imagenes, await consulta.ToListAsync(ct)));
    }

    public async Task<Respuesta> CrearCategoria(string uid, NuevaCategoria entrada, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("CATEGORIA.CREAR") is { } error) return error;
        if (!TextoRequerido(entrada.Nombre, 150)) return Invalido();
        var categoria = new Categoria(Normalizar(entrada.Nombre)!, true);
        db.Add(categoria);
        try { await db.SaveChangesAsync(ct); }
        catch (DbUpdateException e) when (Duplicado(e)) { return Respuesta.Error(409, "CATEGORIA_DUPLICADA"); }
        return new(201, categoria);
    }

    public async Task<Respuesta> CrearProducto(string uid, NuevoProducto entrada, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(IsolationLevel.Serializable, ct);
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("PRODUCTO.CREAR") is { } error) return error;
        if (await ValidarProducto(entrada, ct) is { } invalido) return invalido;
        var valores = entrada.Atributos ?? [];
        var producto = new Producto(entrada.IdCategoria, entrada.Sku.Trim().ToUpperInvariant(), Normalizar(entrada.Nombre)!,
            entrada.PrecioVenta!.Value, entrada.StockMinimo, true);
        db.Add(producto);
        try { await db.SaveChangesAsync(ct); }
        catch (DbUpdateException e) when (Duplicado(e)) { return Respuesta.Error(409, "SKU_DUPLICADO"); }
        db.AddRange(valores.Select(v => new ProductoAtributo(producto.IdProducto, v.IdAtributo, producto.IdCategoria, Normalizar(v.Valor)!)));
        Auditar(acceso.IdUsuario, "CREAR_PRODUCTO", "PRODUCTO", producto.IdProducto.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(201, new { producto.IdProducto, producto.IdCategoria, producto.Sku, producto.Nombre, producto.PrecioVenta,
            producto.StockMinimo, activo = true });
    }

    private async Task<Respuesta?> ValidarProducto(NuevoProducto entrada, CancellationToken ct, decimal? precioAnterior = null)
    {
        if (!TextoRequerido(entrada.Nombre, 150) || !ValidacionCampos.Sku(entrada.Sku) ||
             entrada.StockMinimo < 0 || entrada.PrecioVenta is not decimal precio || precio < 0 ||
             (precio > 9999.99m && precio != precioAnterior) || decimal.Round(precio, 2) != precio) return Invalido();
        if (!await db.Set<Categoria>().AnyAsync(c => c.IdCategoria == entrada.IdCategoria && c.EstaActiva, ct))
            return Respuesta.Error(409, "CATEGORIA_NO_DISPONIBLE");
        var valores = entrada.Atributos ?? [];
        var definiciones = await (from ca in db.Set<CategoriaAtributo>()
            join a in db.Set<Atributo>() on ca.IdAtributo equals a.IdAtributo
            where ca.IdCategoria == entrada.IdCategoria
            select new { a.IdAtributo, a.TipoDato, ca.EsObligatorio }).ToDictionaryAsync(a => a.IdAtributo, ct);
        if (valores.Any(x => x is null) || valores.Select(x => x.IdAtributo).Distinct().Count() != valores.Length ||
            definiciones.Values.Any(x => x.EsObligatorio && valores.All(v => v.IdAtributo != x.IdAtributo)) ||
            valores.Any(v => !definiciones.TryGetValue(v.IdAtributo, out var a) || !ValorValido(v.Valor, a.TipoDato)))
            return Respuesta.Error(400, "ATRIBUTOS_INVALIDOS");
        return null;
    }

    private static bool Duplicado(Exception e) => (e as SqlException ?? e.InnerException as SqlException) is { Number: 2601 or 2627 };

    private static bool ValorValido(string? valor, string tipo)
    {
        if (!TextoRequerido(valor, 500)) return false;
        var texto = Normalizar(valor)!;
        return tipo switch
        {
            "CADENA" => true,
            "ENTERO" => System.Text.RegularExpressions.Regex.IsMatch(texto, @"\A-?[0-9]+\z") &&
                int.TryParse(texto, NumberStyles.AllowLeadingSign, CultureInfo.InvariantCulture, out _),
            "DECIMAL" => System.Text.RegularExpressions.Regex.IsMatch(texto, @"\A-?[0-9]+(?:\.[0-9]+)?\z") &&
                decimal.TryParse(texto, NumberStyles.AllowLeadingSign | NumberStyles.AllowDecimalPoint,
                CultureInfo.InvariantCulture, out _),
            "BOOLEANO" => texto is "true" or "false",
            "FECHA" => DateOnly.TryParseExact(texto, "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out _),
            _ => false
        };
    }
}
