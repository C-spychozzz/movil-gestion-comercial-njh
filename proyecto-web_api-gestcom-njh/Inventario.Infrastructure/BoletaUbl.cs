using System.Globalization;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Security.Cryptography.Xml;
using System.Text;
using System.Xml;
using System.Xml.Linq;

namespace Inventario.Infrastructure;

internal static class BoletaUbl
{
    private static readonly XNamespace Cbc = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    private static readonly XNamespace Cac = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    private static readonly XNamespace Ext = "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";
    private static readonly XNamespace Ubl = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";

    public static byte[] Crear(BoletaVenta boleta, string serie, DetalleBoletaVenta[] filas, X509Certificate2 certificado)
    {
        var fechaPeru = new DateTimeOffset(DateTime.SpecifyKind(boleta.FechaHoraEmision, DateTimeKind.Utc))
            .ToOffset(TimeSpan.FromHours(-5));
        var factura = new XElement(Ubl + "Invoice",
            new XAttribute(XNamespace.Xmlns + "cbc", Cbc), new XAttribute(XNamespace.Xmlns + "cac", Cac),
            new XAttribute(XNamespace.Xmlns + "ext", Ext),
            new XElement(Ext + "UBLExtensions", new XElement(Ext + "UBLExtension", new XElement(Ext + "ExtensionContent"))),
            C("UBLVersionID", "2.1"), C("CustomizationID", "2.0"), C("ID", $"{serie}-{boleta.Correlativo}"),
            C("IssueDate", fechaPeru.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture)),
            C("IssueTime", fechaPeru.ToString("HH:mm:ss", CultureInfo.InvariantCulture)),
            new XElement(Cbc + "InvoiceTypeCode", new XAttribute("listID", "0101"), "03"),
            new XElement(Cbc + "Note", new XAttribute("languageLocaleID", "1000"), TotalEnLetras(boleta.Total)),
            C("DocumentCurrencyCode", "PEN"), C("LineCountNumeric", filas.Length),
            A("Signature", C("ID", boleta.RucNegocio),
                A("SignatoryParty", A("PartyIdentification", C("ID", boleta.RucNegocio)),
                    A("PartyName", C("Name", boleta.NombreNegocio))),
                A("DigitalSignatureAttachment", A("ExternalReference", C("URI", "#FirmaNJH")))),
            Parte("AccountingSupplierParty", "6", boleta.RucNegocio, boleta.NombreNegocio, boleta.DireccionNegocio),
            Parte("AccountingCustomerParty", boleta.CodigoSunatTipoDocumentoCliente ?? "0",
                boleta.NumeroDocumentoCliente ?? "-", boleta.NombreRazonSocialCliente ?? "CLIENTE VARIOS", null),
            Impuesto(boleta.SubtotalGravado, boleta.MontoIgv, null),
            A("LegalMonetaryTotal", M("LineExtensionAmount", boleta.SubtotalGravado),
                M("TaxInclusiveAmount", boleta.Total), M("PayableAmount", boleta.Total)),
            filas.Select((fila, indice) => A("InvoiceLine",
                C("ID", indice + 1),
                new XElement(Cbc + "InvoicedQuantity", new XAttribute("unitCode", fila.UnidadMedida), Numero(fila.Cantidad)),
                M("LineExtensionAmount", fila.SubtotalGravado),
                A("PricingReference", A("AlternativeConditionPrice", M("PriceAmount", fila.PrecioUnitario),
                    C("PriceTypeCode", "01"))),
                Impuesto(fila.SubtotalGravado, fila.MontoIgv, fila),
                A("Item", C("Description", fila.DescripcionItem),
                    A("SellersItemIdentification", C("ID", fila.CodigoProducto ?? "-"))),
                A("Price", M("PriceAmount", fila.ValorUnitario)))));

