using MigraDoc.DocumentObjectModel;
using MigraDoc.DocumentObjectModel.Tables;
using MigraDoc.Rendering;
using PdfSharp.Fonts;

namespace Inventario.Infrastructure;

internal static class DocumentosPdf
{
    static DocumentosPdf() => GlobalFontSettings.FontResolver = new FuentePdf();

    public static byte[] Crear(string titulo, IEnumerable<string> notas,
        string[] encabezados, double[] anchosCm, IEnumerable<string[]> filas)
    {
        var documento = new Document();
        documento.Info.Title = titulo;
        documento.Styles[StyleNames.Normal]!.Font.Name = "Plus Jakarta Sans";
        documento.Styles[StyleNames.Normal]!.Font.Size = 9;
        var seccion = documento.AddSection();
        seccion.PageSetup.PageFormat = PageFormat.A4;
        seccion.PageSetup.LeftMargin = Unit.FromCentimeter(1.6);
        seccion.PageSetup.RightMargin = Unit.FromCentimeter(1.6);
        var cabecera = seccion.AddParagraph(titulo);
        cabecera.Format.Font.Size = 18;
        cabecera.Format.SpaceAfter = 8;
        foreach (var nota in notas) seccion.AddParagraph(nota).Format.SpaceAfter = 5;
        var tabla = seccion.AddTable();
        tabla.Borders.Color = Colors.LightGray;
        tabla.Borders.Width = 0.4;
        foreach (double ancho in anchosCm) tabla.AddColumn(Unit.FromCentimeter(ancho));
        var fila = AgregarFila(encabezados);
        fila.HeadingFormat = true;
        fila.Shading.Color = Colors.WhiteSmoke;
        foreach (var valores in filas) AgregarFila(valores);
        var pie = seccion.Footers.Primary.AddParagraph("NJH · Página ");
        pie.AddPageField();
        pie.Format.Alignment = ParagraphAlignment.Right;
        var render = new PdfDocumentRenderer { Document = documento };
        render.RenderDocument();
        using var salida = new MemoryStream();
        render.PdfDocument.Save(salida, false);
        return salida.ToArray();

        Row AgregarFila(string[] valores)
        {
            var nueva = tabla.AddRow();
            nueva.TopPadding = 4;
            nueva.BottomPadding = 4;
            for (int i = 0; i < valores.Length; i++) nueva.Cells[i].AddParagraph(valores[i]);
            return nueva;
        }
    }

    private sealed class FuentePdf : IFontResolver
    {
        public FontResolverInfo ResolveTypeface(string familyName, bool bold, bool italic) =>
            new("jakarta", false, italic);

        public byte[] GetFont(string faceName)
        {
            using var flujo = typeof(DocumentosPdf).Assembly.GetManifestResourceStream("NJH.Pdf.Jakarta.ttf")!;
            using var salida = new MemoryStream();
            flujo.CopyTo(salida);
            return salida.ToArray();
        }
    }
}
