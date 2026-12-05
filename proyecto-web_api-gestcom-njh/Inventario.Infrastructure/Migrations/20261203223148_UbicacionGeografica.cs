using Microsoft.EntityFrameworkCore.Migrations;
using NetTopologySuite.Geometries;

#nullable disable

namespace Inventario.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class UbicacionGeografica : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropCheckConstraint(
                name: "CK_NEGOCIO_COORDENADAS",
                table: "NEGOCIO");

            migrationBuilder.RenameColumn(
                name: "celular",
                table: "NEGOCIO",
                newName: "num_celular");

            migrationBuilder.AddColumn<string>(
                name: "enlace_whatsapp",
                table: "NEGOCIO",
                type: "nvarchar(150)",
                maxLength: 150,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "logotipo_url",
                table: "NEGOCIO",
                type: "nvarchar(150)",
                maxLength: 150,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "nombre_propietario",
                table: "NEGOCIO",
                type: "nvarchar(150)",
                maxLength: 150,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "ruc",
                table: "NEGOCIO",
                type: "nvarchar(11)",
                maxLength: 11,
                nullable: true);

            migrationBuilder.AddColumn<Point>(
                name: "ubicacion",
                table: "NEGOCIO",
                type: "geography",
                nullable: true);

            migrationBuilder.Sql("""
                EXEC(N'UPDATE dbo.NEGOCIO
                    SET ubicacion = geography::Point(latitud, longitud, 4326)
                    WHERE latitud IS NOT NULL AND longitud IS NOT NULL;');
                EXEC(N'UPDATE n SET nombre_propietario = u.nombre_para_mostrar
                    FROM dbo.NEGOCIO n
                    JOIN dbo.INICIALIZACION_NEGOCIO i ON i.id_negocio = n.id_negocio
                    JOIN dbo.USUARIO u ON u.id_usuario = i.id_usuario_propietario;');
                """);
            migrationBuilder.DropColumn(name: "latitud", table: "NEGOCIO");
            migrationBuilder.DropColumn(name: "longitud", table: "NEGOCIO");

            migrationBuilder.AddCheckConstraint(
                name: "CK_NEGOCIO_UBICACION",
                table: "NEGOCIO",
                sql: "id_negocio = 1 AND (ubicacion IS NULL OR (ubicacion.STSrid = 4326 AND ubicacion.STGeometryType() = 'Point' AND ubicacion.STIsEmpty() = 0))");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropCheckConstraint(
                name: "CK_NEGOCIO_UBICACION",
                table: "NEGOCIO");

            migrationBuilder.DropColumn(
                name: "enlace_whatsapp",
                table: "NEGOCIO");

            migrationBuilder.DropColumn(
                name: "logotipo_url",
                table: "NEGOCIO");

            migrationBuilder.DropColumn(
                name: "nombre_propietario",
                table: "NEGOCIO");

            migrationBuilder.DropColumn(
                name: "ruc",
                table: "NEGOCIO");

            migrationBuilder.RenameColumn(
                name: "num_celular",
                table: "NEGOCIO",
                newName: "celular");

            migrationBuilder.AddColumn<decimal>(
                name: "latitud",
                table: "NEGOCIO",
                type: "decimal(9,6)",
                precision: 9,
                scale: 6,
                nullable: true);

            migrationBuilder.AddColumn<decimal>(
                name: "longitud",
                table: "NEGOCIO",
                type: "decimal(9,6)",
                precision: 9,
                scale: 6,
                nullable: true);

            migrationBuilder.Sql("""
                UPDATE dbo.NEGOCIO SET latitud = ubicacion.Lat, longitud = ubicacion.Long
                WHERE ubicacion IS NOT NULL;
                """);
            migrationBuilder.DropColumn(name: "ubicacion", table: "NEGOCIO");

            migrationBuilder.AddCheckConstraint(
                name: "CK_NEGOCIO_COORDENADAS",
                table: "NEGOCIO",
                sql: "id_negocio = 1 AND ((latitud IS NULL AND longitud IS NULL) OR (latitud IS NOT NULL AND longitud IS NOT NULL AND latitud BETWEEN -90 AND 90 AND longitud BETWEEN -180 AND 180))");
        }
    }
}
