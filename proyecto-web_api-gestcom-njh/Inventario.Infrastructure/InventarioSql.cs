using System.Data;
using Inventario.Application;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed partial class InventarioSql(InventarioDbContext db,
    IImagenStorage imagenStorage, OpcionesSunatBeta sunatBeta, SunatBetaCliente clienteSunat,
    string? uidPropietario = null) : IInventario, IImagenes
{
    private const short Activo = 2;
    private const string RolPropietario = "PROPIETARIO";

    private async Task<BloqueAcceso> LeerAcceso(string uid, CancellationToken ct)
    {
        var cuenta = await (from u in db.Set<Usuario>()
                            join e in db.Set<EstadoUsuario>() on u.IdEstadoUsuario equals e.IdEstadoUsuario
                            where u.UidFirebase == uid
                            select new { u.IdUsuario, e.Codigo }).SingleOrDefaultAsync(ct);
        var completa = await db.Set<InicializacionNegocio>().AnyAsync(x => x.CompletadaEnUtc != null, ct);
        if (cuenta is null) return new(0, "SIN_VINCULAR", null, [], completa);
        if (cuenta.Codigo != "ACTIVO") return new(cuenta.IdUsuario, cuenta.Codigo, null, [], completa);

        var rol = await (from ur in db.Set<UsuarioRol>()
                         join r in db.Set<Rol>() on ur.IdRol equals r.IdRol
                         where ur.IdUsuario == cuenta.IdUsuario && r.EstaActivo
                         select r).SingleOrDefaultAsync(ct);
        var permisos = rol is null ? [] : await (from rp in db.Set<RolPermiso>()
            join p in db.Set<Permiso>() on rp.IdPermiso equals p.IdPermiso
            where rp.IdRol == rol.IdRol && p.EstaActivo
            select p.Codigo).OrderBy(x => x).ToArrayAsync(ct);
        if (!completa)
            permisos = cuenta.IdUsuario == 1 && rol?.Codigo == RolPropietario && permisos.Contains(Permisos.Configurar)
                ? [Permisos.Configurar] : [];
        return new(cuenta.IdUsuario, cuenta.Codigo, rol?.Codigo, permisos, completa);
    }

    public async Task<Acceso> ConsultarAcceso(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        var habilitado = acceso.Estado == "ACTIVO" && acceso.Completa;
        Opcion[] menu = habilitado ? await (from o in db.Set<OpcionMenu>()
            where o.EstaActiva && (from op in db.Set<OpcionMenuPermiso>()
                join p in db.Set<Permiso>() on op.IdPermiso equals p.IdPermiso
                where op.IdOpcionMenu == o.IdOpcionMenu && acceso.Permisos.Contains(p.Codigo)
                select p).Any()
            orderby o.Orden
            select new Opcion(o.Codigo, o.Orden, o.RequiereConexion)).ToArrayAsync(ct) : [];
        var ahora = DateTime.UtcNow;
        return new(uid, acceso.Estado, acceso.Rol is null ? [] : [acceso.Rol], acceso.Permisos, menu,
            acceso.EsPropietario, acceso.Completa, habilitado ? ahora : null, habilitado ? ahora.AddHours(24) : null);
    }

    public async Task<string> EstadoInicial(CancellationToken ct)
    {
        if (await db.Set<InicializacionNegocio>().AnyAsync(x => x.CompletadaEnUtc != null, ct))
            return "PROPIETARIO_REGISTRADO";
        return await db.Set<Usuario>().AnyAsync(ct) ? "CONFIGURACION_PENDIENTE" : "REGISTRO_HABILITADO";
    }

    public Task<Respuesta> Vincular(Identidad identidad, Vinculo entrada, CancellationToken ct) =>
        Vincular(identidad, entrada, null, ct);

    private async Task<Respuesta> Vincular(Identidad identidad, Vinculo entrada, CredencialLocal? credencial, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(ct);
        await Bloquear("asistente", ct);
        var propietario = await db.Set<Usuario>().SingleOrDefaultAsync(x => x.IdUsuario == 1, ct);
        if (propietario is not null)
            return propietario.UidFirebase == identidad.Uid ? new(200, new { idUsuario = 1 }) :
                Respuesta.Error(403, "PROPIETARIO_YA_REGISTRADO");
        if (await db.Set<Usuario>().AnyAsync(ct))
            return Respuesta.Error(403, "REGISTRO_NO_HABILITADO");
        if (!identidad.CorreoVerificado || string.IsNullOrWhiteSpace(identidad.Correo) ||
            uidPropietario is not null && !string.Equals(uidPropietario, identidad.Uid, StringComparison.Ordinal))
            return Respuesta.Error(403, "CORREO_PROPIETARIO_NO_AUTORIZADO");
        if (entrada.Normalizar() is not { } nombre) return Invalido();

        db.Add(new Usuario(1, identidad.Uid, Activo, nombre.Nombres, nombre.Apellidos));
        if (credencial is not null) db.Add(credencial);
        db.Add(new UsuarioRol(1, 1));
        db.Add(new InicializacionNegocio(1, 1, null, null));
        Auditar(1, "VINCULAR_PROPIETARIO", "USUARIO", "1");
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(201, new { idUsuario = 1 });
    }

    public async Task<Respuesta> Configurar(string uid, Configuracion entrada, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(ct);
        await Bloquear("asistente", ct);
        var acceso = await LeerAcceso(uid, ct);
        if (!acceso.EsPropietario || !acceso.Permisos.Contains(Permisos.Configurar))
            return acceso.DenegacionNormal() ?? Respuesta.Error(403, "PERMISO_INSUFICIENTE");
        if (acceso.Completa) return Respuesta.Error(409, "CONFIGURACION_YA_COMPLETADA");
        if (entrada.NombreComercial?.Trim().Length is not (> 0 and <= 150) ||
            entrada.DireccionFisica?.Trim().Length is > 300 || !CoordenadasValidas(entrada.Latitud, entrada.Longitud) ||
            !CelularValido(entrada.Celular) || entrada.Roles is null || entrada.Roles.Length == 0 ||
            entrada.Roles.Any(r => r?.Codigo is null || r.Permisos is null))
            return Invalido();
        var roles = entrada.Roles.Select(r => r with { Codigo = r.Codigo.ToUpperInvariant() }).ToArray();
        if (roles.Any(r => !Permisos.SeleccionValida(r.Codigo, r.Permisos)) ||
            roles.Select(r => r.Codigo).Distinct().Count() != roles.Length)
            return Invalido();
        var registrados = await db.Set<Permiso>().Where(p => p.EstaActivo).ToDictionaryAsync(p => p.Codigo, p => p.IdPermiso, ct);
        if (entrada.Roles.SelectMany(r => r.Permisos).Any(p => !registrados.ContainsKey(p))) return Invalido();
        var inicio = await db.Set<InicializacionNegocio>().SingleAsync(ct);
        var nombrePropietario = await db.Set<Usuario>().Where(x => x.IdUsuario == acceso.IdUsuario)
            .Select(x => x.NombreParaMostrar).SingleAsync(ct);
        var negocio = new Negocio(1, entrada.NombreComercial.Trim(), string.IsNullOrWhiteSpace(entrada.DireccionFisica) ? null : entrada.DireccionFisica.Trim(),
            Punto(entrada.Latitud, entrada.Longitud), entrada.Celular!.Trim())
            { NombrePropietario = nombrePropietario };
        db.Add(negocio);
        foreach (var seleccion in roles)
        {
            var rol = new Rol(0, seleccion.Codigo, true);
            db.Add(rol);
            await db.SaveChangesAsync(ct);
            db.AddRange(seleccion.Permisos.Select(p => new RolPermiso(rol.IdRol, registrados[p])));
        }
        var ahora = DateTime.UtcNow;
        db.Entry(inicio).CurrentValues.SetValues(inicio with { IdNegocio = negocio.IdNegocio, CompletadaEnUtc = ahora });
        Auditar(1, "CONFIGURAR_NEGOCIO", "NEGOCIO", "1");
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(201, new { configuracionInicialCompleta = true });
    }

    public async Task<Respuesta> Negocio(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere(Permisos.Negocio) is { } error) return error;
        return new(200, (await db.Set<Negocio>().SingleAsync(ct)).ParaAndroid());
    }

    private async Task Bloquear(string recurso, CancellationToken ct)
    {
        await db.Database.ExecuteSqlInterpolatedAsync($"""
            DECLARE @resultado int;
            EXEC @resultado = sys.sp_getapplock @Resource={recurso}, @LockMode='Exclusive',
                @LockOwner='Transaction', @LockTimeout=10000;
            IF @resultado < 0 THROW 51000, 'No se pudo obtener el bloqueo de inventario.', 1;
            """, ct);
    }

    private void Auditar(int usuario, string accion, string recurso, string id)
        => db.Add(new Auditoria(usuario, accion, recurso, id, DateTime.UtcNow));

    private static bool TextoRequerido(string? texto, int limite) => ValidacionCampos.Texto(texto, limite);
    private static string? Normalizar(string? texto) => ValidacionCampos.Normalizar(texto);
    private static Respuesta Invalido() => Respuesta.Error(400, "DATOS_INVALIDOS");

    private sealed record BloqueAcceso(int IdUsuario, string Estado, string? Rol, string[] Permisos, bool Completa)
    {
        public bool EsPropietario => IdUsuario == 1 && Rol == RolPropietario;
        public Respuesta? DenegacionNormal() => Estado switch
        {
            "SIN_VINCULAR" => Respuesta.Error(403, "CUENTA_SIN_VINCULAR"),
            not "ACTIVO" => Respuesta.Error(403, "CUENTA_NO_ACTIVA"),
            _ when !Completa => Respuesta.Error(403, "CONFIGURACION_INICIAL_PENDIENTE"),
            _ => null
        };
        public Respuesta? Requiere(params string[] permisos) => DenegacionNormal() ??
            (permisos.All(Permisos.Contains) ? null : Respuesta.Error(403, "PERMISO_INSUFICIENTE"));
    }
}
