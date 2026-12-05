using System.Net;
using System.Net.Http.Json;
using System.Security.Claims;
using System.Text.Encodings.Web;
using System.Text.Json;
using System.Collections.Concurrent;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Security.Cryptography.Xml;
using System.IO.Compression;
using System.Xml;
using System.Xml.Linq;
using System.Xml.Schema;
using Inventario.Application;
using Inventario.Infrastructure;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Logging;
using Microsoft.Extensions.Options;
using Xunit;

public class PrimerRecorridoTests
{
    public static bool EjecutarSunatBeta => Environment.GetEnvironmentVariable("NJH_SUNAT_BETA_EVIDENCIA") is { Length: > 0 };

    [Fact(Skip = "Requiere habilitar explícitamente un envío externo a SUNAT BETA.", SkipUnless = nameof(EjecutarSunatBeta))]
    public async Task BoletaDemoObtieneCdrDelServicioBeta()
    {
        var ct = TestContext.Current.CancellationToken;
        const string ruc = "20000000001";
        var db = $"NJH_Reinicio_Beta_{Guid.NewGuid():N}";
        string evidencia = Path.Combine(Path.GetFullPath(Environment.GetEnvironmentVariable("NJH_SUNAT_BETA_EVIDENCIA")!), db);
        Directory.CreateDirectory(evidencia);
        string pfx = Path.Combine(evidencia, "firma-temporal.pfx");
        using var rsa = RSA.Create(2048);
        using var certificado = new CertificateRequest($"CN=NJH laboratorio {ruc}", rsa, HashAlgorithmName.SHA256,
            RSASignaturePadding.Pkcs1).CreateSelfSigned(DateTimeOffset.UtcNow.AddMinutes(-5), DateTimeOffset.UtcNow.AddDays(1));
        string clave = Convert.ToHexString(RandomNumberGenerator.GetBytes(24));
        using var factory = new WebApplicationFactory<Program>().WithWebHostBuilder(host =>
        {
            host.ConfigureAppConfiguration((_, config) => config.AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["ConnectionStrings:Inventario"] = $@"Server=(localdb)\MSSQLLocalDB;Database={db};Integrated Security=true",
                ["ModoLocal"] = "false",
                ["SunatBeta:BaseDePrueba"] = db,
                ["SunatBeta:RucEmisor"] = ruc,
                ["SunatBeta:CertificadoPfx"] = pfx,
                ["SunatBeta:ClavePfx"] = clave,
                ["Logging:LogLevel:Default"] = "Warning"
            }));
            host.ConfigureServices(services =>
            {
                services.AddAuthentication("Prueba")
                    .AddScheme<AuthenticationSchemeOptions, IdentidadPrueba>("Prueba", _ => { });
                services.AddSingleton<IImagenStorage, AlmacenPrueba>();
                services.AddHttpClient<SunatBetaCliente>().AddHttpMessageHandler(() => new EvidenciaSunat(evidencia));
            });
        });
        await using var scope = factory.Services.CreateAsyncScope();
        var context = scope.ServiceProvider.GetRequiredService<InventarioDbContext>();
        Assert.Equal(db, context.Database.GetDbConnection().Database);
        try
        {
            await File.WriteAllBytesAsync(pfx, certificado.Export(X509ContentType.Pfx, clave), ct);
            await context.Database.MigrateAsync(ct);
            using var cliente = factory.CreateClient();
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "propietario");
            await Post("configuracion/inicial/propietario", new Vinculo("Persona", "Demo"), HttpStatusCode.Created);
            await Post("configuracion/inicial", new Configuracion("Tienda de prueba",
                [new SeleccionRol("CONSULTA", [Permisos.Catalogo])], null, null, null, "987654321"), HttpStatusCode.Created);
            int anterior = RandomNumberGenerator.GetInt32(10_000_000, 99_999_999);
            await context.Database.ExecuteSqlInterpolatedAsync($"""
                INSERT INTO dbo.SERIE_COMPROBANTE (id_negocio, ambiente_sunat, serie, ultimo_correlativo, esta_activa)
                SELECT id_negocio, N'BETA', N'B001', {anterior}, 1 FROM dbo.NEGOCIO
                """, ct);
            var categoria = await Post("categorias", new NuevaCategoria("Papelería"), HttpStatusCode.Created);
            var producto = await Post("productos", new NuevoProducto(categoria.GetProperty("idCategoria").GetInt16(),
                "DEMO-01", "Cuaderno de prueba", 11.80m), HttpStatusCode.Created);
            long idProducto = producto.GetProperty("idProducto").GetInt64();
            await Post("movimientos", new NuevoMovimiento(Guid.NewGuid(), idProducto, "ENTRADA_INICIAL", 1, null, null, null),
                HttpStatusCode.Created);
            var venta = await Post("ventas", new { claveIdempotencia = Guid.NewGuid(), idMetodoPago = 1,
                lineas = new[] { new { idProducto, cantidad = 1 } } }, HttpStatusCode.Created);
            var ruta = $"ventas/{venta.GetProperty("idVenta").GetInt32()}/boleta-beta";
            var boleta = await Post(ruta, new { }, HttpStatusCode.Created);
            long idBoleta = boleta.GetProperty("idBoletaVenta").GetInt64();
            using var resultado = await cliente.PostAsJsonAsync($"/api/v1/{ruta}/{idBoleta}/procesar", new { }, ct);
            string cuerpo = await resultado.Content.ReadAsStringAsync(ct);
            await File.WriteAllTextAsync(Path.Combine(evidencia, "resultado-api.json"), cuerpo, ct);
            var archivos = (AlmacenPrueba)factory.Services.GetRequiredService<IImagenStorage>();
            foreach (string archivo in archivos.Objetos.Keys)
                await File.WriteAllBytesAsync(Path.Combine(evidencia, Path.GetFileName(archivo)),
                    await archivos.Leer(archivos.Bucket, archivo, ct), ct);

            Assert.True(resultado.StatusCode == HttpStatusCode.OK, $"NJH devolvió HTTP {(int)resultado.StatusCode}: {cuerpo}");
            using var json = JsonDocument.Parse(cuerpo);
            Assert.Equal("ACEPTADO", json.RootElement.GetProperty("estadoComprobante").GetString());
            Assert.Equal("0", json.RootElement.GetProperty("codigoRespuestaSunat").GetString());
            string nombre = $"{ruc}-03-B001-{boleta.GetProperty("correlativo").GetInt64()}";
            using var cdr = ZipFile.OpenRead(Path.Combine(evidencia, nombre + ".zip"));
            Assert.NotNull(cdr.GetEntry($"R-{nombre}.xml"));

            async Task<JsonElement> Post(string endpoint, object datos, HttpStatusCode esperado)
            {
                using var respuesta = await cliente.PostAsJsonAsync($"/api/v1/{endpoint}", datos, ct);
                var texto = await respuesta.Content.ReadAsStringAsync(ct);
                Assert.True(respuesta.StatusCode == esperado, $"{endpoint}: HTTP {(int)respuesta.StatusCode}: {texto}");
                return JsonSerializer.Deserialize<JsonElement>(texto);
            }
        }
        finally
        {
            File.Delete(pfx);
            await context.Database.EnsureDeletedAsync(CancellationToken.None);
        }
    }

    private sealed class EvidenciaSunat(string directorio) : DelegatingHandler
    {
        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            var respuesta = await base.SendAsync(request, ct);
            await File.WriteAllTextAsync(Path.Combine(directorio, "respuesta-http-sunat.txt"),
                $"{DateTimeOffset.UtcNow:O} {request.Method} {request.RequestUri} HTTP {(int)respuesta.StatusCode}", ct);
            return respuesta;
        }
    }

    [Fact]
    public async Task AsistenteCatalogoYVentaSonConsistentesConReintentosConcurrentes()
    {
        var ct = TestContext.Current.CancellationToken;
        var db = $"NJH_Reinicio_Pruebas_{Guid.NewGuid():N}";
        using var rsa = RSA.Create(2048);
        using var certificado = new CertificateRequest("CN=NJH prueba local", rsa, HashAlgorithmName.SHA256,
            RSASignaturePadding.Pkcs1).CreateSelfSigned(DateTimeOffset.UtcNow.AddMinutes(-1), DateTimeOffset.UtcNow.AddDays(1));
        string pfx = Path.Combine(Path.GetTempPath(), db + ".pfx");
        await File.WriteAllBytesAsync(pfx, certificado.Export(X509ContentType.Pfx), ct);
        var transporteSunat = new SunatPrueba();
        using var factory = new WebApplicationFactory<Program>().WithWebHostBuilder(host =>
        {
            host.ConfigureAppConfiguration((_, config) => config.AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["ConnectionStrings:Inventario"] = $@"Server=(localdb)\MSSQLLocalDB;Database={db};Integrated Security=true",
                ["DepuracionUsb"] = "true",
                ["SunatBeta:BaseDePrueba"] = db,
                ["SunatBeta:RucEmisor"] = "20000000001",
                ["SunatBeta:CertificadoPfx"] = pfx,
                ["Logging:LogLevel:Default"] = "Warning"
            }));
            host.ConfigureServices(services =>
            {
                services.AddAuthentication("Prueba")
                    .AddScheme<AuthenticationSchemeOptions, IdentidadPrueba>("Prueba", _ => { });
                services.AddSingleton<IImagenStorage, AlmacenPrueba>();
                services.AddSingleton(new SunatBetaCliente(new HttpClient(transporteSunat)));
            });
        });
        await using var scope = factory.Services.CreateAsyncScope();
        var context = scope.ServiceProvider.GetRequiredService<InventarioDbContext>();
        Assert.Equal(db, context.Database.GetDbConnection().Database);
        try
        {
            var migrador = context.GetService<IMigrator>();
            await migrador.MigrateAsync("20261203075410_CelularNegocio", ct);
            await context.Database.ExecuteSqlRawAsync(
                "INSERT INTO dbo.USUARIO (id_usuario, uid_firebase, nombre_visible, id_estado_usuario) VALUES (2, N'cuenta-previa', N'Cuenta previa', 2)",
                ct);
            await context.Database.ExecuteSqlRawAsync("""
                INSERT INTO dbo.NEGOCIO (id_negocio, nombre_comercial, latitud, longitud, celular)
                VALUES (1, N'Tienda anterior', -12.046374, -77.042793, N'987654321')
                """, ct);
            await migrador.MigrateAsync("20261204062340_CredencialesLocales", ct);
            await context.Database.ExecuteSqlRawAsync("""
                INSERT INTO dbo.REPORTE_PDF (id_usuario, id_solicitud, tipo_reporte, filtros_json, estado,
                    bucket, ruta_objeto, solicitado_en_utc, generado_en_utc)
                VALUES (2, NEWID(), N'STOCK', N'{{}}', N'DISPONIBLE',
                    N'njh-local', N'documentos/reportes/previo.pdf', SYSUTCDATETIME(), SYSUTCDATETIME())
                """, ct);
            await context.Database.MigrateAsync(ct);
            Assert.Equal("njh-local/documentos/reportes/previo.pdf", await context.Database.SqlQueryRaw<string>(
                "SELECT referencia_storage AS Value FROM dbo.REPORTE_PDF WHERE id_usuario = 2").SingleAsync(ct));
            await context.Database.ExecuteSqlRawAsync("DELETE FROM dbo.REPORTE_PDF WHERE id_usuario = 2", ct);
            Assert.Equal("Cuenta previa", await context.Database.SqlQueryRaw<string>(
                "SELECT nombre_para_mostrar AS Value FROM dbo.USUARIO WHERE id_usuario = 2 AND nombres IS NULL AND apellidos IS NULL")
                .SingleAsync(ct));
            Assert.Equal(1, await context.Database.SqlQueryRaw<int>("""
                SELECT COUNT(*) AS Value FROM dbo.NEGOCIO
                WHERE num_celular = N'987654321' AND ubicacion.STEquals(geography::Point(-12.046374, -77.042793, 4326)) = 1
                """).SingleAsync(ct));
            await context.Database.ExecuteSqlRawAsync("DELETE FROM dbo.NEGOCIO WHERE id_negocio = 1", ct);
            using var cliente = factory.CreateClient();
            var estado = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/configuracion/inicial/estado", ct);
            Assert.Equal("CONFIGURACION_PENDIENTE", estado.GetProperty("estado").GetString());
            Assert.Equal(HttpStatusCode.Unauthorized, (await cliente.GetAsync("/api/v1/catalogo", ct)).StatusCode);
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "sin-verificar");
            await Post("configuracion/inicial/propietario", new Vinculo("Otra", "Persona"), HttpStatusCode.Forbidden);
            cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "propietario");
            await Post("configuracion/inicial/propietario", new Vinculo("Ana", "Cruz"), HttpStatusCode.Forbidden);
            await context.Database.ExecuteSqlRawAsync("DELETE FROM dbo.USUARIO WHERE id_usuario = 2", ct);
            estado = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/configuracion/inicial/estado", ct);
            Assert.Equal("REGISTRO_HABILITADO", estado.GetProperty("estado").GetString());
            cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "otro-verificado");
            await Post("usuarios/registro", new Vinculo("Otra", "Persona"), HttpStatusCode.Forbidden);
            cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "sin-verificar");
            await Post("configuracion/inicial/propietario", new Vinculo("Otra", "Persona"), HttpStatusCode.Forbidden);
            Assert.Equal(0, await context.Database.SqlQueryRaw<int>("SELECT COUNT(*) AS Value FROM dbo.USUARIO")
                .SingleAsync(ct));
            cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "propietario");
            await Post("configuracion/inicial/propietario", new { nombres = "Ana  María", apellidos = "De la Cruz" },
                HttpStatusCode.BadRequest);
            await Post("configuracion/inicial/propietario", new { nombres = " Ana María ", apellidos = " De la Cruz " },
                HttpStatusCode.Created);
            Assert.Equal("Ana María|De la Cruz", await context.Database.SqlQueryRaw<string>(
                "SELECT CONCAT(nombres, N'|', apellidos) AS Value FROM dbo.USUARIO WHERE id_usuario = 1 AND nombre_usuario IS NULL")
                .SingleAsync(ct));
            var primerAcceso = await cliente.GetFromJsonAsync<Acceso>("/api/v1/me", ct);
            Assert.NotNull(primerAcceso);
            Assert.True(primerAcceso.EsPropietarioInicial);
            Assert.Equal(new[] { "PROPIETARIO" }, primerAcceso.Roles);
