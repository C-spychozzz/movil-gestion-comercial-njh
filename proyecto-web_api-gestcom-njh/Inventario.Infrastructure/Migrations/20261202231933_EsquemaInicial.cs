using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

#pragma warning disable CA1814 // Prefer jagged arrays over multidimensional

namespace Inventario.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class EsquemaInicial : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.CreateTable(
                name: "ATRIBUTO",
                columns: table => new
                {
                    id_atributo = table.Column<int>(type: "int", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    nombre = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    tipo_dato = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_ATRIBUTO", x => x.id_atributo);
                    table.CheckConstraint("CK_ATRIBUTO_TIPO", "tipo_dato IN ('CADENA','ENTERO','DECIMAL','BOOLEANO','FECHA')");
                });

            migrationBuilder.CreateTable(
                name: "CATEGORIA",
                columns: table => new
                {
                    id_categoria = table.Column<short>(type: "smallint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    nombre = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    esta_activa = table.Column<bool>(type: "bit", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_CATEGORIA", x => x.id_categoria);
                });

            migrationBuilder.CreateTable(
                name: "CONCEPTO_KARDEX",
                columns: table => new
                {
                    id_concepto_kardex = table.Column<short>(type: "smallint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    codigo = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    tipo_movimiento = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    esta_activo = table.Column<bool>(type: "bit", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_CONCEPTO_KARDEX", x => x.id_concepto_kardex);
                    table.CheckConstraint("CK_CONCEPTO_TIPO", "tipo_movimiento IN ('ENTRADA','SALIDA')");
                });

            migrationBuilder.CreateTable(
                name: "ESTADO_USUARIO",
                columns: table => new
                {
                    id_estado_usuario = table.Column<short>(type: "smallint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    codigo = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_ESTADO_USUARIO", x => x.id_estado_usuario);
                });

            migrationBuilder.CreateTable(
                name: "NEGOCIO",
                columns: table => new
                {
                    id_negocio = table.Column<short>(type: "smallint", nullable: false),
                    nombre_comercial = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    direccion_fisica = table.Column<string>(type: "nvarchar(300)", maxLength: 300, nullable: true),
                    latitud = table.Column<decimal>(type: "decimal(9,6)", precision: 9, scale: 6, nullable: true),
                    longitud = table.Column<decimal>(type: "decimal(9,6)", precision: 9, scale: 6, nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_NEGOCIO", x => x.id_negocio);
                    table.CheckConstraint("CK_NEGOCIO_COORDENADAS", "id_negocio = 1 AND ((latitud IS NULL AND longitud IS NULL) OR (latitud IS NOT NULL AND longitud IS NOT NULL AND latitud BETWEEN -90 AND 90 AND longitud BETWEEN -180 AND 180))");
                });

            migrationBuilder.CreateTable(
                name: "OPCION_MENU",
                columns: table => new
                {
                    id_opcion_menu = table.Column<short>(type: "smallint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    codigo = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    orden = table.Column<short>(type: "smallint", nullable: false),
                    requiere_conexion = table.Column<bool>(type: "bit", nullable: false),
                    esta_activa = table.Column<bool>(type: "bit", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_OPCION_MENU", x => x.id_opcion_menu);
                });

            migrationBuilder.CreateTable(
                name: "OPERACION_MOVIL",
                columns: table => new
                {
                    id_operacion_movil = table.Column<Guid>(type: "uniqueidentifier", nullable: false),
                    huella_solicitud = table.Column<string>(type: "varchar(64)", unicode: false, maxLength: 64, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_OPERACION_MOVIL", x => x.id_operacion_movil);
                });

            migrationBuilder.CreateTable(
                name: "PERMISO",
                columns: table => new
                {
                    id_permiso = table.Column<int>(type: "int", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    codigo = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    esta_activo = table.Column<bool>(type: "bit", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_PERMISO", x => x.id_permiso);
                });

            migrationBuilder.CreateTable(
                name: "ROL",
                columns: table => new
                {
                    id_rol = table.Column<short>(type: "smallint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    codigo = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    esta_activo = table.Column<bool>(type: "bit", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_ROL", x => x.id_rol);
                });

            migrationBuilder.CreateTable(
                name: "CATEGORIA_ATRIBUTO",
                columns: table => new
                {
                    id_categoria = table.Column<short>(type: "smallint", nullable: false),
                    id_atributo = table.Column<int>(type: "int", nullable: false),
                    es_obligatorio = table.Column<bool>(type: "bit", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_CATEGORIA_ATRIBUTO", x => new { x.id_categoria, x.id_atributo });
                    table.ForeignKey(
                        name: "FK_CATEGORIA_ATRIBUTO_ATRIBUTO_id_atributo",
                        column: x => x.id_atributo,
                        principalTable: "ATRIBUTO",
                        principalColumn: "id_atributo");
                    table.ForeignKey(
                        name: "FK_CATEGORIA_ATRIBUTO_CATEGORIA_id_categoria",
                        column: x => x.id_categoria,
                        principalTable: "CATEGORIA",
                        principalColumn: "id_categoria");
                });

            migrationBuilder.CreateTable(
                name: "PRODUCTO",
                columns: table => new
                {
                    id_producto = table.Column<long>(type: "bigint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_categoria = table.Column<short>(type: "smallint", nullable: false),
                    sku = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false, collation: "Latin1_General_100_CI_AS"),
                    nombre = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    precio_venta = table.Column<decimal>(type: "decimal(18,2)", precision: 18, scale: 2, nullable: false),
                    stock_minimo = table.Column<int>(type: "int", nullable: false),
                    esta_activo = table.Column<bool>(type: "bit", nullable: false),
                    stock_actual = table.Column<int>(type: "int", nullable: false),
                    revision_stock = table.Column<long>(type: "bigint", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_PRODUCTO", x => x.id_producto);
                    table.UniqueConstraint("AK_PRODUCTO_id_producto_id_categoria", x => new { x.id_producto, x.id_categoria });
                    table.CheckConstraint("CK_PRODUCTO_VALORES", "precio_venta >= 0 AND stock_actual >= 0 AND stock_minimo >= 0 AND revision_stock >= 0 AND LEN(LTRIM(sku)) > 0");
                    table.ForeignKey(
                        name: "FK_PRODUCTO_CATEGORIA_id_categoria",
                        column: x => x.id_categoria,
                        principalTable: "CATEGORIA",
                        principalColumn: "id_categoria");
                });

            migrationBuilder.CreateTable(
                name: "USUARIO",
                columns: table => new
                {
                    id_usuario = table.Column<int>(type: "int", nullable: false),
                    uid_firebase = table.Column<string>(type: "nvarchar(128)", maxLength: 128, nullable: false, collation: "Latin1_General_100_BIN2"),
                    nombre_visible = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    id_estado_usuario = table.Column<short>(type: "smallint", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_USUARIO", x => x.id_usuario);
                    table.ForeignKey(
                        name: "FK_USUARIO_ESTADO_USUARIO_id_estado_usuario",
                        column: x => x.id_estado_usuario,
                        principalTable: "ESTADO_USUARIO",
                        principalColumn: "id_estado_usuario");
                });

            migrationBuilder.CreateTable(
                name: "OPCION_MENU_PERMISO",
                columns: table => new
                {
                    id_opcion_menu = table.Column<short>(type: "smallint", nullable: false),
                    id_permiso = table.Column<int>(type: "int", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_OPCION_MENU_PERMISO", x => new { x.id_opcion_menu, x.id_permiso });
                    table.ForeignKey(
                        name: "FK_OPCION_MENU_PERMISO_OPCION_MENU_id_opcion_menu",
                        column: x => x.id_opcion_menu,
                        principalTable: "OPCION_MENU",
                        principalColumn: "id_opcion_menu");
                    table.ForeignKey(
                        name: "FK_OPCION_MENU_PERMISO_PERMISO_id_permiso",
                        column: x => x.id_permiso,
                        principalTable: "PERMISO",
                        principalColumn: "id_permiso");
                });

            migrationBuilder.CreateTable(
                name: "ROL_PERMISO",
                columns: table => new
                {
                    id_rol = table.Column<short>(type: "smallint", nullable: false),
                    id_permiso = table.Column<int>(type: "int", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_ROL_PERMISO", x => new { x.id_rol, x.id_permiso });
                    table.ForeignKey(
                        name: "FK_ROL_PERMISO_PERMISO_id_permiso",
                        column: x => x.id_permiso,
                        principalTable: "PERMISO",
                        principalColumn: "id_permiso");
                    table.ForeignKey(
                        name: "FK_ROL_PERMISO_ROL_id_rol",
                        column: x => x.id_rol,
                        principalTable: "ROL",
                        principalColumn: "id_rol");
                });

            migrationBuilder.CreateTable(
                name: "PRODUCTO_ATRIBUTO",
                columns: table => new
                {
                    id_producto = table.Column<long>(type: "bigint", nullable: false),
                    id_atributo = table.Column<int>(type: "int", nullable: false),
                    id_categoria = table.Column<short>(type: "smallint", nullable: false),
                    valor = table.Column<string>(type: "nvarchar(500)", maxLength: 500, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_PRODUCTO_ATRIBUTO", x => new { x.id_producto, x.id_atributo });
                    table.ForeignKey(
                        name: "FK_PRODUCTO_ATRIBUTO_CATEGORIA_ATRIBUTO_id_categoria_id_atributo",
                        columns: x => new { x.id_categoria, x.id_atributo },
                        principalTable: "CATEGORIA_ATRIBUTO",
                        principalColumns: new[] { "id_categoria", "id_atributo" });
                    table.ForeignKey(
                        name: "FK_PRODUCTO_ATRIBUTO_PRODUCTO_id_producto_id_categoria",
                        columns: x => new { x.id_producto, x.id_categoria },
                        principalTable: "PRODUCTO",
                        principalColumns: new[] { "id_producto", "id_categoria" });
                });

            migrationBuilder.CreateTable(
                name: "AUDITORIA",
                columns: table => new
                {
                    id_evento = table.Column<long>(type: "bigint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_usuario = table.Column<int>(type: "int", nullable: false),
                    accion = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    recurso = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    id_recurso = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    fecha_hora_utc = table.Column<DateTime>(type: "datetime2", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_AUDITORIA", x => x.id_evento);
                    table.ForeignKey(
                        name: "FK_AUDITORIA_USUARIO_id_usuario",
                        column: x => x.id_usuario,
                        principalTable: "USUARIO",
                        principalColumn: "id_usuario");
                });

            migrationBuilder.CreateTable(
                name: "INICIALIZACION_NEGOCIO",
                columns: table => new
                {
                    id_inicializacion = table.Column<short>(type: "smallint", nullable: false),
                    id_usuario_propietario = table.Column<int>(type: "int", nullable: false),
                    id_negocio = table.Column<short>(type: "smallint", nullable: true),
                    completada_en_utc = table.Column<DateTime>(type: "datetime2", nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_INICIALIZACION_NEGOCIO", x => x.id_inicializacion);
                    table.CheckConstraint("CK_INICIALIZACION_NEGOCIO", "id_inicializacion = 1 AND id_usuario_propietario = 1 AND ((id_negocio IS NULL AND completada_en_utc IS NULL) OR (id_negocio IS NOT NULL AND completada_en_utc IS NOT NULL))");
                    table.ForeignKey(
                        name: "FK_INICIALIZACION_NEGOCIO_NEGOCIO_id_negocio",
                        column: x => x.id_negocio,
                        principalTable: "NEGOCIO",
                        principalColumn: "id_negocio");
                    table.ForeignKey(
                        name: "FK_INICIALIZACION_NEGOCIO_USUARIO_id_usuario_propietario",
                        column: x => x.id_usuario_propietario,
                        principalTable: "USUARIO",
                        principalColumn: "id_usuario");
                });

            migrationBuilder.CreateTable(
                name: "KARDEX",
                columns: table => new
                {
                    id_kardex = table.Column<long>(type: "bigint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_producto = table.Column<long>(type: "bigint", nullable: false),
                    id_usuario = table.Column<int>(type: "int", nullable: false),
                    id_concepto_kardex = table.Column<short>(type: "smallint", nullable: false),
                    id_operacion_movil = table.Column<Guid>(type: "uniqueidentifier", nullable: false),
                    cantidad = table.Column<int>(type: "int", nullable: false),
                    stock_resultante = table.Column<int>(type: "int", nullable: false),
                    revision_stock_resultante = table.Column<long>(type: "bigint", nullable: false),
                    motivo = table.Column<string>(type: "nvarchar(500)", maxLength: 500, nullable: true),
                    id_kardex_referencia = table.Column<long>(type: "bigint", nullable: true),
                    fecha_hora_utc = table.Column<DateTime>(type: "datetime2", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_KARDEX", x => x.id_kardex);
                    table.UniqueConstraint("AK_KARDEX_id_kardex_id_producto", x => new { x.id_kardex, x.id_producto });
                    table.CheckConstraint("CK_KARDEX_VALORES", "cantidad > 0 AND stock_resultante >= 0 AND revision_stock_resultante > 0 AND (id_concepto_kardex NOT IN (5,6) OR (motivo IS NOT NULL AND LEN(LTRIM(motivo)) > 0)) AND (id_kardex_referencia IS NULL OR (id_kardex_referencia <> id_kardex AND id_concepto_kardex IN (5,6)))");
                    table.ForeignKey(
                        name: "FK_KARDEX_CONCEPTO_KARDEX_id_concepto_kardex",
                        column: x => x.id_concepto_kardex,
                        principalTable: "CONCEPTO_KARDEX",
                        principalColumn: "id_concepto_kardex");
                    table.ForeignKey(
                        name: "FK_KARDEX_KARDEX_id_kardex_referencia_id_producto",
                        columns: x => new { x.id_kardex_referencia, x.id_producto },
                        principalTable: "KARDEX",
                        principalColumns: new[] { "id_kardex", "id_producto" });
                    table.ForeignKey(
                        name: "FK_KARDEX_OPERACION_MOVIL_id_operacion_movil",
                        column: x => x.id_operacion_movil,
                        principalTable: "OPERACION_MOVIL",
                        principalColumn: "id_operacion_movil");
                    table.ForeignKey(
                        name: "FK_KARDEX_PRODUCTO_id_producto",
                        column: x => x.id_producto,
                        principalTable: "PRODUCTO",
                        principalColumn: "id_producto");
                    table.ForeignKey(
                        name: "FK_KARDEX_USUARIO_id_usuario",
                        column: x => x.id_usuario,
                        principalTable: "USUARIO",
                        principalColumn: "id_usuario");
                });

            migrationBuilder.CreateTable(
                name: "PRODUCTO_IMAGEN",
                columns: table => new
                {
                    id_imagen = table.Column<long>(type: "bigint", nullable: false)
                        .Annotation("SqlServer:Identity", "1, 1"),
                    id_producto = table.Column<long>(type: "bigint", nullable: false),
                    id_usuario_carga = table.Column<int>(type: "int", nullable: false),
                    id_carga = table.Column<Guid>(type: "uniqueidentifier", nullable: false),
                    huella_contenido = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    estado = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    actualizada_en_utc = table.Column<DateTime>(type: "datetime2", nullable: false),
                    bucket = table.Column<string>(type: "nvarchar(150)", maxLength: 150, nullable: false),
                    ruta_objeto = table.Column<string>(type: "nvarchar(500)", maxLength: 500, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_PRODUCTO_IMAGEN", x => x.id_imagen);
                    table.CheckConstraint("CK_PRODUCTO_IMAGEN_ESTADO", "estado IN ('CARGA_PENDIENTE','CONFIRMADA','RETIRO_PENDIENTE','RETIRADA','ABANDONADA')");
                    table.ForeignKey(
                        name: "FK_PRODUCTO_IMAGEN_PRODUCTO_id_producto",
                        column: x => x.id_producto,
                        principalTable: "PRODUCTO",
                        principalColumn: "id_producto");
                    table.ForeignKey(
                        name: "FK_PRODUCTO_IMAGEN_USUARIO_id_usuario_carga",
                        column: x => x.id_usuario_carga,
                        principalTable: "USUARIO",
                        principalColumn: "id_usuario");
                });

            migrationBuilder.CreateTable(
                name: "USUARIO_ROL",
                columns: table => new
                {
                    id_usuario = table.Column<int>(type: "int", nullable: false),
                    id_rol = table.Column<short>(type: "smallint", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_USUARIO_ROL", x => x.id_usuario);
                    table.CheckConstraint("CK_USUARIO_ROL_PROPIETARIO", "([id_usuario] = 1 AND [id_rol] = 1) OR ([id_usuario] <> 1 AND [id_rol] <> 1)");
                    table.ForeignKey(
                        name: "FK_USUARIO_ROL_ROL_id_rol",
                        column: x => x.id_rol,
                        principalTable: "ROL",
                        principalColumn: "id_rol");
                    table.ForeignKey(
                        name: "FK_USUARIO_ROL_USUARIO_id_usuario",
                        column: x => x.id_usuario,
                        principalTable: "USUARIO",
                        principalColumn: "id_usuario");
                });

            migrationBuilder.InsertData(
                table: "CONCEPTO_KARDEX",
                columns: new[] { "id_concepto_kardex", "codigo", "esta_activo", "tipo_movimiento" },
                values: new object[,]
                {
                    { (short)1, "ENTRADA_INICIAL", true, "ENTRADA" },
                    { (short)2, "ENTRADA_ABASTECIMIENTO", true, "ENTRADA" },
                    { (short)3, "SALIDA_ALMACEN", true, "SALIDA" },
                    { (short)4, "SALIDA_VENTA", true, "SALIDA" },
                    { (short)5, "AJUSTE_POSITIVO", true, "ENTRADA" },
                    { (short)6, "AJUSTE_NEGATIVO", true, "SALIDA" }
                });

            migrationBuilder.InsertData(
                table: "ESTADO_USUARIO",
                columns: new[] { "id_estado_usuario", "codigo" },
                values: new object[,]
                {
                    { (short)1, "PENDIENTE" },
                    { (short)2, "ACTIVO" },
                    { (short)3, "RECHAZADO" },
                    { (short)4, "SUSPENDIDO" }
                });

            migrationBuilder.InsertData(
                table: "OPCION_MENU",
                columns: new[] { "id_opcion_menu", "codigo", "esta_activa", "orden", "requiere_conexion" },
                values: new object[,]
                {
                    { (short)1, "DASHBOARD", true, (short)1, true },
                    { (short)2, "VENTAS", true, (short)2, false },
                    { (short)3, "INVENTARIO", true, (short)3, false },
                    { (short)4, "REPORTES", true, (short)4, true },
                    { (short)5, "USUARIOS", true, (short)5, true },
                    { (short)6, "AUDITORIA", true, (short)6, true },
                    { (short)7, "CONFIGURACION", true, (short)7, false }
                });

            migrationBuilder.InsertData(
                table: "PERMISO",
                columns: new[] { "id_permiso", "codigo", "esta_activo" },
                values: new object[,]
                {
                    { 1, "CATALOGO.CONSULTAR", true },
                    { 2, "INVENTARIO.CONSULTAR_STOCK", true },
                    { 3, "KARDEX.CONSULTAR_PROPIO", true },
                    { 4, "NEGOCIO.CONSULTAR", true },
                    { 5, "PREFERENCIAS.EDITAR_LOCALES", true },
                    { 6, "PRODUCTO.CREAR", true },
                    { 7, "PRODUCTO.EDITAR", true },
                    { 8, "PRODUCTO.CAMBIAR_ESTADO", true },
                    { 9, "CATEGORIA.CREAR", true },
                    { 10, "CATEGORIA.EDITAR", true },
                    { 11, "CATEGORIA.CAMBIAR_ESTADO", true },
                    { 12, "ATRIBUTO.CREAR", true },
                    { 13, "ATRIBUTO.EDITAR", true },
                    { 14, "CATEGORIA.ASIGNAR_ATRIBUTO", true },
                    { 15, "CATEGORIA.RETIRAR_ATRIBUTO", true },
                    { 16, "IMAGEN.CONSULTAR", true },
                    { 17, "IMAGEN.CARGAR", true },
                    { 18, "IMAGEN.RETIRAR", true },
                    { 19, "KARDEX.CONSULTAR_TODOS", true },
                    { 20, "INVENTARIO.REGISTRAR_ENTRADA_INICIAL", true },
                    { 21, "INVENTARIO.REGISTRAR_ABASTECIMIENTO", true },
                    { 22, "INVENTARIO.REGISTRAR_SALIDA_ALMACEN", true },
                    { 23, "INVENTARIO.REGISTRAR_AJUSTE", true },
                    { 24, "INVENTARIO.COMPENSAR_MOVIMIENTO", true },
                    { 25, "VENTAS.REGISTRAR_SALIDA", true },
                    { 26, "DASHBOARD.CONSULTAR", true },
                    { 27, "REPORTES.CONSULTAR_STOCK", true },
                    { 28, "REPORTES.CONSULTAR_MOVIMIENTOS", true },
                    { 29, "AUDITORIA.CONSULTAR", true },
                    { 30, "USUARIOS.CONSULTAR", true },
                    { 31, "USUARIOS.APROBAR", true },
                    { 32, "USUARIOS.RECHAZAR", true },
                    { 33, "USUARIOS.ASIGNAR_ROL", true },
                    { 34, "USUARIOS.SUSPENDER", true },
                    { 35, "USUARIOS.REACTIVAR", true },
                    { 36, "NEGOCIO.EDITAR", true },
                    { 37, "NEGOCIO.CONFIGURAR_INICIAL", true }
                });

            migrationBuilder.InsertData(
                table: "ROL",
                columns: new[] { "id_rol", "codigo", "esta_activo" },
                values: new object[] { (short)1, "PROPIETARIO", true });

            migrationBuilder.InsertData(
                table: "OPCION_MENU_PERMISO",
                columns: new[] { "id_opcion_menu", "id_permiso" },
                values: new object[,]
                {
                    { (short)1, 26 },
                    { (short)2, 25 },
                    { (short)3, 1 },
                    { (short)4, 27 },
                    { (short)4, 28 },
                    { (short)5, 30 },
                    { (short)6, 29 },
                    { (short)7, 4 },
                    { (short)7, 5 }
                });

            migrationBuilder.InsertData(
                table: "ROL_PERMISO",
                columns: new[] { "id_permiso", "id_rol" },
                values: new object[,]
                {
                    { 1, (short)1 },
                    { 2, (short)1 },
                    { 3, (short)1 },
                    { 4, (short)1 },
                    { 5, (short)1 },
                    { 6, (short)1 },
                    { 7, (short)1 },
                    { 8, (short)1 },
                    { 9, (short)1 },
                    { 10, (short)1 },
                    { 11, (short)1 },
                    { 12, (short)1 },
                    { 13, (short)1 },
                    { 14, (short)1 },
                    { 15, (short)1 },
                    { 16, (short)1 },
                    { 17, (short)1 },
                    { 18, (short)1 },
                    { 19, (short)1 },
                    { 20, (short)1 },
                    { 21, (short)1 },
                    { 22, (short)1 },
                    { 23, (short)1 },
                    { 24, (short)1 },
                    { 25, (short)1 },
                    { 26, (short)1 },
                    { 27, (short)1 },
                    { 28, (short)1 },
                    { 29, (short)1 },
                    { 30, (short)1 },
                    { 31, (short)1 },
                    { 32, (short)1 },
                    { 33, (short)1 },
                    { 34, (short)1 },
                    { 35, (short)1 },
                    { 36, (short)1 },
                    { 37, (short)1 }
                });

            migrationBuilder.CreateIndex(
                name: "IX_ATRIBUTO_nombre",
                table: "ATRIBUTO",
                column: "nombre",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_AUDITORIA_fecha_hora_utc_id_evento",
                table: "AUDITORIA",
                columns: new[] { "fecha_hora_utc", "id_evento" });

            migrationBuilder.CreateIndex(
                name: "IX_AUDITORIA_id_usuario",
                table: "AUDITORIA",
                column: "id_usuario");

            migrationBuilder.CreateIndex(
                name: "IX_CATEGORIA_nombre",
                table: "CATEGORIA",
                column: "nombre",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_CATEGORIA_ATRIBUTO_id_atributo",
                table: "CATEGORIA_ATRIBUTO",
                column: "id_atributo");

            migrationBuilder.CreateIndex(
                name: "IX_CONCEPTO_KARDEX_codigo",
                table: "CONCEPTO_KARDEX",
                column: "codigo",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_ESTADO_USUARIO_codigo",
                table: "ESTADO_USUARIO",
                column: "codigo",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_INICIALIZACION_NEGOCIO_id_negocio",
                table: "INICIALIZACION_NEGOCIO",
                column: "id_negocio",
                unique: true,
                filter: "[id_negocio] IS NOT NULL");

            migrationBuilder.CreateIndex(
                name: "IX_INICIALIZACION_NEGOCIO_id_usuario_propietario",
                table: "INICIALIZACION_NEGOCIO",
                column: "id_usuario_propietario",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_KARDEX_id_concepto_kardex",
                table: "KARDEX",
                column: "id_concepto_kardex");

            migrationBuilder.CreateIndex(
                name: "IX_KARDEX_id_kardex_referencia",
                table: "KARDEX",
                column: "id_kardex_referencia",
                unique: true,
                filter: "[id_kardex_referencia] IS NOT NULL");

            migrationBuilder.CreateIndex(
                name: "IX_KARDEX_id_kardex_referencia_id_producto",
                table: "KARDEX",
                columns: new[] { "id_kardex_referencia", "id_producto" });

            migrationBuilder.CreateIndex(
                name: "IX_KARDEX_id_operacion_movil",
                table: "KARDEX",
                column: "id_operacion_movil",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_KARDEX_id_producto_fecha_hora_utc_id_kardex",
                table: "KARDEX",
                columns: new[] { "id_producto", "fecha_hora_utc", "id_kardex" });

            migrationBuilder.CreateIndex(
                name: "IX_KARDEX_id_usuario_fecha_hora_utc_id_kardex",
                table: "KARDEX",
                columns: new[] { "id_usuario", "fecha_hora_utc", "id_kardex" });

            migrationBuilder.CreateIndex(
                name: "IX_OPCION_MENU_codigo",
                table: "OPCION_MENU",
                column: "codigo",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_OPCION_MENU_orden",
                table: "OPCION_MENU",
                column: "orden",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_OPCION_MENU_PERMISO_id_permiso",
                table: "OPCION_MENU_PERMISO",
                column: "id_permiso");

            migrationBuilder.CreateIndex(
                name: "IX_PERMISO_codigo",
                table: "PERMISO",
                column: "codigo",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_id_categoria",
                table: "PRODUCTO",
                column: "id_categoria");

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_sku",
                table: "PRODUCTO",
                column: "sku",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_ATRIBUTO_id_categoria_id_atributo",
                table: "PRODUCTO_ATRIBUTO",
                columns: new[] { "id_categoria", "id_atributo" });

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_ATRIBUTO_id_producto_id_categoria",
                table: "PRODUCTO_ATRIBUTO",
                columns: new[] { "id_producto", "id_categoria" });

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_IMAGEN_bucket_ruta_objeto",
                table: "PRODUCTO_IMAGEN",
                columns: new[] { "bucket", "ruta_objeto" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_IMAGEN_id_carga",
                table: "PRODUCTO_IMAGEN",
                column: "id_carga",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_IMAGEN_id_producto",
                table: "PRODUCTO_IMAGEN",
                column: "id_producto");

            migrationBuilder.CreateIndex(
                name: "IX_PRODUCTO_IMAGEN_id_usuario_carga",
                table: "PRODUCTO_IMAGEN",
                column: "id_usuario_carga");

            migrationBuilder.CreateIndex(
                name: "IX_ROL_codigo",
                table: "ROL",
                column: "codigo",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_ROL_PERMISO_id_permiso",
                table: "ROL_PERMISO",
                column: "id_permiso");

            migrationBuilder.CreateIndex(
                name: "IX_USUARIO_id_estado_usuario",
                table: "USUARIO",
                column: "id_estado_usuario");

            migrationBuilder.CreateIndex(
                name: "IX_USUARIO_uid_firebase",
                table: "USUARIO",
                column: "uid_firebase",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_USUARIO_ROL_id_rol",
                table: "USUARIO_ROL",
                column: "id_rol");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "AUDITORIA");

            migrationBuilder.DropTable(
                name: "INICIALIZACION_NEGOCIO");

            migrationBuilder.DropTable(
                name: "KARDEX");

            migrationBuilder.DropTable(
                name: "OPCION_MENU_PERMISO");

            migrationBuilder.DropTable(
                name: "PRODUCTO_ATRIBUTO");

            migrationBuilder.DropTable(
                name: "PRODUCTO_IMAGEN");

            migrationBuilder.DropTable(
                name: "ROL_PERMISO");

            migrationBuilder.DropTable(
                name: "USUARIO_ROL");

            migrationBuilder.DropTable(
                name: "NEGOCIO");

            migrationBuilder.DropTable(
                name: "CONCEPTO_KARDEX");

            migrationBuilder.DropTable(
                name: "OPERACION_MOVIL");

            migrationBuilder.DropTable(
                name: "OPCION_MENU");

            migrationBuilder.DropTable(
                name: "CATEGORIA_ATRIBUTO");

            migrationBuilder.DropTable(
                name: "PRODUCTO");

            migrationBuilder.DropTable(
                name: "PERMISO");

            migrationBuilder.DropTable(
                name: "ROL");

            migrationBuilder.DropTable(
                name: "USUARIO");

            migrationBuilder.DropTable(
                name: "ATRIBUTO");

            migrationBuilder.DropTable(
                name: "CATEGORIA");

            migrationBuilder.DropTable(
                name: "ESTADO_USUARIO");
        }
    }
}
