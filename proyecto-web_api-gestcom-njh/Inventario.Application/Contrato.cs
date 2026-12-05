namespace Inventario.Application;

using System.Text.Json.Serialization;
using System.Text.RegularExpressions;

public record Identidad(string Uid, string? Correo, bool CorreoVerificado);
public record Vinculo(string? Nombres, string? Apellidos)
{
    private const string Letras = "[A-Za-zÁÉÍÓÚáéíóúÜüÑñ]+";
    private const string Particula = "(?:(?:[Dd]e(?: [Ll](?:a|os|as))?|[Dd]el|[Ll](?:a|os|as)|[Ss]an(?:ta|to)?) )?";
    private const string Apellido = Particula + Letras + "(?:-" + Particula + Letras + ")?";
    private static readonly Regex FormatoNombres = new(@"\A" + Letras + "(?:[ -]" + Letras + @")?\z");
    private static readonly Regex FormatoApellidos = new(@"\A" + Apellido + "(?: " + Apellido + @")?\z");

    public Vinculo? Normalizar(bool canonico = false)
    {
        var nombres = canonico ? ValidacionCampos.Normalizar(Nombres) : Nombres?.Trim();
        var apellidos = canonico ? ValidacionCampos.Normalizar(Apellidos) : Apellidos?.Trim();
        return nombres is { Length: >= 2 and <= 35 } && apellidos is { Length: >= 2 and <= 80 } &&
            FormatoNombres.IsMatch(nombres) && FormatoApellidos.IsMatch(apellidos)
            ? new(nombres, apellidos) : null;
    }
}
public record SeleccionRol(string Codigo, string[] Permisos);
public record Configuracion(string NombreComercial, SeleccionRol[] Roles,
    string? DireccionFisica, decimal? Latitud, decimal? Longitud, string? Celular = null);
public record NuevaCategoria(string Nombre);
public record ValorAtributo(int IdAtributo, string Valor);
public record NuevoProducto(short IdCategoria, string Sku, string Nombre, decimal? PrecioVenta,
    int StockMinimo = 0, ValorAtributo[]? Atributos = null);
public record NuevoMovimiento(Guid IdOperacionMovil, long IdProducto, string CodigoConcepto, int Cantidad,
    string? Motivo, long? RevisionStockEsperada, long? IdMovimientoReferencia);
public record LineaVenta(long IdProducto, int Cantidad);
public record NuevaVenta(Guid ClaveIdempotencia, short IdMetodoPago, LineaVenta[] Lineas, long? IdClienteDocumento = null);
public record AnulacionVenta(string Motivo);
public record SolicitudReportePdf(Guid IdSolicitud, string TipoReporte, long? IdProducto, DateOnly? Desde, DateOnly? Hasta);
public record Opcion(string Codigo, short Orden, bool RequiereConexion);
public record StockVigente(int StockConfirmado, long RevisionStock);
public record GestionTrabajador(string Accion, string? Rol);
public record PermisosRol(string[] Permisos);
public record DatosNegocio(string NombreComercial, string? DireccionFisica, decimal? Latitud, decimal? Longitud, string? Celular = null);
public record EstadoRecurso(bool Activo);
public record DatosAtributo(string Nombre, string TipoDato);
public record VínculoAtributo(bool Obligatorio);
public record CategoriaCatalogo(short IdCategoria, string Nombre);
public record ProductoCatalogo(long IdProducto, string Sku, string Nombre, CategoriaCatalogo Categoria, decimal PrecioVenta, bool Activo,
    [property: JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)] int? StockConfirmado,
    [property: JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)] long? RevisionStock,
    [property: JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)] int? StockMinimo,
    [property: JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)] long? IdImagenPrincipal);
public record CatalogoAutorizado(bool ConsultaStock, bool ConsultaImagenes, List<ProductoCatalogo> Productos);
public record Acceso(string Uid, string Estado, string[] Roles, string[] Permisos, Opcion[] OpcionesMenu,
    bool EsPropietarioInicial, bool ConfiguracionInicialCompleta, DateTime? ValidadoEnUtc, DateTime? AccesoLocalHastaUtc);
public record Respuesta(int Estado, object? Datos = null, string? Codigo = null)
{
    public static Respuesta Error(int estado, string codigo, object? datos = null) => new(estado, datos, codigo);
}