#if DEBUG
            var reinicio = scope.ServiceProvider.GetRequiredService<InventarioSql>();
            Assert.Equal(409, (await reinicio.ReiniciarPruebas("propietario", db,
                (_, _) => Task.FromResult(EstadoReinicioFirebase.SinConfirmar), ct)).Estado);
            Assert.Equal("CONFIGURACION_PENDIENTE", await reinicio.EstadoInicial(ct));
            var conOtrasCuentas = await reinicio.ReiniciarPruebas("propietario", db,
                (_, _) => Task.FromResult(EstadoReinicioFirebase.OtrasCuentas), ct);
            Assert.Equal(200, conOtrasCuentas.Estado);
            Assert.Equal("ACCESO_TRABAJADOR", JsonSerializer.SerializeToElement(conOtrasCuentas.Datos).GetProperty("estado").GetString());
            Assert.Equal("CONFIGURACION_PENDIENTE", await reinicio.EstadoInicial(ct));
            Assert.Equal("SUSPENDIDO", (await reinicio.ConsultarAcceso("propietario", ct)).Estado);
            var sinCuentas = await reinicio.ReiniciarPruebas("propietario", db,
                (_, _) => Task.FromResult(EstadoReinicioFirebase.Vacio), ct);
            Assert.Equal(200, sinCuentas.Estado);
            Assert.Equal("REGISTRO_HABILITADO", JsonSerializer.SerializeToElement(sinCuentas.Datos).GetProperty("estado").GetString());
            Assert.Equal("REGISTRO_HABILITADO", await reinicio.EstadoInicial(ct));
            await Post("configuracion/inicial/propietario", new Vinculo("Ana", "Cruz"), HttpStatusCode.Created);
