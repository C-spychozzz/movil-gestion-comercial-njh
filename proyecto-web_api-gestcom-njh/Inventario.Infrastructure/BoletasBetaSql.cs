using System.Globalization;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Xml;
using Inventario.Application;
using Microsoft.Data.SqlClient;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed record OpcionesSunatBeta(string? BaseDePrueba, string? RucEmisor, string? CertificadoPfx, string? ClavePfx);

public sealed partial class InventarioSql
{
    private const string SerieBeta = "B001";

    private bool BoletasBetaHabilitadas()
    {
        var conexion = new SqlConnectionStringBuilder(db.Database.GetDbConnection().ConnectionString);
        return conexion.DataSource.Equals(@"(localdb)\MSSQLLocalDB", StringComparison.OrdinalIgnoreCase) &&
            conexion.InitialCatalog.StartsWith("NJH_Reinicio_", StringComparison.Ordinal) &&
            conexion.InitialCatalog.Equals(sunatBeta.BaseDePrueba, StringComparison.Ordinal) &&
            sunatBeta.RucEmisor is { Length: 11 } ruc && ruc.All(char.IsAsciiDigit);
    }

    public async Task<Respuesta> PrepararBoletaBeta(string uid, int idVenta, CancellationToken ct)
    {
        if (!BoletasBetaHabilitadas()) return Respuesta.Error(404, "SUNAT_BETA_NO_HABILITADA");
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Venta) is { } error) return error;
        if (imagenStorage.Bucket is not string bucket) return Respuesta.Error(503, "DOCUMENTOS_NO_CONFIGURADOS");

        BoletaVenta boleta;
        string ruta;
        bool nueva;
        await using (var reserva = await db.Database.BeginTransactionAsync(ct))
        {
            await Bloquear($"anular-venta:{idVenta}", ct);
            var venta = await db.Set<Venta>().SingleOrDefaultAsync(x => x.IdVenta == idVenta &&
                (x.IdUsuario == acceso.IdUsuario || acceso.Permisos.Contains(Permisos.Todos)), ct);
            if (venta is null) return Respuesta.Error(404, "VENTA_NO_ENCONTRADA");
            var anterior = await (from b in db.Set<BoletaVenta>()
                join s in db.Set<SerieComprobante>() on b.IdSerieComprobante equals s.IdSerieComprobante
                where b.IdVenta == idVenta && s.AmbienteSunat == "BETA"
                orderby b.IdBoletaVenta descending
                select b).FirstOrDefaultAsync(ct);
            nueva = anterior is null;
            if (anterior is not null)
            {
                boleta = anterior;
                ruta = RutaBeta(venta, boleta);
            }
            else
            {
                if (venta.EstadoVenta != "REGISTRADA") return Respuesta.Error(409, "VENTA_ANULADA");
                var articulos = await (from d in db.Set<DetalleVenta>()
                    join p in db.Set<Producto>() on d.IdProducto equals p.IdProducto
                    where d.IdVenta == idVenta
                    orderby d.IdDetalleVenta
                    select new { Detalle = d, p.UnidadMedida, p.CodigoAfectacionIgv }).ToArrayAsync(ct);
                if (articulos.Length == 0 || articulos.Any(x => x.CodigoAfectacionIgv != "10" || x.Detalle.Subtotal <= 0))
                    return Respuesta.Error(422, "DATOS_FISCALES_NO_ADMITIDOS");
                var cliente = await (from d in db.Set<ClienteDocumento>()
                    join c in db.Set<Cliente>() on d.IdCliente equals c.IdCliente
                    join t in db.Set<TipoDocumento>() on d.IdTipoDocumento equals t.IdTipoDocumento
                    where d.IdClienteDocumento == venta.IdClienteDocumento
                    select new { t.CodigoSunat, d.NumeroDocumento, Nombre = c.RazonSocial ?? (c.Nombres + " " + c.Apellidos) })
                    .SingleOrDefaultAsync(ct);
                if (cliente is null && venta.Total > 700m) return Respuesta.Error(422, "CLIENTE_REQUERIDO");
                if (cliente is not null && cliente.CodigoSunat != "1") return Respuesta.Error(422, "DATOS_FISCALES_NO_ADMITIDOS");
                var negocio = await db.Set<Negocio>().SingleAsync(ct);
                var pago = await db.Set<MetodoPago>().Where(p => p.IdMetodoPago == venta.IdMetodoPago)
                    .Select(p => p.Nombre).SingleAsync(ct);
                await Bloquear($"serie:beta:{negocio.IdNegocio}:{SerieBeta}", ct);
                var serie = await db.Set<SerieComprobante>().SingleOrDefaultAsync(x => x.IdNegocio == negocio.IdNegocio &&
                    x.AmbienteSunat == "BETA" && x.Serie == SerieBeta, ct);
                if (serie is null)
                {
                    serie = new SerieComprobante(negocio.IdNegocio, "BETA", SerieBeta, 0, true);
                    db.Add(serie);
                    await db.SaveChangesAsync(ct);
                }
                if (!serie.EstaActiva || serie.UltimoCorrelativo >= 99999999)
                    return Respuesta.Error(409, "SERIE_NO_DISPONIBLE");
                long correlativo = serie.UltimoCorrelativo + 1;
                db.Entry(serie).CurrentValues.SetValues(serie with { UltimoCorrelativo = correlativo });
                var bases = articulos.Select(x => decimal.Round(x.Detalle.Subtotal / 1.18m, 2, MidpointRounding.AwayFromZero))
                    .ToArray();
                decimal gravado = bases.Sum();
                boleta = new BoletaVenta(serie.IdSerieComprobante, idVenta, correlativo, "Emisor NJH de prueba",
                    sunatBeta.RucEmisor!, "Domicilio de prueba", pago, gravado, venta.Total - gravado, venta.Total,
                    bucket, DateTime.UtcNow, "PENDIENTE_ENVIO")
                {
                    CodigoSunatTipoDocumentoCliente = cliente?.CodigoSunat,
                    NumeroDocumentoCliente = cliente?.NumeroDocumento,
                    NombreRazonSocialCliente = cliente?.Nombre
                };
                db.Add(boleta);
                await db.SaveChangesAsync(ct);
                for (int i = 0; i < articulos.Length; i++)
                {
                    var item = articulos[i];
                    var d = item.Detalle;
                    db.Add(new DetalleBoletaVenta(boleta.IdBoletaVenta, idVenta, d.IdDetalleVenta, d.SkuProducto,
                        d.NombreProducto, item.UnidadMedida, d.Cantidad, decimal.Round(bases[i] / d.Cantidad, 8),
                        d.PrecioUnitarioVenta, item.CodigoAfectacionIgv, 18m, d.Subtotal - bases[i], bases[i], d.Subtotal));
                }
                Auditar(acceso.IdUsuario, "RESERVAR_BOLETA_BETA", "BOLETA_VENTA", boleta.IdBoletaVenta.ToString());
                await db.SaveChangesAsync(ct);
                ruta = RutaBeta(venta, boleta);
            }
            await reserva.CommitAsync(ct);
        }

        await using var archivo = await db.Database.BeginTransactionAsync(ct);
        await Bloquear($"pdf-boleta-beta:{boleta.IdBoletaVenta}", ct);
        var vigente = await db.Set<BoletaVenta>().AsNoTracking().SingleAsync(x => x.IdBoletaVenta == boleta.IdBoletaVenta, ct);
        if (vigente.RutaPdfStorage is null)
        {
            try
            {
                if (await imagenStorage.Huella(vigente.BucketArchivos, ruta, ct) is null)
                {
                    var filas = await db.Set<DetalleBoletaVenta>().Where(x => x.IdBoletaVenta == vigente.IdBoletaVenta)
                        .OrderBy(x => x.IdDetalleBoletaVenta).ToArrayAsync(ct);
                    var pdf = DocumentosPdf.Crear($"Boleta de prueba {SerieBeta}-{vigente.Correlativo}",
                        ["BETA · SIN VALIDEZ TRIBUTARIA", $"{vigente.NombreNegocio} · RUC {vigente.RucNegocio}",
                         vigente.DireccionNegocio, $"Fecha: {vigente.FechaHoraEmision:yyyy-MM-dd HH:mm} UTC",
                         $"Pago: {vigente.NombreMetodoPago}", $"Gravado: S/ {Soles(vigente.SubtotalGravado)}",
                         $"IGV: S/ {Soles(vigente.MontoIgv)}", $"Total: S/ {Soles(vigente.Total)}"],
                        ["Producto", "Cantidad", "Precio (S/)", "Total (S/)"], [8, 3, 3, 3.3],
                        filas.Select(d => new[] { d.DescripcionItem, d.Cantidad.ToString("0.###", CultureInfo.InvariantCulture),
                            Soles(d.PrecioUnitario), Soles(d.TotalLinea) }));
                    await imagenStorage.Subir(vigente.BucketArchivos, ruta, pdf, "application/pdf", ct);
                }
            }
            catch (HttpRequestException) { return Respuesta.Error(503, "ALMACENAMIENTO_NO_DISPONIBLE"); }
            await db.Set<BoletaVenta>().Where(x => x.IdBoletaVenta == vigente.IdBoletaVenta)
                .ExecuteUpdateAsync(x => x.SetProperty(b => b.RutaPdfStorage, ruta), ct);
        }
        await archivo.CommitAsync(ct);
        return new(nueva ? 201 : 200, new
        {
            vigente.IdBoletaVenta, vigente.IdVenta, serie = SerieBeta, vigente.Correlativo, vigente.EstadoComprobante
        });
    }

    public async Task<Respuesta> UrlBoletaBeta(string uid, int idVenta, long idBoleta, string tipo, CancellationToken ct)
    {
        if (!BoletasBetaHabilitadas()) return Respuesta.Error(404, "SUNAT_BETA_NO_HABILITADA");
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Venta) is { } error) return error;
        var boleta = await (from b in db.Set<BoletaVenta>()
            join s in db.Set<SerieComprobante>() on b.IdSerieComprobante equals s.IdSerieComprobante
            join v in db.Set<Venta>() on b.IdVenta equals v.IdVenta
            where b.IdVenta == idVenta && b.IdBoletaVenta == idBoleta && s.AmbienteSunat == "BETA" &&
                (v.IdUsuario == acceso.IdUsuario || acceso.Permisos.Contains(Permisos.Todos))
            select b).SingleOrDefaultAsync(ct);
        var ruta = tipo switch
        {
            "pdf" => boleta?.RutaPdfStorage,
            "xml" => boleta?.RutaXmlFirmadoStorage,
            "cdr" => boleta?.RutaCdrStorage,
            _ => null
        };
        if (ruta is null) return Respuesta.Error(404, "ARCHIVO_BOLETA_NO_ENCONTRADO");
        try { return new(200, new { url = await imagenStorage.Firmar(boleta!.BucketArchivos, ruta, ct) }); }
        catch (HttpRequestException) { return Respuesta.Error(503, "ALMACENAMIENTO_NO_DISPONIBLE"); }
    }

    private static string RutaBeta(Venta venta, BoletaVenta boleta) =>
        $"documentos/beta/{venta.ClaveIdempotencia:D}/{SerieBeta}-{boleta.Correlativo}.pdf";

    private static string Soles(decimal importe) => importe.ToString("0.00", CultureInfo.InvariantCulture);

    public async Task<Respuesta> ProcesarBoletaBeta(string uid, int idVenta, long idBoleta, CancellationToken ct)
    {
        if (!BoletasBetaHabilitadas()) return Respuesta.Error(404, "SUNAT_BETA_NO_HABILITADA");
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Venta) is { } error) return error;
        BoletaVenta boleta;
        byte[]? xml = null;
        string nombreArchivo;
        string rutaBase;
        await using (var reserva = await db.Database.BeginTransactionAsync(ct))
        {
            await Bloquear($"anular-venta:{idVenta}", ct);
            var fila = await (from b in db.Set<BoletaVenta>()
                join s in db.Set<SerieComprobante>() on b.IdSerieComprobante equals s.IdSerieComprobante
                join v in db.Set<Venta>() on b.IdVenta equals v.IdVenta
                where b.IdVenta == idVenta && b.IdBoletaVenta == idBoleta && s.AmbienteSunat == "BETA" &&
                    (v.IdUsuario == acceso.IdUsuario || acceso.Permisos.Contains(Permisos.Todos))
                select new { Boleta = b, Venta = v, s.Serie }).SingleOrDefaultAsync(ct);
            if (fila is null) return Respuesta.Error(404, "BOLETA_NO_ENCONTRADA");
            boleta = fila.Boleta;
            if (boleta.EstadoComprobante is "ACEPTADO" or "RECHAZADO" or "ANULADO")
                return new(200, EstadoBoleta(boleta));
            nombreArchivo = $"{boleta.RucNegocio}-03-{fila.Serie}-{boleta.Correlativo}";
            rutaBase = $"documentos/beta/{fila.Venta.ClaveIdempotencia:D}/{nombreArchivo}";
            if (boleta.EstadoComprobante is "PENDIENTE_ENVIO" or "ERROR_ENVIO")
            {
                if (fila.Venta.EstadoVenta != "REGISTRADA") return Respuesta.Error(409, "VENTA_ANULADA");
                if (!string.Equals(sunatBeta.RucEmisor, boleta.RucNegocio, StringComparison.Ordinal))
                    return Respuesta.Error(409, "EMISOR_BETA_CAMBIO");
                string rutaXml = rutaBase + ".xml";
                try
                {
                    if (await imagenStorage.Huella(boleta.BucketArchivos, rutaXml, ct) is null)
                    {
                        if (string.IsNullOrWhiteSpace(sunatBeta.CertificadoPfx))
                            return Respuesta.Error(503, "CERTIFICADO_BETA_NO_CONFIGURADO");
                        using var certificado = X509CertificateLoader.LoadPkcs12FromFile(sunatBeta.CertificadoPfx,
                            sunatBeta.ClavePfx, X509KeyStorageFlags.EphemeralKeySet);
                        var detalles = await db.Set<DetalleBoletaVenta>().Where(x => x.IdBoletaVenta == idBoleta)
                            .OrderBy(x => x.IdDetalleBoletaVenta).ToArrayAsync(ct);
                        xml = BoletaUbl.Crear(boleta, fila.Serie, detalles, certificado);
                        if (!await imagenStorage.Subir(boleta.BucketArchivos, rutaXml, xml, "application/xml", ct))
                            xml = await imagenStorage.Leer(boleta.BucketArchivos, rutaXml, ct);
                    }
                    else xml = await imagenStorage.Leer(boleta.BucketArchivos, rutaXml, ct);
                }
                catch (CryptographicException) { return Respuesta.Error(503, "CERTIFICADO_BETA_INVALIDO"); }
                catch (IOException) { return Respuesta.Error(503, "CERTIFICADO_BETA_INVALIDO"); }
                catch (HttpRequestException) { return Respuesta.Error(503, "ALMACENAMIENTO_NO_DISPONIBLE"); }
                var intento = boleta with
                {
                    RutaXmlFirmadoStorage = rutaXml, EstadoComprobante = "CONFIRMACION_PENDIENTE",
                    FechaHoraEnvioSunat = DateTime.UtcNow
                };
                db.Entry(boleta).CurrentValues.SetValues(intento);
                Auditar(acceso.IdUsuario, "ENVIAR_BOLETA_BETA", "BOLETA_VENTA", idBoleta.ToString());
                await db.SaveChangesAsync(ct);
                boleta = intento;
            }
            await reserva.CommitAsync(ct);
        }

        try
        {
            string rutaCdr = rutaBase + ".zip";
            var cdr = await imagenStorage.Huella(boleta.BucketArchivos, rutaCdr, ct) is not null
                ? await imagenStorage.Leer(boleta.BucketArchivos, rutaCdr, ct)
                : xml is not null ? await clienteSunat.Enviar(boleta.RucNegocio, nombreArchivo, xml, ct)
                : await clienteSunat.Conciliar(boleta.RucNegocio, SerieBeta, boleta.Correlativo, ct);
            if (cdr is null || SunatBetaCliente.CodigoCdr(cdr, nombreArchivo) is not string codigo)
                return new(202, EstadoBoleta(boleta));
            await imagenStorage.Subir(boleta.BucketArchivos, rutaCdr, cdr, "application/zip", ct);
            await using var confirmacion = await db.Database.BeginTransactionAsync(ct);
            await Bloquear($"anular-venta:{idVenta}", ct);
            var actual = await db.Set<BoletaVenta>().AsNoTracking().SingleAsync(x => x.IdBoletaVenta == idBoleta, ct);
            if (actual.EstadoComprobante != "CONFIRMACION_PENDIENTE")
                return new(200, EstadoBoleta(actual));
            var final = actual with
            {
                RutaCdrStorage = rutaCdr, CodigoRespuestaSunat = codigo,
                EstadoComprobante = codigo == "0" ? "ACEPTADO" : "RECHAZADO", FechaHoraRespuestaSunat = DateTime.UtcNow
            };
            await db.Set<BoletaVenta>().Where(x => x.IdBoletaVenta == idBoleta).ExecuteUpdateAsync(x =>
                x.SetProperty(b => b.RutaCdrStorage, final.RutaCdrStorage)
                 .SetProperty(b => b.CodigoRespuestaSunat, final.CodigoRespuestaSunat)
                 .SetProperty(b => b.EstadoComprobante, final.EstadoComprobante)
                 .SetProperty(b => b.FechaHoraRespuestaSunat, final.FechaHoraRespuestaSunat), ct);
            Auditar(acceso.IdUsuario, "CONCILIAR_BOLETA_BETA", "BOLETA_VENTA", idBoleta.ToString());
            await db.SaveChangesAsync(ct);
            await confirmacion.CommitAsync(ct);
            return new(200, EstadoBoleta(final));
        }
        catch (Exception e) when (e is HttpRequestException or InvalidDataException or XmlException or FormatException ||
            e is OperationCanceledException && !ct.IsCancellationRequested)
        {
            return new(202, EstadoBoleta(boleta));
        }
    }

    private static object EstadoBoleta(BoletaVenta b) => new
    {
        b.IdBoletaVenta, b.IdVenta, b.Correlativo, b.EstadoComprobante, b.CodigoRespuestaSunat
    };
}
