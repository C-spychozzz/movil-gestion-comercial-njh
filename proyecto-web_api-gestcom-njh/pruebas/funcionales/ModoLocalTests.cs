using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Inventario.Application;
using Inventario.Infrastructure;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using Xunit;

public class ModoLocalTests
{
    [Fact]
    public async Task CuentaLocalPermisosYArchivosFuncionanSinServiciosExternos()
    {
        var ct = TestContext.Current.CancellationToken;
        var nombreBase = $"NJH_Reinicio_Local_{Guid.NewGuid():N}";
        var archivos = Path.Combine(Path.GetTempPath(), nombreBase);
        using var factory = new FabricaLocal().WithWebHostBuilder(host =>
        {
            host.UseEnvironment("Development");
            host.ConfigureAppConfiguration((_, config) => config.AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["ConnectionStrings:Inventario"] = $@"Server=(localdb)\MSSQLLocalDB;Database={nombreBase};Integrated Security=true",
                ["ArchivosLocales:Directorio"] = archivos,
                ["ArchivosLocales:Puerto"] = "5045",
                ["DepuracionUsb"] = "true",
                ["ReinicioPruebas:Base"] = nombreBase,
                ["Logging:LogLevel:Default"] = "Warning"
            }));
            host.ConfigureServices(services => services.AddSingleton<IStartupFilter, OrigenUsb>());
        });
        await using var alcance = factory.Services.CreateAsyncScope();
        var db = alcance.ServiceProvider.GetRequiredService<InventarioDbContext>();
        Assert.Equal(nombreBase, db.Database.GetDbConnection().Database);
        try
        {
            await db.Database.MigrateAsync(ct);
            using var propietario = factory.CreateClient();
            using var administrador = factory.CreateClient();
            var alta = new { correo = "propietario@example.test", clave = "Prueba!123", nombres = "Ana Mari\u0301a", apellidos = "De la Cruz" };
            await Autenticar(propietario, "/api/v1/local/registro", alta);
            var configuracion = new Configuracion("Papelería D'Ávila",
                [new("ADMINISTRADOR", Permisos.Trabajadores["ADMINISTRADOR"])], "Av. Perú 140-B", -12.04m, -77.04m, "987654321");
            await Post(propietario, "/api/v1/configuracion/inicial", configuracion, HttpStatusCode.Created);
            var trabajador = new { correo = "admin@example.test", clave = "Prueba!123", nombres = "Luis", apellidos = "Pérez", trabajador = true };
            await Autenticar(administrador, "/api/v1/local/registro", trabajador);
            var acceso = await administrador.GetFromJsonAsync<Acceso>("/api/v1/me", ct);
            Assert.Equal("PENDIENTE", acceso!.Estado);
            Assert.Empty(acceso.Permisos);
            Assert.Equal(HttpStatusCode.Forbidden, (await administrador.GetAsync("/api/v1/dashboard", ct)).StatusCode);
            await Post(propietario, "/api/v1/usuarios/2/estado",
                new GestionTrabajador("APROBAR", "ADMINISTRADOR"), HttpStatusCode.OK);
            await Autenticar(administrador, "/api/v1/local/sesion", trabajador);
            using var intento = await administrador.PutAsJsonAsync("/api/v1/roles/ADMINISTRADOR/permisos", new PermisosRol(Permisos.Delegables), ct);
            Assert.Equal(HttpStatusCode.Forbidden, intento.StatusCode);
            using var cambio = await propietario.PutAsJsonAsync("/api/v1/roles/ADMINISTRADOR/permisos", new PermisosRol(Permisos.Delegables), ct);
            Assert.Equal(HttpStatusCode.OK, cambio.StatusCode);
            acceso = await administrador.GetFromJsonAsync<Acceso>("/api/v1/me", ct);
            Assert.Contains("NEGOCIO.EDITAR", acceso!.Permisos);
            Assert.Contains(acceso.OpcionesMenu, x => x.Codigo == "USUARIOS");
            using var malNegocio = await administrador.PutAsJsonAsync("/api/v1/negocio",
                new DatosNegocio("Tienda 🌟", null, null, null, "987654321"), ct);
            Assert.Equal(HttpStatusCode.BadRequest, malNegocio.StatusCode);
            using var negocio = await administrador.PutAsJsonAsync("/api/v1/negocio",
                new DatosNegocio("Tienda D'Ávila", null, -12.04m, -77.04m, "987654321"), ct);
            Assert.Equal(HttpStatusCode.OK, negocio.StatusCode);
            Assert.Equal(HttpStatusCode.OK, (await administrador.GetAsync("/api/v1/dashboard", ct)).StatusCode);
            await Post(administrador, "/api/v1/categorias", new NuevaCategoria("Útiles"), HttpStatusCode.Created);
            await Post(administrador, "/api/v1/productos", new NuevoProducto(1, "Lápiz 01", "Lápiz", 2.50m), HttpStatusCode.BadRequest);
            await Post(administrador, "/api/v1/productos", new NuevoProducto(1, "LPZ-01", "Lápiz", 2.50m), HttpStatusCode.Created);
            await Post(administrador, "/api/v1/movimientos",
                new NuevoMovimiento(Guid.NewGuid(), 1, "ENTRADA_INICIAL", 5, null, null, null), HttpStatusCode.Created);
            await Post(administrador, "/api/v1/ventas", new NuevaVenta(Guid.NewGuid(), 1, [new(1, 2)]), HttpStatusCode.Created);
            using var formulario = new MultipartFormDataContent();
            var png = Convert.FromBase64String("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X3XcAAAAASUVORK5CYII=");
            formulario.Add(new StringContent(Guid.NewGuid().ToString()), "idCarga");
            formulario.Add(new ByteArrayContent(png), "archivo", "imagen.png");
            using var carga = await administrador.PostAsync("/api/v1/productos/1/imagenes", formulario, ct);
            Assert.Equal(HttpStatusCode.Created, carga.StatusCode);
            var foto = await administrador.GetFromJsonAsync<JsonElement>("/api/v1/productos/1/imagenes/1/url", ct);
            var urlFoto = new Uri(foto.GetProperty("url").GetString()!);
            Assert.Equal(5045, urlFoto.Port);
            var ruta = urlFoto.PathAndQuery;
            using var anonimo = factory.CreateClient();
            Assert.Equal(png, await anonimo.GetByteArrayAsync(ruta, ct));
            Assert.Equal(HttpStatusCode.NotFound, (await anonimo.GetAsync(ruta + "alterada", ct)).StatusCode);
            using var pdf = await administrador.PostAsJsonAsync("/api/v1/reportes/pdf",
                new SolicitudReportePdf(Guid.NewGuid(), "STOCK", null, null, null), ct);
            pdf.EnsureSuccessStatusCode();
            var reporte = await pdf.Content.ReadFromJsonAsync<JsonElement>(ct);
            var enlace = await administrador.GetFromJsonAsync<JsonElement>(
                $"/api/v1/reportes/pdf/{reporte.GetProperty("idReportePdf").GetInt64()}/url", ct);
            using var descarga = await propietario.GetAsync(new Uri(enlace.GetProperty("url").GetString()!).PathAndQuery, ct);
            descarga.EnsureSuccessStatusCode();
            Assert.Equal("application/pdf", descarga.Content.Headers.ContentType?.MediaType);
            Assert.StartsWith("%PDF-", System.Text.Encoding.ASCII.GetString(await descarga.Content.ReadAsByteArrayAsync(ct)));
#if DEBUG
            await Post(administrador, "/api/v1/depuracion/reinicio", new { }, HttpStatusCode.Forbidden);
            await Post(propietario, "/api/v1/depuracion/reinicio", new { }, HttpStatusCode.OK);
            using var sesionAnterior = await administrador.GetAsync("/api/v1/me", ct);
            Assert.Equal(HttpStatusCode.Unauthorized, sesionAnterior.StatusCode);
            var inicial = await anonimo.GetFromJsonAsync<JsonElement>("/api/v1/configuracion/inicial/estado", ct);
            Assert.Equal("REGISTRO_HABILITADO", inicial.GetProperty("estado").GetString());
            Assert.Empty(Directory.EnumerateFiles(archivos, "*", SearchOption.AllDirectories));
#endif
        }
        finally
        {
            await db.Database.EnsureDeletedAsync(CancellationToken.None);
            if (Directory.Exists(archivos)) Directory.Delete(archivos, recursive: true);
        }

        async Task Autenticar(HttpClient cliente, string ruta, object datos)
        {
            using var respuesta = await cliente.PostAsJsonAsync(ruta, datos, ct);
            respuesta.EnsureSuccessStatusCode();
            var json = await respuesta.Content.ReadFromJsonAsync<JsonElement>(ct);
            cliente.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer",
                json.GetProperty("accessToken").GetString());
        }

        async Task Post(HttpClient cliente, string ruta, object datos, HttpStatusCode estado)
        {
            using var respuesta = await cliente.PostAsJsonAsync(ruta, datos, ct);
            Assert.Equal(estado, respuesta.StatusCode);
        }
    }

    private sealed class FabricaLocal : WebApplicationFactory<Program>
    {
        protected override IHost CreateHost(IHostBuilder builder)
        {
            builder.ConfigureHostConfiguration(config => config.AddInMemoryCollection(
                new Dictionary<string, string?> { ["ModoLocal"] = "true", ["AutenticacionLocal"] = "true" }));
            return base.CreateHost(builder);
        }
    }

    private sealed class OrigenUsb : IStartupFilter
    {
        public Action<IApplicationBuilder> Configure(Action<IApplicationBuilder> next) => app =>
        {
            app.Use(async (contexto, continuar) =>
            {
                contexto.Connection.RemoteIpAddress = IPAddress.Loopback;
                await continuar(contexto);
            });
            next(app);
        };
    }
}