#endif
            await Post("configuracion/inicial/propietario", new Vinculo(null, null), HttpStatusCode.OK);
            estado = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/configuracion/inicial/estado", ct);
            Assert.Equal("CONFIGURACION_PENDIENTE", estado.GetProperty("estado").GetString());
            cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "otro-verificado");
            await Post("configuracion/inicial/propietario", new Vinculo("Otra", "Persona"), HttpStatusCode.Forbidden);
            await Post("usuarios/registro", new Vinculo("Otra", "Persona"), HttpStatusCode.Forbidden);
            cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "propietario");
            Assert.Equal(HttpStatusCode.Forbidden, (await cliente.GetAsync("/api/v1/catalogo", ct)).StatusCode);

            var configuracion = new Configuracion("Tienda de prueba", Permisos.Trabajadores
                .Select(r => new SeleccionRol(r.Key.Replace('_', ' ').ToLowerInvariant(), r.Value))
                .Append(new SeleccionRol("gestión", [Permisos.Catalogo])).ToArray(), null, -12.046374m, -77.042793m, "987654321");
            await Post("configuracion/inicial", configuracion with
            {
                Roles = [.. configuracion.Roles, new SeleccionRol("GESTIÓN", [Permisos.Catalogo])]
            }, HttpStatusCode.BadRequest);
            await Post("configuracion/inicial", configuracion, HttpStatusCode.Created);
            Assert.Equal(4326, await context.Database.SqlQueryRaw<int>(
                "SELECT ubicacion.STSrid AS Value FROM dbo.NEGOCIO WHERE id_negocio = 1").SingleAsync(ct));
            var mapa = await cliente.GetFromJsonAsync<DatosNegocio>("/api/v1/negocio", ct);
            Assert.Equal(configuracion.Latitud, mapa!.Latitud);
            Assert.Equal(configuracion.Longitud, mapa.Longitud);
            estado = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/configuracion/inicial/estado", ct);
            Assert.Equal("PROPIETARIO_REGISTRADO", estado.GetProperty("estado").GetString());
            await Post("configuracion/inicial", configuracion, HttpStatusCode.Conflict);
            cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "sin-verificar");
            await Post("usuarios/registro", new Vinculo("Otra", "Persona"), HttpStatusCode.Forbidden);
            cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "vendedor");
            await Post("usuarios/registro", new Vinculo("Juan", "Pérez2"), HttpStatusCode.BadRequest);
            await Post("usuarios/registro", new Vinculo("Juan", "Pérez"), HttpStatusCode.Created);
            await Post("usuarios/registro", new Vinculo(null, null), HttpStatusCode.OK);
            var pendiente = await cliente.GetFromJsonAsync<Acceso>("/api/v1/me", ct);
            Assert.Equal("PENDIENTE", pendiente!.Estado);
            Assert.Empty(pendiente.Permisos);
            cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
            cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", "propietario");
            var acceso = await cliente.GetFromJsonAsync<Acceso>("/api/v1/me", ct);
            var rolesDisponibles = await cliente.GetFromJsonAsync<SeleccionRol[]>("/api/v1/configuracion/inicial/roles", ct);
            Assert.Contains(rolesDisponibles!, rol => rol.Codigo == "GESTIÓN");
            Assert.Equal(7, acceso!.OpcionesMenu.Length);
            Assert.Equal(TimeSpan.FromHours(24), acceso.AccesoLocalHastaUtc - acceso.ValidadoEnUtc);

            var categoria = await Post("categorias", new NuevaCategoria("Papelería"), HttpStatusCode.Created);
            var producto = await Post("productos", new NuevoProducto(categoria.GetProperty("idCategoria").GetInt16(),
                "A5", "Cuaderno", 3m), HttpStatusCode.Created);
            var id = producto.GetProperty("idProducto").GetInt64();
            await Post("atributos", new DatosAtributo("Formato", "CADENA"), HttpStatusCode.Created);
            var otraCategoria = await Post("categorias", new NuevaCategoria("Librería"), HttpStatusCode.Created);
            short categoriaEdicion = otraCategoria.GetProperty("idCategoria").GetInt16();
            var catalogoGestion = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/catalogo/gestion", ct);
            var idAtributo = catalogoGestion.GetProperty("atributos")[0].GetProperty("idAtributo").GetInt32();
            await Put($"categorias/{categoriaEdicion}/atributos/{idAtributo}", new VínculoAtributo(true), HttpStatusCode.OK);
            await Put($"productos/{id}", new NuevoProducto(categoriaEdicion, "A5", "Cuaderno A5", 3m), HttpStatusCode.BadRequest);
            await Put($"productos/{id}", new NuevoProducto(categoriaEdicion, "A5", "Cuaderno A5", 3m,
                Atributos: [new(idAtributo, "A5")]), HttpStatusCode.OK);
            var detalle = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/productos/{id}/detalle", ct);
            Assert.Equal("A5", detalle.GetProperty("atributos")[0].GetProperty("valor").GetString());
            await Put($"atributos/{idAtributo}", new DatosAtributo("Formato", "ENTERO"), HttpStatusCode.Conflict);
            await Put($"categorias/{categoriaEdicion}/estado", new EstadoRecurso(false), HttpStatusCode.Conflict);
            await Put("negocio", new DatosNegocio("Tienda NJH", "Dirección de prueba", -12.0464m, -77.0428m, "987654321"), HttpStatusCode.OK);

            var uuidFoto = Guid.NewGuid();
            byte[] foto = Convert.FromBase64String("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X3XcAAAAASUVORK5CYII=");
            var remota = (AlmacenPrueba)factory.Services.GetRequiredService<IImagenStorage>();
            remota.PerderRespuesta = true;
            await CargarFoto(uuidFoto, foto, HttpStatusCode.ServiceUnavailable);
            await CargarFoto(uuidFoto, foto, HttpStatusCode.Created);
            await CargarFoto(uuidFoto, foto, HttpStatusCode.OK);
            Assert.Single(remota.Objetos);
            var fotoDistinta = (byte[])foto.Clone();
            fotoDistinta[^1] ^= 1;
            await CargarFoto(uuidFoto, fotoDistinta, HttpStatusCode.Conflict);
            var fotos = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/productos/{id}/imagenes", ct);
            var idImagen = fotos[0].GetProperty("idImagen").GetInt64();
            Assert.StartsWith("https://", fotos[0].GetProperty("url").GetString());
            Assert.Equal($"https://storage.example.test/storage/v1/object/authenticated/test/productos/{id}/{uuidFoto:D}",
                await context.Database.SqlQuery<string>(
                    $"SELECT referencia_storage AS Value FROM dbo.PRODUCTO_IMAGEN WHERE id_imagen = {idImagen}").SingleAsync(ct));
            var catalogoConFoto = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/catalogo", ct);
            Assert.Equal(idImagen, catalogoConFoto.GetProperty("productos")[0].GetProperty("idImagenPrincipal").GetInt64());
            Assert.Equal(HttpStatusCode.OK,
                (await cliente.GetAsync($"/api/v1/productos/{id}/imagenes/{idImagen}/url", ct)).StatusCode);
            remota.FallarRetiro = true;
            using var retiro = await cliente.DeleteAsync($"/api/v1/productos/{id}/imagenes/{idImagen}", ct);
            Assert.Equal(HttpStatusCode.Accepted, retiro.StatusCode);
            fotos = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/productos/{id}/imagenes", ct);
            Assert.Empty(fotos.EnumerateArray());
            Assert.Equal(HttpStatusCode.NotFound,
                (await cliente.GetAsync($"/api/v1/productos/{id}/imagenes/{idImagen}/url", ct)).StatusCode);
            remota.FallarRetiro = false;
            await scope.ServiceProvider.GetRequiredService<IImagenes>().Conciliar(ct);
            Assert.Empty(remota.Objetos);

            await Post("movimientos", new NuevoMovimiento(Guid.NewGuid(), id, "ENTRADA_INICIAL", 5, null, null, null), HttpStatusCode.Created);
            var salida = new NuevoMovimiento(Guid.NewGuid(), id, "SALIDA_VENTA", 3, null, null, null);
            var simultaneas = await Task.WhenAll(cliente.PostAsJsonAsync("/api/v1/movimientos", salida, ct),
                cliente.PostAsJsonAsync("/api/v1/movimientos", salida, ct));
            Assert.Equal(new[] { HttpStatusCode.OK, HttpStatusCode.Created }, simultaneas.Select(r => r.StatusCode).Order());
            Assert.Equal(await simultaneas[0].Content.ReadAsStringAsync(ct), await simultaneas[1].Content.ReadAsStringAsync(ct));
            await Post("movimientos", salida with { Cantidad = 1 }, HttpStatusCode.Conflict);
            await Post("movimientos", salida with { IdOperacionMovil = Guid.NewGuid() }, HttpStatusCode.Conflict);
            var confirmacion = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/movimientos/operaciones/{salida.IdOperacionMovil}", ct);
            Assert.False(confirmacion.TryGetProperty("stockConfirmado", out _));
            using var catalogo = await cliente.GetAsync("/api/v1/catalogo", ct);
            var datos = await catalogo.Content.ReadFromJsonAsync<JsonElement>(ct);
            Assert.Equal(2, datos.GetProperty("productos")[0].GetProperty("stockConfirmado").GetInt32());
            var resumen = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/dashboard", ct);
            Assert.Equal(2, resumen.GetProperty("existencias").GetProperty("unidades").GetInt64());
            Assert.Equal(2, resumen.GetProperty("movimientos").GetArrayLength());
            var actividad = resumen.GetProperty("actividad").EnumerateArray().ToArray();
            Assert.Equal(5, actividad.Sum(dia => dia.GetProperty("entradas").GetInt64()));
            Assert.Equal(3, actividad.Sum(dia => dia.GetProperty("ventas").GetInt64()));
            Assert.Equal(9m, actividad.Sum(dia => dia.GetProperty("valorEstimado").GetDecimal()));
            var reporteStock = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/reportes/stock?producto={id}", ct);
            Assert.Equal(2, reporteStock.GetProperty("productos")[0].GetProperty("stockConfirmado").GetInt32());
            var reporteKardex = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/reportes/movimientos?producto={id}&limite=1", ct);
            var cursorKardex = reporteKardex.GetProperty("siguiente").GetInt64();
            var segundaPagina = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/reportes/movimientos?producto={id}&limite=1&cursor={cursorKardex}", ct);
            Assert.Equal("ENTRADA_INICIAL", segundaPagina.GetProperty("movimientos")[0].GetProperty("codigoConcepto").GetString());
            var historialAuditoria = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/auditoria?limite=1", ct);
            var idEvento = historialAuditoria.GetProperty("eventos")[0].GetProperty("idEvento").GetInt64();
            var evento = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/auditoria/{idEvento}", ct);
            Assert.Equal("RETIRAR_IMAGEN", evento.GetProperty("accion").GetString());
            cliente.DefaultRequestHeaders.IfNoneMatch.Add(catalogo.Headers.ETag!);
            Assert.Equal(HttpStatusCode.NotModified, (await cliente.GetAsync("/api/v1/catalogo", ct)).StatusCode);
            cliente.DefaultRequestHeaders.IfNoneMatch.Clear();

            await Post("usuarios/2/estado", new GestionTrabajador("APROBAR", "PROPIETARIO"), HttpStatusCode.BadRequest);
            await Post("usuarios/2/estado", new GestionTrabajador("APROBAR", "VENDEDOR"), HttpStatusCode.OK);
            await Post("usuarios/1/estado", new GestionTrabajador("SUSPENDER", null), HttpStatusCode.Forbidden);

            CambiarIdentidad("vendedor");
            Assert.Equal(HttpStatusCode.NotFound,
                (await cliente.GetAsync($"/api/v1/movimientos/operaciones/{salida.IdOperacionMovil}", ct)).StatusCode);
            var historial = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/productos/{id}/movimientos", ct);
            Assert.Empty(historial.GetProperty("movimientos").EnumerateArray());
            Assert.Equal(HttpStatusCode.Forbidden, (await cliente.GetAsync("/api/v1/usuarios", ct)).StatusCode);
            Assert.Equal(HttpStatusCode.Forbidden, (await cliente.GetAsync("/api/v1/auditoria", ct)).StatusCode);
            Assert.Equal(HttpStatusCode.Forbidden, (await cliente.GetAsync("/api/v1/reportes/stock", ct)).StatusCode);
            Assert.Equal(HttpStatusCode.Forbidden, (await cliente.GetAsync($"/api/v1/productos/{id}/imagenes", ct)).StatusCode);
            await Post("movimientos", salida with { IdOperacionMovil = Guid.NewGuid(), CodigoConcepto = "SALIDA_ALMACEN", Cantidad = 1 },
                HttpStatusCode.Forbidden);
            await Post("movimientos", salida, HttpStatusCode.Conflict);
            var ventaTrabajador = await Post("movimientos", salida with { IdOperacionMovil = Guid.NewGuid(), Cantidad = 2 },
                HttpStatusCode.Created);
            Assert.Equal(0, ventaTrabajador.GetProperty("stockConfirmado").GetInt32());

            CambiarIdentidad("propietario");
            var compensacion = new NuevoMovimiento(Guid.NewGuid(), id, "AJUSTE_POSITIVO", 2, "Corrección",
                ventaTrabajador.GetProperty("revisionStock").GetInt64(), ventaTrabajador.GetProperty("idMovimiento").GetInt64());
            await Post("movimientos", compensacion with { RevisionStockEsperada = 0 }, HttpStatusCode.Conflict);
            await Post("movimientos", compensacion, HttpStatusCode.Created);
            await Post("movimientos", compensacion, HttpStatusCode.OK);
            var repetida = await Post("movimientos", compensacion with { IdOperacionMovil = Guid.NewGuid() }, HttpStatusCode.Conflict);
            Assert.Equal("MOVIMIENTO_YA_COMPENSADO", repetida.GetProperty("codigo").GetString());
            await Post("usuarios/2/estado", new GestionTrabajador("SUSPENDER", null), HttpStatusCode.OK);
            CambiarIdentidad("vendedor");
            Assert.Equal(HttpStatusCode.Forbidden, (await cliente.GetAsync("/api/v1/catalogo", ct)).StatusCode);

            CambiarIdentidad("propietario");
            var claveVenta = Guid.NewGuid();
            var solicitudVenta = new { claveIdempotencia = claveVenta, idMetodoPago = 1,
                lineas = new[] { new { idProducto = id, cantidad = 2 } } };
            var ventasSimultaneas = await Task.WhenAll(cliente.PostAsJsonAsync("/api/v1/ventas", solicitudVenta, ct),
                cliente.PostAsJsonAsync("/api/v1/ventas", solicitudVenta, ct));
            Assert.Equal(new[] { HttpStatusCode.OK, HttpStatusCode.Created }, ventasSimultaneas.Select(r => r.StatusCode).Order());
            using var ventaPrimera = ventasSimultaneas[0];
            using var ventaRepetida = ventasSimultaneas[1];
            Assert.Equal(await ventaPrimera.Content.ReadAsStringAsync(ct), await ventaRepetida.Content.ReadAsStringAsync(ct));
            var venta = (await ventaPrimera.Content.ReadFromJsonAsync<JsonElement>(ct));
            var idVenta = venta.GetProperty("idVenta").GetInt32();
            Assert.Equal(6m, venta.GetProperty("total").GetDecimal());
            Assert.Equal(3m, venta.GetProperty("lineas")[0].GetProperty("precioUnitarioVenta").GetDecimal());
            var registroVentas = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/dashboard", ct);
            Assert.Equal(6m, registroVentas.GetProperty("totalVentasRegistradas").GetDecimal());
            Assert.Equal("America/Lima", registroVentas.GetProperty("zonaHoraria").GetString());
            var serieVentas = registroVentas.GetProperty("ventasDiarias").EnumerateArray().ToArray();
            Assert.Equal(7, serieVentas.Length);
            Assert.Equal(7, registroVentas.GetProperty("actividad").GetArrayLength());
            var diaVenta = Assert.Single(serieVentas, dia => dia.GetProperty("cantidad").GetInt32() > 0);
            Assert.Equal(DateTime.Parse(venta.GetProperty("fechaHoraVenta").GetString()!, null,
                    System.Globalization.DateTimeStyles.AdjustToUniversal).AddHours(-5).ToString("yyyy-MM-dd"),
                diaVenta.GetProperty("dia").GetString()![..10]);
            Assert.Equal(6m, diaVenta.GetProperty("total").GetDecimal());
            await Post("ventas", solicitudVenta, HttpStatusCode.OK);
            await Post("ventas", solicitudVenta with { lineas = [new { idProducto = id, cantidad = 1 }] },
                HttpStatusCode.Conflict);
            var cero = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/catalogo", ct);
            Assert.Equal(0, cero.GetProperty("productos")[0].GetProperty("stockConfirmado").GetInt32());
            var pedidosBoleta = await Task.WhenAll(cliente.PostAsync($"/api/v1/ventas/{idVenta}/boleta-beta", null, ct),
                cliente.PostAsync($"/api/v1/ventas/{idVenta}/boleta-beta", null, ct));
            Assert.Equal(new[] { HttpStatusCode.OK, HttpStatusCode.Created }, pedidosBoleta.Select(r => r.StatusCode).Order());
            var boleta = await pedidosBoleta[0].Content.ReadFromJsonAsync<JsonElement>(ct);
            Assert.Equal(1, boleta.GetProperty("correlativo").GetInt64());
            var idBoleta = boleta.GetProperty("idBoletaVenta").GetInt64();
            var enlaceBoleta = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/ventas/{idVenta}/boleta-beta/{idBoleta}/pdf", ct);
            Assert.StartsWith("https://", enlaceBoleta.GetProperty("url").GetString());
            string procesar = $"ventas/{idVenta}/boleta-beta/{idBoleta}/procesar";
            var pendienteSunat = await Post(procesar, new { }, HttpStatusCode.Accepted);
            Assert.Equal("CONFIRMACION_PENDIENTE", pendienteSunat.GetProperty("estadoComprobante").GetString());
            var confirmadaSunat = await Post(procesar, new { }, HttpStatusCode.OK);
            Assert.Equal("ACEPTADO", confirmadaSunat.GetProperty("estadoComprobante").GetString());
            Assert.Equal(1, confirmadaSunat.GetProperty("correlativo").GetInt64());
            await Post(procesar, new { }, HttpStatusCode.OK);
            Assert.Equal(1, transporteSunat.Envios);
            Assert.Equal(1, transporteSunat.Consultas);
            foreach (var tipo in new[] { "xml", "cdr" })
            {
                var enlace = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/ventas/{idVenta}/boleta-beta/{idBoleta}/{tipo}", ct);
                Assert.StartsWith("https://", enlace.GetProperty("url").GetString());
            }
            var documento = new XmlDocument { PreserveWhitespace = true, XmlResolver = null };
            documento.LoadXml(transporteSunat.Xml!);
            var firma = new SignedXml(documento);
            firma.LoadXml((XmlElement)documento.GetElementsByTagName("Signature", SignedXml.XmlDsigNamespaceUrl)[0]!);
            Assert.True(firma.CheckSignature(certificado, true));
            if (Environment.GetEnvironmentVariable("NJH_UBL_INVOICE_XSD") is { Length: > 0 } xsd)
            {
                var esquemas = new XmlSchemaSet { XmlResolver = new XmlUrlResolver() };
                string firmaXsd = Path.GetFullPath(Path.Combine(Path.GetDirectoryName(xsd)!, "..", "common",
                    "UBL-xmldsig-core-schema-2.1.xsd"));
                using var lectorFirma = XmlReader.Create(firmaXsd, new XmlReaderSettings
                    { DtdProcessing = DtdProcessing.Parse, XmlResolver = null });
                esquemas.Add(null, lectorFirma);
                esquemas.Add(null, xsd);
                XDocument.Parse(transporteSunat.Xml!).Validate(esquemas, (_, e) => Assert.Fail(e.Message));
            }
            foreach (var ruta in remota.Objetos.Keys) await remota.Borrar(remota.Bucket, ruta, ct);
            await Post($"ventas/{idVenta}/anulacion", new { motivo = "Prueba" }, HttpStatusCode.OK);
            await Post($"ventas/{idVenta}/anulacion", new { motivo = "Prueba" }, HttpStatusCode.OK);
            var repuesto = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/catalogo", ct);
            Assert.Equal(2, repuesto.GetProperty("productos")[0].GetProperty("stockConfirmado").GetInt32());
            var dashboardTrasAnulacion = await cliente.GetFromJsonAsync<JsonElement>("/api/v1/dashboard", ct);
            Assert.All(dashboardTrasAnulacion.GetProperty("ventasDiarias").EnumerateArray(),
                dia => Assert.Equal(0, dia.GetProperty("cantidad").GetInt32()));

            var pdf = new { idSolicitud = Guid.NewGuid(), tipoReporte = "STOCK", idProducto = id };
            var sinMovimientos = await Post("reportes/pdf", new
            {
                idSolicitud = Guid.NewGuid(), tipoReporte = "MOVIMIENTOS", idProducto = id, desde = "1900-01-01", hasta = "1900-01-31"
            }, HttpStatusCode.UnprocessableEntity);
            Assert.Equal("REPORTE_SIN_DATOS", sinMovimientos.GetProperty("codigo").GetString());
            var sinStock = await Post("reportes/pdf", pdf with { idSolicitud = Guid.NewGuid(), idProducto = long.MaxValue },
                HttpStatusCode.UnprocessableEntity);
            Assert.Equal("REPORTE_SIN_DATOS", sinStock.GetProperty("codigo").GetString());
            var generado = await Post("reportes/pdf", pdf, HttpStatusCode.Created);
            var idPdf = generado.GetProperty("idReportePdf").GetInt64();
            Assert.Equal("%PDF-", remota.CabeceraPdf);
            Assert.Equal(idPdf, (await Post("reportes/pdf", pdf, HttpStatusCode.OK)).GetProperty("idReportePdf").GetInt64());
            await Post("reportes/pdf", pdf with { idProducto = id + 1 }, HttpStatusCode.Conflict);
            var enlacePdf = await cliente.GetFromJsonAsync<JsonElement>($"/api/v1/reportes/pdf/{idPdf}/url", ct);
            Assert.StartsWith("https://", enlacePdf.GetProperty("url").GetString());

            CambiarIdentidad("intruso");
            Assert.Equal(HttpStatusCode.Forbidden,
                (await cliente.GetAsync($"/api/v1/reportes/pdf/{idPdf}/url", ct)).StatusCode);
            Assert.Equal(HttpStatusCode.Forbidden, (await cliente.GetAsync("/api/v1/catalogo", ct)).StatusCode);

            void CambiarIdentidad(string uid)
            {
                cliente.DefaultRequestHeaders.Remove("X-Identidad-Prueba");
                cliente.DefaultRequestHeaders.Add("X-Identidad-Prueba", uid);
            }

            async Task<JsonElement> Post<T>(string ruta, T cuerpo, HttpStatusCode codigo)
            {
                using var respuesta = await cliente.PostAsJsonAsync($"/api/v1/{ruta}", cuerpo, ct);
                var json = await respuesta.Content.ReadAsStringAsync(ct);
                Assert.True(codigo == respuesta.StatusCode, $"{ruta}: se esperaba {codigo}; llegó {respuesta.StatusCode}. {json}");
                return JsonSerializer.Deserialize<JsonElement>(json);
            }

            async Task Put<T>(string ruta, T cuerpo, HttpStatusCode codigo)
            {
                using var respuesta = await cliente.PutAsJsonAsync($"/api/v1/{ruta}", cuerpo, ct);
                Assert.True(codigo == respuesta.StatusCode,
                    $"{ruta}: se esperaba {codigo}; llegó {respuesta.StatusCode}. {await respuesta.Content.ReadAsStringAsync(ct)}");
            }

            async Task CargarFoto(Guid uuid, byte[] datosFoto, HttpStatusCode codigo)
            {
                using var formulario = new MultipartFormDataContent();
                formulario.Add(new StringContent(uuid.ToString()), "idCarga");
                formulario.Add(new ByteArrayContent(datosFoto), "archivo", "foto.png");
                using var respuesta = await cliente.PostAsync($"/api/v1/productos/{id}/imagenes", formulario, ct);
                Assert.True(codigo == respuesta.StatusCode, $"Carga: {respuesta.StatusCode}. {await respuesta.Content.ReadAsStringAsync(ct)}");
            }
        }
        finally
        {
            File.Delete(pfx);
            await context.Database.EnsureDeletedAsync(CancellationToken.None);
        }
    }

    private sealed class SunatPrueba : HttpMessageHandler
    {
        public int Envios { get; private set; }
        public int Consultas { get; private set; }
        public string? Xml { get; private set; }
        private string? archivo;

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            Assert.Equal("e-beta.sunat.gob.pe", request.RequestUri!.Host);
            var mensaje = XElement.Parse(await request.Content!.ReadAsStringAsync(ct));
            XNamespace soap = "http://schemas.xmlsoap.org/soap/envelope/";
            XNamespace sunat = "http://service.sunat.gob.pe";
            var operacion = mensaje.Element(soap + "Body")!.Elements().Single();
            if (operacion.Name == sunat + "sendBill")
            {
                Envios++;
                archivo = Path.GetFileNameWithoutExtension(operacion.Element("fileName")!.Value);
                using var zip = new ZipArchive(new MemoryStream(Convert.FromBase64String(operacion.Element("contentFile")!.Value)));
                using var lector = new StreamReader(zip.GetEntry(archivo + ".xml")!.Open());
                Xml = await lector.ReadToEndAsync(ct);
                throw new HttpRequestException("Respuesta de prueba perdida.");
            }
            Consultas++;
            Assert.Equal(sunat + "getStatusAR", operacion.Name);
            Assert.Equal("1", operacion.Element("numeroComprobante")!.Value);
            using var destino = new MemoryStream();
            using (var zip = new ZipArchive(destino, ZipArchiveMode.Create, true))
            {
                await using var escritor = new StreamWriter(zip.CreateEntry($"R-{archivo}.xml").Open());
                await escritor.WriteAsync("""
                    <ApplicationResponse xmlns="urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2"
                        xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
                        xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
                      <cac:DocumentResponse>
                        <cac:Response><cbc:ResponseCode>0</cbc:ResponseCode></cac:Response>
                        <cac:DocumentReference><cbc:ID>B001-1</cbc:ID></cac:DocumentReference>
                      </cac:DocumentResponse>
                    </ApplicationResponse>
                    """);
            }
            return new(HttpStatusCode.OK)
            {
                Content = new StringContent(new XElement(soap + "Envelope", new XElement(soap + "Body",
                    new XElement(sunat + "getStatusARResponse", new XElement("status",
                        new XElement("content", Convert.ToBase64String(destino.ToArray())))))).ToString())
            };
        }
    }

    private sealed class AlmacenPrueba : IImagenStorage
    {
        private static readonly HttpClient ClienteStorage = new() { BaseAddress = new("https://storage.example.test/storage/v1/") };
        private readonly SupabaseImagenStorage referencias = new(ClienteStorage, "test", "clave-ficticia");

        public string Bucket => "test";
        public string Referencia(string bucket, string ruta) => referencias.Referencia(bucket, ruta);
        public (string Bucket, string Ruta) Ubicacion(string referencia) => referencias.Ubicacion(referencia);
        public bool PerderRespuesta { get; set; }
        public bool FallarRetiro { get; set; }
        public ConcurrentDictionary<string, string> Objetos { get; } = new();
        public string? CabeceraPdf { get; private set; }

        public Task<bool> Subir(string bucket, string ruta, byte[] contenido, string tipo, CancellationToken ct)
        {
            bool nuevo = Objetos.TryAdd(ruta, Convert.ToHexString(SHA256.HashData(contenido)));
            if (nuevo) Contenidos.TryAdd(ruta, contenido.ToArray());
            if (tipo == "application/pdf") CabeceraPdf = System.Text.Encoding.ASCII.GetString(contenido.AsSpan(0, 5));
            if (PerderRespuesta)
            {
                PerderRespuesta = false;
                throw new HttpRequestException("Respuesta perdida.");
            }
            return Task.FromResult(nuevo);
        }

        public Task<string?> Huella(string bucket, string ruta, CancellationToken ct) =>
            Task.FromResult(Objetos.GetValueOrDefault(ruta));

        public Task<byte[]> Leer(string bucket, string ruta, CancellationToken ct) =>
            Task.FromResult(Contenidos[ruta]);

        public Task<Uri> Firmar(string bucket, string ruta, CancellationToken ct) =>
            Task.FromResult(new Uri($"https://storage.example.test/{ruta}"));

        public Task Borrar(string bucket, string ruta, CancellationToken ct)
        {
            if (FallarRetiro) throw new HttpRequestException("Almacenamiento temporalmente fuera de servicio.");
            Objetos.TryRemove(ruta, out _);
            Contenidos.TryRemove(ruta, out _);
            return Task.CompletedTask;
        }

        private ConcurrentDictionary<string, byte[]> Contenidos { get; } = new();
    }

    private sealed class IdentidadPrueba(IOptionsMonitor<AuthenticationSchemeOptions> options, ILoggerFactory logger, UrlEncoder encoder)
        : AuthenticationHandler<AuthenticationSchemeOptions>(options, logger, encoder)
    {
        protected override Task<AuthenticateResult> HandleAuthenticateAsync()
        {
            var uid = Request.Headers["X-Identidad-Prueba"].ToString();
            if (uid.Length == 0) return Task.FromResult(AuthenticateResult.NoResult());
            var claims = new[]
            {
                new Claim("sub", uid),
                new Claim("email", uid == "propietario" ? "owner@example.test" : "other@example.test"),
                new Claim("email_verified", uid == "sin-verificar" ? "false" : "true")
            };
            return Task.FromResult(AuthenticateResult.Success(new AuthenticationTicket(
                new ClaimsPrincipal(new ClaimsIdentity(claims, Scheme.Name)), Scheme.Name)));
        }
    }
}
