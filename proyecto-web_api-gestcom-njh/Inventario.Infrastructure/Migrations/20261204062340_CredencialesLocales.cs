using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Inventario.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class CredencialesLocales : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddUniqueConstraint(
                name: "AK_USUARIO_uid_firebase",
                table: "USUARIO",
                column: "uid_firebase");

            migrationBuilder.CreateTable(
                name: "CREDENCIAL_LOCAL",
                columns: table => new
                {
                    uid = table.Column<string>(type: "nvarchar(128)", maxLength: 128, nullable: false, collation: "Latin1_General_100_BIN2"),
                    correo = table.Column<string>(type: "nvarchar(254)", maxLength: 254, nullable: false),
                    hash = table.Column<string>(type: "nvarchar(512)", maxLength: 512, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_CREDENCIAL_LOCAL", x => x.uid);
                    table.ForeignKey(
                        name: "FK_CREDENCIAL_LOCAL_USUARIO_uid",
                        column: x => x.uid,
                        principalTable: "USUARIO",
                        principalColumn: "uid_firebase");
                });

            migrationBuilder.CreateIndex(
                name: "IX_CREDENCIAL_LOCAL_correo",
                table: "CREDENCIAL_LOCAL",
                column: "correo",
                unique: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "CREDENCIAL_LOCAL");

            migrationBuilder.DropUniqueConstraint(
                name: "AK_USUARIO_uid_firebase",
                table: "USUARIO");
        }
    }
}