public interface IInventario
{
    Task<Respuesta> PrepararBoletaBeta(string uid, int idVenta, CancellationToken ct);
    Task<Respuesta> UrlBoletaBeta(string uid, int idVenta, long idBoleta, string tipo, CancellationToken ct);
    Task<Respuesta> ProcesarBoletaBeta(string uid, int idVenta, long idBoleta, CancellationToken ct);
    Task<Respuesta> GenerarReportePdf(string uid, SolicitudReportePdf entrada, CancellationToken ct);
    Task<Respuesta> UrlReportePdf(string uid, long id, CancellationToken ct);
    Task<Respuesta> RegistrarVenta(string uid, NuevaVenta entrada, CancellationToken ct);
    Task<Respuesta> ConsultarVenta(string uid, int id, CancellationToken ct);
    Task<Respuesta> AnularVenta(string uid, int id, AnulacionVenta entrada, CancellationToken ct);
    Task<Respuesta> MetodosPago(string uid, CancellationToken ct);
    Task<string> EstadoInicial(CancellationToken ct);
    Task<Acceso> ConsultarAcceso(string uid, CancellationToken ct);
    Task<Respuesta> Vincular(Identidad identidad, Vinculo entrada, CancellationToken ct);
    Task<Respuesta> Configurar(string uid, Configuracion entrada, CancellationToken ct);
    Task<Respuesta> Catalogo(string uid, CancellationToken ct);
    Task<Respuesta> Negocio(string uid, CancellationToken ct);
    Task<Respuesta> Categorias(string uid, CancellationToken ct);
    Task<Respuesta> CrearCategoria(string uid, NuevaCategoria entrada, CancellationToken ct);
    Task<Respuesta> CrearProducto(string uid, NuevoProducto entrada, CancellationToken ct);
    Task<Respuesta> Registrar(string uid, NuevoMovimiento entrada, CancellationToken ct);
    Task<Respuesta> Confirmar(string uid, Guid operacion, CancellationToken ct);
    Task<Respuesta> Historial(string uid, long producto, int limite, long? antesDe, CancellationToken ct);
    Task<Respuesta> Trabajadores(string uid, CancellationToken ct);
    Task<Respuesta> RegistrarTrabajador(Identidad identidad, Vinculo entrada, CancellationToken ct);
    Task<Respuesta> RolesDisponibles(string uid, CancellationToken ct);
    Task<Respuesta> RolesEditables(string uid, CancellationToken ct);
    Task<Respuesta> EditarRol(string uid, string codigo, PermisosRol entrada, CancellationToken ct);
    Task<Respuesta> GestionarTrabajador(string uid, int trabajador, GestionTrabajador gestion, CancellationToken ct);
    Task<Respuesta> Dashboard(string uid, CancellationToken ct);
    Task<Respuesta> ReporteStock(string uid, long? producto, long? cursor, int limite, CancellationToken ct);
    Task<Respuesta> ReporteMovimientos(string uid, long? producto, DateOnly? desde, DateOnly? hasta, long? cursor, int limite, CancellationToken ct);
    Task<Respuesta> Eventos(string uid, long? cursor, int limite, CancellationToken ct);
    Task<Respuesta> Evento(string uid, long id, CancellationToken ct);
    Task<Respuesta> EditarNegocio(string uid, DatosNegocio datos, CancellationToken ct);
    Task<Respuesta> GestionCatalogo(string uid, CancellationToken ct);
    Task<Respuesta> GestionProducto(string uid, long producto, CancellationToken ct);
    Task<Respuesta> EditarProducto(string uid, long producto, NuevoProducto datos, CancellationToken ct);
    Task<Respuesta> CambiarEstadoProducto(string uid, long producto, bool activo, CancellationToken ct);
    Task<Respuesta> EditarCategoria(string uid, short categoria, NuevaCategoria datos, CancellationToken ct);
    Task<Respuesta> CambiarEstadoCategoria(string uid, short categoria, bool activo, CancellationToken ct);
    Task<Respuesta> GuardarAtributo(string uid, int? atributo, DatosAtributo datos, CancellationToken ct);
    Task<Respuesta> VincularAtributo(string uid, short categoria, int atributo, VínculoAtributo? datos, CancellationToken ct);
}