        var documento = new XmlDocument { PreserveWhitespace = true, XmlResolver = null };
        documento.LoadXml(factura.ToString(SaveOptions.DisableFormatting));
        using var clave = certificado.GetRSAPrivateKey() ?? throw new CryptographicException("Se requiere un certificado RSA de prueba.");
        var firma = new SignedXml(documento) { SigningKey = clave, KeyInfo = new KeyInfo() };
        firma.SignedInfo!.SignatureMethod = SignedXml.XmlDsigRSASHA256Url;
        var referencia = new Reference("") { DigestMethod = SignedXml.XmlDsigSHA256Url };
        referencia.AddTransform(new XmlDsigEnvelopedSignatureTransform());
        firma.AddReference(referencia);
        firma.KeyInfo.AddClause(new KeyInfoX509Data(certificado));
        firma.ComputeSignature();
        var nodoFirma = firma.GetXml();
        nodoFirma.SetAttribute("Id", "FirmaNJH");
        var extension = documento.GetElementsByTagName("ExtensionContent", Ext.NamespaceName)[0]!;
        extension.AppendChild(documento.ImportNode(nodoFirma, true));
        return Encoding.UTF8.GetBytes(documento.OuterXml);
    }

    private static XElement Parte(string elemento, string esquema, string numero, string nombre, string? direccion) =>
        A(elemento, A("Party", A("PartyIdentification", new XElement(Cbc + "ID", new XAttribute("schemeID", esquema), numero)),
            A("PartyLegalEntity", C("RegistrationName", nombre), direccion is null ? null :
                A("RegistrationAddress", C("AddressTypeCode", "0000"), A("AddressLine", C("Line", direccion)),
                    A("Country", C("IdentificationCode", "PE"))))));

    private static XElement Impuesto(decimal gravado, decimal igv, DetalleBoletaVenta? fila) =>
        A("TaxTotal", M("TaxAmount", igv), A("TaxSubtotal", M("TaxableAmount", gravado), M("TaxAmount", igv),
            A("TaxCategory", fila is null ? null : C("Percent", Numero(fila.PorcentajeIgvAplicado)),
                fila is null ? null : C("TaxExemptionReasonCode", fila.CodigoAfectacionIgv),
                A("TaxScheme", C("ID", "1000"), C("Name", "IGV"), C("TaxTypeCode", "VAT")))));

    private static XElement A(string elemento, params object?[] hijos) => new(Cac + elemento, hijos);
    private static XElement C(string elemento, object valor) => new(Cbc + elemento, valor);
    private static XElement M(string elemento, decimal monto) =>
        new(Cbc + elemento, new XAttribute("currencyID", "PEN"), Numero(monto));

    private static string Numero(decimal valor) => valor.ToString("0.00######", CultureInfo.InvariantCulture);

    private static string TotalEnLetras(decimal monto)
    {
        long entero = (long)monto;
        return $"{Letras(entero)} CON {((monto - entero) * 100):00}/100 SOLES";
    }

    private static string Letras(long n)
    {
        string[] directos = ["CERO", "UN", "DOS", "TRES", "CUATRO", "CINCO", "SEIS", "SIETE", "OCHO", "NUEVE", "DIEZ",
            "ONCE", "DOCE", "TRECE", "CATORCE", "QUINCE", "DIECISÉIS", "DIECISIETE", "DIECIOCHO", "DIECINUEVE",
            "VEINTE", "VEINTIÚN", "VEINTIDÓS", "VEINTITRÉS", "VEINTICUATRO", "VEINTICINCO", "VEINTISÉIS",
            "VEINTISIETE", "VEINTIOCHO", "VEINTINUEVE"];
        if (n < 30) return directos[n];
        if (n < 100)
        {
            string[] decenas = ["", "", "", "TREINTA", "CUARENTA", "CINCUENTA", "SESENTA", "SETENTA", "OCHENTA", "NOVENTA"];
            return decenas[n / 10] + (n % 10 == 0 ? "" : " Y " + Letras(n % 10));
        }
        if (n == 100) return "CIEN";
        if (n < 1000)
        {
            string[] centenas = ["", "CIENTO", "DOSCIENTOS", "TRESCIENTOS", "CUATROCIENTOS", "QUINIENTOS",
                "SEISCIENTOS", "SETECIENTOS", "OCHOCIENTOS", "NOVECIENTOS"];
            return centenas[n / 100] + (n % 100 == 0 ? "" : " " + Letras(n % 100));
        }
        var (escala, singular, plural) = n >= 1_000_000_000_000
            ? (1_000_000_000_000L, "UN BILLÓN", " BILLONES")
            : n >= 1_000_000 ? (1_000_000L, "UN MILLÓN", " MILLONES") : (1_000L, "MIL", " MIL");
        return (n / escala == 1 ? singular : Letras(n / escala) + plural) +
            (n % escala == 0 ? "" : " " + Letras(n % escala));
    }
}
