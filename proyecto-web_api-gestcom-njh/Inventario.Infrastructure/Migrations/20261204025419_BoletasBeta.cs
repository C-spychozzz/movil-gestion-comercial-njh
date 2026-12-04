using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Inventario.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class BoletasBeta : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.CreateTable(
                name: "SERIE_COMPROBANTE",
                columns: table => new
                {
                    id_serie_comprobante = table.Column<short>(type: "smallint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_negocio = table.Column<short>(type: "smallint", nullable: false),
                    ambiente_sunat = table.Column<string>(type: "nvarchar(10)", maxLength: 10, nullable: false),
                    serie = table.Column<string>(type: "nvarchar(4)", maxLength: 4, nullable: false),
                    ultimo_correlativo = table.Column<long>(type: "bigint", nullable: false),
                    esta_activa = table.Column<bool>(type: "bit", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_SERIE_COMPROBANTE", x => x.id_serie_comprobante);
                    table.CheckConstraint("CK_SERIE_COMPROBANTE_VALORES", "ambiente_sunat IN ('BETA','PRODUCCION') AND ultimo_correlativo >= 0");
                    table.ForeignKey(
                        name: "FK_SERIE_COMPROBANTE_NEGOCIO_id_negocio",
                        column: x => x.id_negocio,
                        principalTable: "NEGOCIO",
                        principalColumn: "id_negocio");
                });

            migrationBuilder.CreateTable(
                name: "BOLETA_VENTA",
                columns: table => new
                {
                    id_boleta_venta = table.Column<long>(type: "bigint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_serie_comprobante = table.Column<short>(type: "smallint", nullable: false),
                    id_venta = table.Column<int>(type: "int", nullable: false),
                    correlativo = table.Column<long>(type: "bigint", nullable: false),
                    nombre_negocio = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    ruc_negocio = table.Column<string>(type: "nvarchar(11)", maxLength: 11, nullable: false),
                    direccion_negocio = table.Column<string>(type: "nvarchar(300)", maxLength: 300, nullable: false),
                    nombre_metodo_pago = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    subtotal_gravado = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false),
                    monto_igv = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false),
                    total = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false),
                    bucket_archivos = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    fecha_hora_emision = table.Column<DateTime>(type: "datetime2", nullable: false),
                    estado_comprobante = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    codigo_sunat_tipo_documento_cliente = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    numero_documento_cliente = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    nombre_razon_social_cliente = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    ruta_pdf_storage = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    ruta_xml_firmado_storage = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    ruta_cdr_storage = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    codigo_respuesta_sunat = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    mensaje_respuesta_sunat = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    ticket_sunat = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    fecha_hora_envio_sunat = table.Column<DateTime>(type: "datetime2", nullable: true),
                    fecha_hora_respuesta_sunat = table.Column<DateTime>(type: "datetime2", nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_BOLETA_VENTA", x => x.id_boleta_venta);
                    table.UniqueConstraint("AK_BOLETA_VENTA_id_boleta_venta_id_venta", x => new { x.id_boleta_venta, x.id_venta });
                    table.CheckConstraint("CK_BOLETA_VENTA_ESTADO", "correlativo > 0 AND total = subtotal_gravado + monto_igv AND estado_comprobante IN ('PENDIENTE_ENVIO','ENVIADO','ACEPTADO','RECHAZADO','ERROR_ENVIO','CONFIRMACION_PENDIENTE','ANULADO')");
                    table.ForeignKey(
                        name: "FK_BOLETA_VENTA_SERIE_COMPROBANTE_id_serie_comprobante",
                        column: x => x.id_serie_comprobante,
                        principalTable: "SERIE_COMPROBANTE",
                        principalColumn: "id_serie_comprobante");
                    table.ForeignKey(
                        name: "FK_BOLETA_VENTA_VENTA_id_venta",
                        column: x => x.id_venta,
                        principalTable: "VENTA",
                        principalColumn: "id_venta");
                });

            migrationBuilder.CreateTable(
                name: "DETALLE_BOLETA_VENTA",
                columns: table => new
                {
                    id_detalle_boleta_venta = table.Column<long>(type: "bigint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_boleta_venta = table.Column<long>(type: "bigint", nullable: false),
                    id_venta = table.Column<int>(type: "int", nullable: false),
                    id_detalle_venta = table.Column<long>(type: "bigint", nullable: false),
                    codigo_producto = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    descripcion_item = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    unidad_medida = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    cantidad = table.Column<decimal>(type: "decimal(18,3)", precision: 18, scale: 3, nullable: false),
                    valor_unitario = table.Column<decimal>(type: "decimal(24,8)", precision: 24, scale: 8, nullable: false),
                    precio_unitario = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false),
                    codigo_afectacion_igv = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    porcentaje_igv_aplicado = table.Column<decimal>(type: "decimal(5,2)", precision: 5, scale: 2, nullable: false),
                    monto_igv = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false),
                    subtotal_gravado = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false),
                    total_linea = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_DETALLE_BOLETA_VENTA", x => x.id_detalle_boleta_venta);
                    table.ForeignKey(
                        name: "FK_DETALLE_BOLETA_VENTA_BOLETA_VENTA_id_boleta_venta_id_venta",
                        columns: x => new { x.id_boleta_venta, x.id_venta },
                        principalTable: "BOLETA_VENTA",
                        principalColumns: new[] { "id_boleta_venta", "id_venta" });
                    table.ForeignKey(
                        name: "FK_DETALLE_BOLETA_VENTA_DETALLE_VENTA_id_detalle_venta_id_venta",
                        columns: x => new { x.id_detalle_venta, x.id_venta },
                        principalTable: "DETALLE_VENTA",
                        principalColumns: new[] { "id_detalle_venta", "id_venta" });
                });

            migrationBuilder.CreateIndex(
                name: "IX_BOLETA_VENTA_id_serie_comprobante_correlativo",
                table: "BOLETA_VENTA",
                columns: new[] { "id_serie_comprobante", "correlativo" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_BOLETA_VENTA_id_venta",
                table: "BOLETA_VENTA",
                column: "id_venta",
                unique: true,
                filter: "[estado_comprobante] <> N'RECHAZADO'");

            migrationBuilder.CreateIndex(
                name: "IX_DETALLE_BOLETA_VENTA_id_boleta_venta_id_detalle_venta",
                table: "DETALLE_BOLETA_VENTA",
                columns: new[] { "id_boleta_venta", "id_detalle_venta" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_DETALLE_BOLETA_VENTA_id_boleta_venta_id_venta",
                table: "DETALLE_BOLETA_VENTA",
                columns: new[] { "id_boleta_venta", "id_venta" });

            migrationBuilder.CreateIndex(
                name: "IX_DETALLE_BOLETA_VENTA_id_detalle_venta_id_venta",
                table: "DETALLE_BOLETA_VENTA",
                columns: new[] { "id_detalle_venta", "id_venta" });

            migrationBuilder.CreateIndex(
                name: "IX_SERIE_COMPROBANTE_id_negocio_ambiente_sunat_serie",
                table: "SERIE_COMPROBANTE",
                columns: new[] { "id_negocio", "ambiente_sunat", "serie" },
                unique: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "DETALLE_BOLETA_VENTA");

            migrationBuilder.DropTable(
                name: "BOLETA_VENTA");

            migrationBuilder.DropTable(
                name: "SERIE_COMPROBANTE");
        }
    }
}
