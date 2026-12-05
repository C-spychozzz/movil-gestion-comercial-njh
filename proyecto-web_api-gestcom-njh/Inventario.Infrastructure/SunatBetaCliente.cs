using System.IO.Compression;
using System.Net.Http.Headers;
using System.Xml;
using System.Xml.Linq;

namespace Inventario.Infrastructure;

public sealed class SunatBetaCliente(HttpClient http)
{
    private static readonly Uri Servicio = new("https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService");
    private static readonly XNamespace Soap = "http://schemas.xmlsoap.org/soap/envelope/";
    private static readonly XNamespace Sunat = "http://service.sunat.gob.pe";
    private static readonly XNamespace Wsse = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd";

    internal async Task<byte[]?> Enviar(string ruc, string archivo, byte[] xml, CancellationToken ct)
    {
        using var zip = new MemoryStream();
        using (var paquete = new ZipArchive(zip, ZipArchiveMode.Create, true))
        {
            var entrada = paquete.CreateEntry(archivo + ".xml");
            entrada.LastWriteTime = new DateTimeOffset(2000, 1, 1, 0, 0, 0, TimeSpan.Zero);
            await using var flujo = entrada.Open();
            await flujo.WriteAsync(xml, ct);
        }
        var respuesta = await Invocar(ruc, "sendBill", ct, new("fileName", archivo + ".zip"),
            new("contentFile", Convert.ToBase64String(zip.ToArray())));
        return Contenido(respuesta?.Element("applicationResponse"));
    }

    internal async Task<byte[]?> Conciliar(string ruc, string serie, long correlativo, CancellationToken ct)
    {
        var respuesta = await Invocar(ruc, "getStatusAR", ct, new("rucComprobante", ruc),
            new("tipoComprobante", "03"), new("serieComprobante", serie), new("numeroComprobante", correlativo));
        return Contenido(respuesta?.Element("status")?.Element("content"));
    }

    private async Task<XElement?> Invocar(string ruc, string operacion, CancellationToken ct, params XElement[] parametros)
    {
        var sobre = new XElement(Soap + "Envelope",
            new XAttribute(XNamespace.Xmlns + "soap", Soap), new XAttribute(XNamespace.Xmlns + "ser", Sunat),
            new XAttribute(XNamespace.Xmlns + "wsse", Wsse),
            new XElement(Soap + "Header", new XElement(Wsse + "Security", new XElement(Wsse + "UsernameToken",
                new XElement(Wsse + "Username", ruc + "MODDATOS"),
                new XElement(Wsse + "Password", "MODDATOS")))),
            new XElement(Soap + "Body", new XElement(Sunat + operacion, parametros)));
        using var solicitud = new HttpRequestMessage(HttpMethod.Post, Servicio);
        solicitud.Headers.TryAddWithoutValidation("SOAPAction", $"\"urn:{operacion}\"");
        solicitud.Content = new StringContent(sobre.ToString(SaveOptions.DisableFormatting));
        solicitud.Content.Headers.ContentType = MediaTypeHeaderValue.Parse("text/xml; charset=utf-8");
        using var respuesta = await http.SendAsync(solicitud, ct);
        if (!respuesta.IsSuccessStatusCode) return null;
        await using var contenido = await respuesta.Content.ReadAsStreamAsync(ct);
        return LeerXmlSeguro(contenido).Root?.Element(Soap + "Body")?.Element(Sunat + (operacion + "Response"));
    }

    private static byte[]? Contenido(XElement? elemento)
    {
        if (string.IsNullOrWhiteSpace(elemento?.Value)) return null;
        var bytes = Convert.FromBase64String(elemento.Value);
        return bytes.Length <= InventarioSql.MaximoImagen ? bytes : null;
    }

    internal static string? CodigoCdr(byte[] cdr, string idEsperado)
    {
        using var paquete = new ZipArchive(new MemoryStream(cdr), ZipArchiveMode.Read);
        var candidatas = paquete.Entries.Where(x => x.FullName == $"R-{idEsperado}.xml").Take(2).ToArray();
        if (candidatas.Length != 1 || candidatas[0].Length > 1024 * 1024) return null;
        var entrada = candidatas[0];
        using var contenido = entrada.Open();
        XNamespace cac = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
        XNamespace cbc = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
        XNamespace ar = "urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2";
        var respuesta = LeerXmlSeguro(contenido).Element(ar + "ApplicationResponse")?.Element(cac + "DocumentResponse");
        string? identificador = respuesta?.Element(cac + "DocumentReference")?.Element(cbc + "ID")?.Value;
        string? codigo = respuesta?.Element(cac + "Response")?.Element(cbc + "ResponseCode")?.Value;
        return identificador == idEsperado[(idEsperado.IndexOf('-', 12) + 1)..] &&
            codigo is { Length: > 0 and <= 10 } && codigo.All(char.IsAsciiDigit) ? codigo : null;
    }

    private static XDocument LeerXmlSeguro(Stream contenido)
    {
        using var xml = XmlReader.Create(contenido, new XmlReaderSettings
        {
            DtdProcessing = DtdProcessing.Prohibit, XmlResolver = null, MaxCharactersInDocument = 8 * 1024 * 1024
        });
        return XDocument.Load(xml);
    }
}
