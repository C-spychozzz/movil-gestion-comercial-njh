namespace Inventario.Infrastructure;

internal sealed record EstadoUsuario(short IdEstadoUsuario, string Codigo);
internal sealed record Usuario(int IdUsuario, string UidFirebase, short IdEstadoUsuario,
    string? Nombres, string? Apellidos)
{
    public string? NombreUsuario { get; init; }
    public string? NombreVisible { get; init; }
    public string NombreParaMostrar { get; private set; } = null!;
}
internal sealed record Rol(short IdRol, string Codigo, bool EstaActivo);
internal sealed record Permiso(int IdPermiso, string Codigo, bool EstaActivo);
internal sealed record OpcionMenu(short IdOpcionMenu, string Codigo, short Orden, bool RequiereConexion, bool EstaActiva);
internal sealed record OpcionMenuPermiso(short IdOpcionMenu, int IdPermiso);
internal sealed record UsuarioRol(int IdUsuario, short IdRol);
internal sealed record RolPermiso(short IdRol, int IdPermiso);
internal sealed record InicializacionNegocio(short IdInicializacion, int IdUsuarioPropietario, short? IdNegocio, DateTime? CompletadaEnUtc);
internal sealed record Auditoria(int IdUsuario, string Accion, string Recurso, string IdRecurso, DateTime FechaHoraUtc)
{
    public long IdEvento { get; init; }
}
internal sealed record Negocio(short IdNegocio, string NombreComercial, string? DireccionFisica,
    NetTopologySuite.Geometries.Point? Ubicacion, string? NumCelular)
{
    public string? NombrePropietario { get; init; }
    public string? Ruc { get; init; }
    public string? EnlaceWhatsapp { get; init; }
    public string? LogotipoUrl { get; init; }

    public object ParaAndroid() => new
    {
        IdNegocio, NombreComercial, DireccionFisica, Celular = NumCelular,
        Latitud = Ubicacion is null ? (decimal?)null : Math.Round((decimal)Ubicacion.Y, 6),
        Longitud = Ubicacion is null ? (decimal?)null : Math.Round((decimal)Ubicacion.X, 6)
    };
}
internal sealed record Categoria(string Nombre, bool EstaActiva)
{
    public short IdCategoria { get; init; }
}
internal sealed record Atributo(int IdAtributo, string Nombre, string TipoDato);
internal sealed record CategoriaAtributo(short IdCategoria, int IdAtributo, bool EsObligatorio);
internal sealed record Producto(short IdCategoria, string Sku, string Nombre, decimal PrecioVenta, int StockMinimo, bool EstaActivo)
{
    public long IdProducto { get; init; }
    public int StockActual { get; set; }
    public long RevisionStock { get; set; }
    public string UnidadMedida { get; init; } = "NIU";
    public string CodigoAfectacionIgv { get; init; } = "10";
    public string? Descripcion { get; init; }
}
internal sealed record ProductoAtributo(long IdProducto, int IdAtributo, short IdCategoria, string Valor);
internal sealed record ProductoImagen(long IdImagen, long IdProducto, int IdUsuarioCarga, Guid IdCarga,
    string HuellaContenido, string Estado, DateTime ActualizadaEnUtc, string Bucket, string RutaObjeto);
internal sealed record ConceptoKardex(short IdConceptoKardex, string Codigo, string TipoMovimiento, bool EstaActivo)
{
    public bool RequiereDetalleVenta { get; init; }
}
internal sealed record OperacionMovil(Guid IdOperacionMovil, string HuellaSolicitud);
internal sealed record Movimiento(long IdProducto, int IdUsuario, short IdConceptoKardex, Guid IdOperacionMovil,
    int Cantidad, int StockResultante, long RevisionStockResultante, string? Motivo, long? IdKardexReferencia, DateTime FechaHoraUtc)
{
    public long IdKardex { get; init; }
    public long? IdDetalleVenta { get; init; }
}

internal sealed record MetodoPago(short IdMetodoPago, string Nombre, string? Descripcion, bool EstaActivo);
internal sealed record TipoDocumento(short IdTipoDocumento, string CodigoSunat, string Nombre, string Abreviatura,
    string? Descripcion, bool EstaActivo);
internal sealed record Cliente(int IdCliente, string? Nombres, string? Apellidos, string? RazonSocial);
internal sealed record ClienteDocumento(long IdClienteDocumento, int IdCliente, short IdTipoDocumento, string NumeroDocumento);
internal sealed record Venta(Guid ClaveIdempotencia, string HuellaSolicitud, int IdUsuario, long? IdClienteDocumento,
    short IdMetodoPago, decimal Total, string EstadoVenta, DateTime FechaHoraVenta)
{
    public int IdVenta { get; init; }
    public DateTime? FechaHoraAnulacion { get; init; }
}

internal sealed record DetalleVenta(int IdVenta, long IdProducto, string SkuProducto, string NombreProducto,
    string? DescripcionProducto, int Cantidad, decimal PrecioUnitarioVenta, decimal Subtotal)
{
    public long IdDetalleVenta { get; init; }
}

internal sealed record ReportePdf(int IdUsuario, Guid IdSolicitud, string TipoReporte, string FiltrosJson,
    string Estado, string Bucket, string RutaObjeto, DateTime SolicitadoEnUtc)
{
    public long IdReportePdf { get; init; }
    public DateTime? GeneradoEnUtc { get; init; }
}

internal sealed record SerieComprobante(short IdNegocio, string AmbienteSunat, string Serie, long UltimoCorrelativo,
    bool EstaActiva)
{
    public short IdSerieComprobante { get; init; }
}

internal sealed record BoletaVenta(short IdSerieComprobante, int IdVenta, long Correlativo, string NombreNegocio,
    string RucNegocio, string DireccionNegocio, string NombreMetodoPago, decimal SubtotalGravado, decimal MontoIgv,
    decimal Total, string BucketArchivos, DateTime FechaHoraEmision, string EstadoComprobante)
{
    public long IdBoletaVenta { get; init; }
    public string? CodigoSunatTipoDocumentoCliente { get; init; }
    public string? NumeroDocumentoCliente { get; init; }
    public string? NombreRazonSocialCliente { get; init; }
    public string? RutaPdfStorage { get; init; }
    public string? RutaXmlFirmadoStorage { get; init; }
    public string? RutaCdrStorage { get; init; }
    public string? CodigoRespuestaSunat { get; init; }
    public string? MensajeRespuestaSunat { get; init; }
    public string? TicketSunat { get; init; }
    public DateTime? FechaHoraEnvioSunat { get; init; }
    public DateTime? FechaHoraRespuestaSunat { get; init; }
}

internal sealed record DetalleBoletaVenta(long IdBoletaVenta, int IdVenta, long IdDetalleVenta,
    string? CodigoProducto, string DescripcionItem, string UnidadMedida, decimal Cantidad,
    decimal ValorUnitario, decimal PrecioUnitario, string CodigoAfectacionIgv, decimal PorcentajeIgvAplicado,
    decimal MontoIgv, decimal SubtotalGravado, decimal TotalLinea)
{
    public long IdDetalleBoletaVenta { get; init; }
}
