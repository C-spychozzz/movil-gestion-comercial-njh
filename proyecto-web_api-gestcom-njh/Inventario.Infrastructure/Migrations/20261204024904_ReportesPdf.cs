using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Inventario.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class ReportesPdf : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.CreateTable(
                name: "REPORTE_PDF",
                columns: table => new
                {
                    id_reporte_pdf = table.Column<long>(type: "bigint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_usuario = table.Column<int>(type: "int", nullable: false),
                    id_solicitud = table.Column<Guid>(type: "uniqueidentifier", nullable: false),
                    tipo_reporte = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    filtros_json = table.Column<string>(type: "nvarchar(max)", nullable: false),
                    estado = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    bucket = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    ruta_objeto = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    solicitado_en_utc = table.Column<DateTime>(type: "datetime2", nullable: false),
                    generado_en_utc = table.Column<DateTime>(type: "datetime2", nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_REPORTE_PDF", x => x.id_reporte_pdf);
                    table.CheckConstraint("CK_REPORTE_PDF_ESTADO", "tipo_reporte IN ('STOCK','MOVIMIENTOS') AND ISJSON(filtros_json) = 1 AND ((estado IN ('PENDIENTE','ERROR') AND generado_en_utc IS NULL) OR (estado = 'DISPONIBLE' AND generado_en_utc IS NOT NULL))");
                    table.ForeignKey(
                        name: "FK_REPORTE_PDF_USUARIO_id_usuario",
                        column: x => x.id_usuario,
                        principalTable: "USUARIO",
                        principalColumn: "id_usuario");
                });

            migrationBuilder.CreateIndex(
                name: "IX_REPORTE_PDF_bucket_ruta_objeto",
                table: "REPORTE_PDF",
                columns: new[] { "bucket", "ruta_objeto" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_REPORTE_PDF_id_solicitud",
                table: "REPORTE_PDF",
                column: "id_solicitud",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_REPORTE_PDF_id_usuario",
                table: "REPORTE_PDF",
                column: "id_usuario");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "REPORTE_PDF");
        }
    }
}
