using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Inventario.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class IdentidadDesglosada : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AlterColumn<string>(
                name: "nombre_visible",
                table: "USUARIO",
                type: "nvarchar(150)",
                maxLength: 150,
                nullable: true,
                oldClrType: typeof(string),
                oldType: "nvarchar(150)",
                oldMaxLength: 150);

            migrationBuilder.AddColumn<string>(
                name: "apellidos",
                table: "USUARIO",
                type: "nvarchar(80)",
                maxLength: 80,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "nombre_usuario",
                table: "USUARIO",
                type: "nvarchar(150)",
                maxLength: 150,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "nombres",
                table: "USUARIO",
                type: "nvarchar(35)",
                maxLength: 35,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "nombre_para_mostrar",
                table: "USUARIO",
                type: "nvarchar(150)",
                maxLength: 150,
                nullable: false,
                computedColumnSql: "COALESCE([nombre_visible], [nombres] + N' ' + [apellidos])");

            migrationBuilder.CreateIndex(
                name: "IX_USUARIO_nombre_usuario",
                table: "USUARIO",
                column: "nombre_usuario",
                unique: true,
                filter: "[nombre_usuario] IS NOT NULL");

            migrationBuilder.AddCheckConstraint(
                name: "CK_USUARIO_NOMBRES",
                table: "USUARIO",
                sql: "([nombre_visible] IS NOT NULL AND [nombres] IS NULL AND [apellidos] IS NULL) OR ([nombre_visible] IS NULL AND [nombres] IS NOT NULL AND [apellidos] IS NOT NULL)");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropIndex(
                name: "IX_USUARIO_nombre_usuario",
                table: "USUARIO");

            migrationBuilder.DropCheckConstraint(
                name: "CK_USUARIO_NOMBRES",
                table: "USUARIO");

            migrationBuilder.Sql("""
                UPDATE dbo.USUARIO
                SET nombre_visible = nombre_para_mostrar
                WHERE nombre_visible IS NULL;
                """);

            migrationBuilder.DropColumn(
                name: "nombre_para_mostrar",
                table: "USUARIO");

            migrationBuilder.DropColumn(
                name: "apellidos",
                table: "USUARIO");

            migrationBuilder.DropColumn(
                name: "nombre_usuario",
                table: "USUARIO");

            migrationBuilder.DropColumn(
                name: "nombres",
                table: "USUARIO");

            migrationBuilder.AlterColumn<string>(
                name: "nombre_visible",
                table: "USUARIO",
                type: "nvarchar(150)",
                maxLength: 150,
                nullable: false,
                oldClrType: typeof(string),
                oldType: "nvarchar(150)",
                oldMaxLength: 150,
                oldNullable: true);
        }
    }
}
