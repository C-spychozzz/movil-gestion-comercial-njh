using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Inventario.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class ReferenciaStorage : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropIndex(
                name: "IX_REPORTE_PDF_bucket_ruta_objeto",
                table: "REPORTE_PDF");

            migrationBuilder.DropIndex(
                name: "IX_PRODUCTO_IMAGEN_bucket_ruta_objeto",
                table: "PRODUCTO_IMAGEN");

            foreach (var tabla in new[] { "REPORTE_PDF", "PRODUCTO_IMAGEN" })
            {
                migrationBuilder.AddColumn<string>(
                    name: "referencia_storage", table: tabla, type: "nvarchar(850)", maxLength: 850, nullable: true);
                // El esquema anterior no guardaba el host. Mantener la referencia completa
                // que sí conocía evita asignar el archivo a un proyecto distinto.
                migrationBuilder.Sql($"EXEC(N'UPDATE dbo.[{tabla}] SET referencia_storage = CONCAT(bucket, N''/'', ruta_objeto)')");
                migrationBuilder.AlterColumn<string>(
                    name: "referencia_storage", table: tabla, type: "nvarchar(850)", maxLength: 850,
                    nullable: false, oldClrType: typeof(string), oldType: "nvarchar(850)", oldMaxLength: 850, oldNullable: true);
                migrationBuilder.DropColumn(name: "bucket", table: tabla);
                migrationBuilder.DropColumn(name: "ruta_objeto", table: tabla);
            }

            migrationBuilder.CreateIndex(
                name: "IX_REPORTE_PDF_referencia_storage",
                table: "REPORTE_PDF",
                column: "referencia_storage",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_IMAGEN_referencia_storage",
                table: "PRODUCTO_IMAGEN",
                column: "referencia_storage",
                unique: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropIndex(
                name: "IX_REPORTE_PDF_referencia_storage",
                table: "REPORTE_PDF");

            migrationBuilder.DropIndex(
                name: "IX_PRODUCTO_IMAGEN_referencia_storage",
                table: "PRODUCTO_IMAGEN");

            foreach (var (tabla, longitudRuta) in new[] { ("REPORTE_PDF", 150), ("PRODUCTO_IMAGEN", 500) })
            {
                migrationBuilder.AddColumn<string>(name: "bucket", table: tabla, type: "nvarchar(150)",
                    maxLength: 150, nullable: false, defaultValue: "");
                migrationBuilder.AddColumn<string>(name: "ruta_objeto", table: tabla, type: $"nvarchar({longitudRuta})",
                    maxLength: longitudRuta, nullable: false, defaultValue: "");
                migrationBuilder.Sql($"""
                    EXEC(N'UPDATE anterior SET bucket = LEFT(objeto.ruta, CHARINDEX(N''/'', objeto.ruta) - 1),
                        ruta_objeto = SUBSTRING(objeto.ruta, CHARINDEX(N''/'', objeto.ruta) + 1, 850)
                    FROM dbo.[{tabla}] AS anterior
                    CROSS APPLY (VALUES (CASE WHEN referencia_storage LIKE N''https://%/storage/v1/object/authenticated/%''
                        THEN SUBSTRING(referencia_storage, CHARINDEX(N''/storage/v1/object/authenticated/'', referencia_storage)
                            + LEN(N''/storage/v1/object/authenticated/''), 850)
                        ELSE referencia_storage END)) AS objeto(ruta)');
                    """);
                migrationBuilder.DropColumn(name: "referencia_storage", table: tabla);
            }

            migrationBuilder.CreateIndex(
                name: "IX_REPORTE_PDF_bucket_ruta_objeto",
                table: "REPORTE_PDF",
                columns: new[] { "bucket", "ruta_objeto" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_IMAGEN_bucket_ruta_objeto",
                table: "PRODUCTO_IMAGEN",
                columns: new[] { "bucket", "ruta_objeto" },
                unique: true);
        }
    }
}
