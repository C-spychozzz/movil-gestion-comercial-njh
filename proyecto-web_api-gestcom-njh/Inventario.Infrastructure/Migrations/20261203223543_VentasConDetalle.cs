using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

#pragma warning disable CA1814 // Prefer jagged arrays over multidimensional

namespace Inventario.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class VentasConDetalle : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<string>(
                name: "codigo_afectacion_igv",
                table: "PRODUCTO",
                type: "nvarchar(2)",
                maxLength: 2,
                nullable: false,
                defaultValue: "10");

            migrationBuilder.AddColumn<string>(
                name: "descripcion",
                table: "PRODUCTO",
                type: "nvarchar(150)",
                maxLength: 150,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "unidad_medida",
                table: "PRODUCTO",
                type: "nvarchar(3)",
                maxLength: 3,
                nullable: false,
                defaultValue: "NIU");

            migrationBuilder.AddColumn<long>(
                name: "id_detalle_venta",
                table: "KARDEX",
                type: "bigint",
                nullable: true);

            migrationBuilder.AddColumn<bool>(
                name: "requiere_detalle_venta",
                table: "CONCEPTO_KARDEX",
                type: "bit",
                nullable: false,
                defaultValue: false);

            migrationBuilder.CreateTable(
                name: "CLIENTE",
                columns: table => new
                {
                    id_cliente = table.Column<int>(type: "int", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    nombres = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    apellidos = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    razon_social = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_CLIENTE", x => x.id_cliente);
                });

            migrationBuilder.CreateTable(
                name: "METODO_PAGO",
                columns: table => new
                {
                    id_metodo_pago = table.Column<short>(type: "smallint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    nombre = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    descripcion = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    esta_activo = table.Column<bool>(type: "bit", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_METODO_PAGO", x => x.id_metodo_pago);
                });

            migrationBuilder.CreateTable(
                name: "TIPO_DOCUMENTO",
                columns: table => new
                {
                    id_tipo_documento = table.Column<short>(type: "smallint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    codigo_sunat = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    nombre = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    abreviatura = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    descripcion = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    esta_activo = table.Column<bool>(type: "bit", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_TIPO_DOCUMENTO", x => x.id_tipo_documento);
                });

            migrationBuilder.CreateTable(
                name: "CLIENTE_DOCUMENTO",
                columns: table => new
                {
                    id_cliente_documento = table.Column<long>(type: "bigint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_cliente = table.Column<int>(type: "int", nullable: false),
                    id_tipo_documento = table.Column<short>(type: "smallint", nullable: false),
                    numero_documento = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_CLIENTE_DOCUMENTO", x => x.id_cliente_documento);
                    table.ForeignKey(
                        name: "FK_CLIENTE_DOCUMENTO_CLIENTE_id_cliente",
                        column: x => x.id_cliente,
                        principalTable: "CLIENTE",
                        principalColumn: "id_cliente");
                    table.ForeignKey(
                        name: "FK_CLIENTE_DOCUMENTO_TIPO_DOCUMENTO_id_tipo_documento",
                        column: x => x.id_tipo_documento,
                        principalTable: "TIPO_DOCUMENTO",
                        principalColumn: "id_tipo_documento");
                });

            migrationBuilder.CreateTable(
                name: "VENTA",
                columns: table => new
                {
                    id_venta = table.Column<int>(type: "int", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    clave_idempotencia = table.Column<Guid>(type: "uniqueidentifier", nullable: false),
                    huella_solicitud = table.Column<string>(type: "varchar(64)", unicode: false, maxLength: 64, nullable: false),
                    id_usuario = table.Column<int>(type: "int", nullable: false),
                    id_cliente_documento = table.Column<long>(type: "bigint", nullable: true),
                    id_metodo_pago = table.Column<short>(type: "smallint", nullable: false),
                    total = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false),
                    estado_venta = table.Column<string>(type: "nvarchar(12)", maxLength: 12, nullable: false),
                    fecha_hora_venta = table.Column<DateTime>(type: "datetime2", nullable: false),
                    fecha_hora_anulacion = table.Column<DateTime>(type: "datetime2", nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_VENTA", x => x.id_venta);
                    table.CheckConstraint("CK_VENTA_ESTADO", "total >= 0 AND ((estado_venta = 'REGISTRADA' AND fecha_hora_anulacion IS NULL) OR (estado_venta = 'ANULADA' AND fecha_hora_anulacion IS NOT NULL))");
                    table.ForeignKey(
                        name: "FK_VENTA_CLIENTE_DOCUMENTO_id_cliente_documento",
                        column: x => x.id_cliente_documento,
                        principalTable: "CLIENTE_DOCUMENTO",
                        principalColumn: "id_cliente_documento");
                    table.ForeignKey(
                        name: "FK_VENTA_METODO_PAGO_id_metodo_pago",
                        column: x => x.id_metodo_pago,
                        principalTable: "METODO_PAGO",
                        principalColumn: "id_metodo_pago");
                    table.ForeignKey(
                        name: "FK_VENTA_USUARIO_id_usuario",
                        column: x => x.id_usuario,
                        principalTable: "USUARIO",
                        principalColumn: "id_usuario");
                });

            migrationBuilder.CreateTable(
                name: "DETALLE_VENTA",
                columns: table => new
                {
                    id_detalle_venta = table.Column<long>(type: "bigint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_venta = table.Column<int>(type: "int", nullable: false),
                    id_producto = table.Column<long>(type: "bigint", nullable: false),
                    sku_producto = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    nombre_producto = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    descripcion_producto = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: true),
                    cantidad = table.Column<int>(type: "int", nullable: false),
                    precio_unitario_venta = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false),
                    subtotal = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_DETALLE_VENTA", x => x.id_detalle_venta);
                    table.UniqueConstraint("AK_DETALLE_VENTA_id_detalle_venta_id_producto", x => new { x.id_detalle_venta, x.id_producto });
                    table.UniqueConstraint("AK_DETALLE_VENTA_id_detalle_venta_id_venta", x => new { x.id_detalle_venta, x.id_venta });
                    table.CheckConstraint("CK_DETALLE_VENTA_IMPORTES", "cantidad > 0 AND precio_unitario_venta >= 0 AND subtotal = cantidad * precio_unitario_venta");
                    table.ForeignKey(
                        name: "FK_DETALLE_VENTA_PRODUCTO_id_producto",
                        column: x => x.id_producto,
                        principalTable: "PRODUCTO",
                        principalColumn: "id_producto");
                    table.ForeignKey(
                        name: "FK_DETALLE_VENTA_VENTA_id_venta",
                        column: x => x.id_venta,
                        principalTable: "VENTA",
                        principalColumn: "id_venta");
                });

            migrationBuilder.UpdateData(
                table: "CONCEPTO_KARDEX",
                keyColumn: "id_concepto_kardex",
                keyValue: (short)1,
                column: "requiere_detalle_venta",
                value: false);

            migrationBuilder.UpdateData(
                table: "CONCEPTO_KARDEX",
                keyColumn: "id_concepto_kardex",
                keyValue: (short)2,
                column: "requiere_detalle_venta",
                value: false);

            migrationBuilder.UpdateData(
                table: "CONCEPTO_KARDEX",
                keyColumn: "id_concepto_kardex",
                keyValue: (short)3,
                column: "requiere_detalle_venta",
                value: false);

            migrationBuilder.UpdateData(
                table: "CONCEPTO_KARDEX",
                keyColumn: "id_concepto_kardex",
                keyValue: (short)4,
                column: "requiere_detalle_venta",
                value: true);

            migrationBuilder.UpdateData(
                table: "CONCEPTO_KARDEX",
                keyColumn: "id_concepto_kardex",
                keyValue: (short)5,
                column: "requiere_detalle_venta",
                value: false);

            migrationBuilder.UpdateData(
                table: "CONCEPTO_KARDEX",
                keyColumn: "id_concepto_kardex",
                keyValue: (short)6,
                column: "requiere_detalle_venta",
                value: false);

            migrationBuilder.InsertData(
                table: "METODO_PAGO",
                columns: new[] { "id_metodo_pago", "descripcion", "esta_activo", "nombre" },
                values: new object[,]
                {
                    { (short)1, null, true, "Efectivo" },
                    { (short)2, null, true, "Tarjeta" },
                    { (short)3, null, true, "Transferencia" }
                });

            migrationBuilder.InsertData(
                table: "TIPO_DOCUMENTO",
                columns: new[] { "id_tipo_documento", "abreviatura", "codigo_sunat", "descripcion", "esta_activo", "nombre" },
                values: new object[,]
                {
                    { (short)1, "DNI", "1", null, true, "Documento nacional de identidad" },
                    { (short)2, "RUC", "6", null, true, "Registro único de contribuyentes" }
                });

            migrationBuilder.CreateIndex(
                name: "IX_KARDEX_id_detalle_venta_id_producto",
                table: "KARDEX",
                columns: new[] { "id_detalle_venta", "id_producto" });

            migrationBuilder.CreateIndex(
                name: "IX_CLIENTE_DOCUMENTO_id_cliente",
                table: "CLIENTE_DOCUMENTO",
                column: "id_cliente");

            migrationBuilder.CreateIndex(
                name: "IX_CLIENTE_DOCUMENTO_id_tipo_documento_numero_documento",
                table: "CLIENTE_DOCUMENTO",
                columns: new[] { "id_tipo_documento", "numero_documento" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_DETALLE_VENTA_id_producto",
                table: "DETALLE_VENTA",
                column: "id_producto");

            migrationBuilder.CreateIndex(
                name: "IX_DETALLE_VENTA_id_venta_id_producto",
                table: "DETALLE_VENTA",
                columns: new[] { "id_venta", "id_producto" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_METODO_PAGO_descripcion",
                table: "METODO_PAGO",
                column: "descripcion",
                unique: true,
                filter: "[descripcion] IS NOT NULL");

            migrationBuilder.CreateIndex(
                name: "IX_METODO_PAGO_nombre",
                table: "METODO_PAGO",
                column: "nombre",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_TIPO_DOCUMENTO_abreviatura",
                table: "TIPO_DOCUMENTO",
                column: "abreviatura",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_TIPO_DOCUMENTO_codigo_sunat",
                table: "TIPO_DOCUMENTO",
                column: "codigo_sunat",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_TIPO_DOCUMENTO_descripcion",
                table: "TIPO_DOCUMENTO",
                column: "descripcion",
                unique: true,
                filter: "[descripcion] IS NOT NULL");

            migrationBuilder.CreateIndex(
                name: "IX_TIPO_DOCUMENTO_nombre",
                table: "TIPO_DOCUMENTO",
                column: "nombre",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_VENTA_clave_idempotencia",
                table: "VENTA",
                column: "clave_idempotencia",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_VENTA_id_cliente_documento",
                table: "VENTA",
                column: "id_cliente_documento");

            migrationBuilder.CreateIndex(
                name: "IX_VENTA_id_metodo_pago",
                table: "VENTA",
                column: "id_metodo_pago");

            migrationBuilder.CreateIndex(
                name: "IX_VENTA_id_usuario_id_venta",
                table: "VENTA",
                columns: new[] { "id_usuario", "id_venta" });

            migrationBuilder.AddForeignKey(
                name: "FK_KARDEX_DETALLE_VENTA_id_detalle_venta_id_producto",
                table: "KARDEX",
                columns: new[] { "id_detalle_venta", "id_producto" },
                principalTable: "DETALLE_VENTA",
                principalColumns: new[] { "id_detalle_venta", "id_producto" });
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropForeignKey(
                name: "FK_KARDEX_DETALLE_VENTA_id_detalle_venta_id_producto",
                table: "KARDEX");

            migrationBuilder.DropTable(
                name: "DETALLE_VENTA");

            migrationBuilder.DropTable(
                name: "VENTA");

            migrationBuilder.DropTable(
                name: "CLIENTE_DOCUMENTO");

            migrationBuilder.DropTable(
                name: "METODO_PAGO");

            migrationBuilder.DropTable(
                name: "CLIENTE");

            migrationBuilder.DropTable(
                name: "TIPO_DOCUMENTO");

            migrationBuilder.DropIndex(
                name: "IX_KARDEX_id_detalle_venta_id_producto",
                table: "KARDEX");

            migrationBuilder.DropColumn(
                name: "codigo_afectacion_igv",
                table: "PRODUCTO");

            migrationBuilder.DropColumn(
                name: "descripcion",
                table: "PRODUCTO");

            migrationBuilder.DropColumn(
                name: "unidad_medida",
                table: "PRODUCTO");

            migrationBuilder.DropColumn(
                name: "id_detalle_venta",
                table: "KARDEX");

            migrationBuilder.DropColumn(
                name: "requiere_detalle_venta",
                table: "CONCEPTO_KARDEX");
        }
    }
}
