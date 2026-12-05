using Inventario.Application;
using Inventario.Infrastructure;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.AspNetCore.Authentication.BearerToken;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using Scalar.AspNetCore;
using api_gestion_comercial_njh;

var builder = WebApplication.CreateBuilder(args);
var local = builder.Environment.IsDevelopment() && builder.Configuration.GetValue<bool>("ModoLocal");
var autenticacionLocal = local && builder.Configuration.GetValue<bool>("AutenticacionLocal");
builder.Services.AddControllers().ConfigureApiBehaviorOptions(options =>
{
    options.InvalidModelStateResponseFactory = _ => new BadRequestObjectResult(
        new ProblemDetails { Status = 400, Title = "Solicitud inválida", Extensions = { ["codigo"] = "DATOS_INVALIDOS" } })
        { ContentTypes = { "application/problem+json" } };
});
builder.Services.AddProblemDetails();
#if DEBUG
builder.Services.AddHttpClient("ReinicioPruebas")
    .RemoveAllLoggers()
    .ConfigurePrimaryHttpMessageHandler(() => new HttpClientHandler { AllowAutoRedirect = false });
#endif
builder.Services.AddOpenApi();
var proyecto = builder.Configuration["Firebase:ProjectId"];
if (autenticacionLocal)
{
    builder.Services.AddAuthentication(BearerTokenDefaults.AuthenticationScheme)
        .AddBearerToken(options => options.BearerTokenExpiration = TimeSpan.FromHours(12));
    builder.Services.AddRateLimiter(options =>
    {
        options.RejectionStatusCode = 429;
        options.AddFixedWindowLimiter("cuentas-locales", limite =>
        {
            limite.PermitLimit = 12;
            limite.Window = TimeSpan.FromMinutes(1);
        });
    });
}
else builder.Services.AddAuthentication(JwtBearerDefaults.AuthenticationScheme).AddJwtBearer(options =>
{
    options.MapInboundClaims = false;
    options.IncludeErrorDetails = false;
    options.Audience = proyecto;
    options.Authority = string.IsNullOrWhiteSpace(proyecto) ? null : $"https://securetoken.google.com/{proyecto}";
    options.TokenValidationParameters.ClockSkew = TimeSpan.Zero;
    options.Events = new JwtBearerEvents
    {
        OnTokenValidated = context =>
        {
            if (string.IsNullOrWhiteSpace(proyecto) || context.Principal?.FindFirst("sub")?.Value is not { Length: > 0 and <= 128 } uid ||
                uid.Trim() != uid)
                context.Fail("Identidad inválida.");
            return Task.CompletedTask;
        }
    };
});
builder.Services.AddAuthorization();
builder.Services.AddDbContext<InventarioDbContext>(options => options.UseSqlServer(
    builder.Configuration.GetConnectionString("Inventario") ??
    @"Server=(localdb)\MSSQLLocalDB;Database=InventarioDb;Integrated Security=true",
    sql => sql.UseNetTopologySuite()));
var supabase = Uri.TryCreate(builder.Configuration["Supabase:Url"], UriKind.Absolute, out var storageUrl) &&
    storageUrl.Scheme == Uri.UriSchemeHttps && storageUrl.UserInfo.Length == 0 ? storageUrl : null;
builder.Services.AddHttpClient("Supabase", client =>
{
    if (supabase is not null) client.BaseAddress = new Uri(supabase, "/storage/v1/");
    client.Timeout = TimeSpan.FromSeconds(12);
    client.MaxResponseContentBufferSize = InventarioSql.MaximoImagen + 65_536;
}).ConfigurePrimaryHttpMessageHandler(() => new HttpClientHandler { AllowAutoRedirect = false });
if (local)
{
    builder.Services.AddSingleton<ArchivosLocales>();
    builder.Services.AddSingleton<IImagenStorage>(sp => sp.GetRequiredService<ArchivosLocales>());
}
else builder.Services.AddScoped<IImagenStorage>(sp => new SupabaseImagenStorage(
    sp.GetRequiredService<IHttpClientFactory>().CreateClient("Supabase"),
    builder.Configuration["Supabase:Bucket"], builder.Configuration["Supabase:ServiceKey"]));
builder.Services.AddHttpClient<SunatBetaCliente>(client =>
{
    client.Timeout = TimeSpan.FromSeconds(12);
    client.MaxResponseContentBufferSize = 8 * 1024 * 1024;
}).ConfigurePrimaryHttpMessageHandler(() => new HttpClientHandler { AllowAutoRedirect = false });
builder.Services.AddScoped(sp => new InventarioSql(
    sp.GetRequiredService<InventarioDbContext>(),
    sp.GetRequiredService<IImagenStorage>(),
    new OpcionesSunatBeta(local ? null : builder.Configuration["SunatBeta:BaseDePrueba"], builder.Configuration["SunatBeta:RucEmisor"],
        builder.Configuration["SunatBeta:CertificadoPfx"], builder.Configuration["SunatBeta:ClavePfx"]),
    sp.GetRequiredService<SunatBetaCliente>(),
    builder.Configuration["ConfiguracionInicial:UidPropietario"] ??
        (builder.Environment.IsStaging() ? "" : null)));
builder.Services.AddScoped<IInventario>(sp => sp.GetRequiredService<InventarioSql>());
builder.Services.AddScoped<IImagenes>(sp => sp.GetRequiredService<InventarioSql>());
if (local || supabase is not null && !string.IsNullOrWhiteSpace(builder.Configuration["Supabase:Bucket"]) &&
    !string.IsNullOrWhiteSpace(builder.Configuration["Supabase:ServiceKey"]))
    builder.Services.AddHostedService<ConciliarImagenes>();

var app = builder.Build();
if (autenticacionLocal && builder.Configuration["VincularUsuarioLocal"] is { } idLocal)
{
    if (!int.TryParse(idLocal, out var id) || id <= 0) throw new InvalidOperationException("ID de usuario inválido.");
    await CuentasLocales.ConfigurarExistente(app, id);
    return;
}
if (local)
{
    app.Use(async (context, siguiente) =>
    {
        if (context.Connection.RemoteIpAddress is { } ip && System.Net.IPAddress.IsLoopback(ip))
            await siguiente(context);
        else context.Response.StatusCode = 403;
    });
    if (autenticacionLocal)
    {
        app.UseRateLimiter();
        CuentasLocales.Mapear(app);
    }
    app.MapGet("/api/v1/local/archivo", (string? firma, HttpResponse respuesta, ArchivosLocales archivos) =>
        archivos.Abrir(firma, respuesta));
}
app.UseExceptionHandler();
app.UseStatusCodePages(async context =>
{
    var http = context.HttpContext;
    var status = http.Response.StatusCode;
    await http.RequestServices.GetRequiredService<IProblemDetailsService>().TryWriteAsync(new()
    {
        HttpContext = http,
        ProblemDetails = new ProblemDetails
        {
            Status = status,
            Extensions = { ["codigo"] = status == 401 ? "SESION_NO_VALIDA" : "ERROR_HTTP" }
        }
    });
});
if (app.Environment.IsDevelopment())
{
    app.MapOpenApi();
    app.MapScalarApiReference();
}
if (!local && (!app.Environment.IsDevelopment() || !builder.Configuration.GetValue<bool>("DepuracionUsb")))
    app.UseHttpsRedirection();
app.UseAuthentication();
app.UseAuthorization();
app.MapControllers();
app.Run();

public partial class Program;
