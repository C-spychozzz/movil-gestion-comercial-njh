using Inventario.Application;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed partial class InventarioSql
{
    public Task<Respuesta> RegistrarTrabajador(Identidad identidad, Vinculo entrada, CancellationToken ct) =>
        RegistrarTrabajador(identidad, entrada, null, ct);

    private async Task<Respuesta> RegistrarTrabajador(Identidad identidad, Vinculo entrada, CredencialLocal? credencial, CancellationToken ct)
    {
        if (!identidad.CorreoVerificado || string.IsNullOrWhiteSpace(identidad.Correo))
            return Respuesta.Error(403, "CORREO_NO_VERIFICADO");
        await using var transaccion = await db.Database.BeginTransactionAsync(ct);
        await Bloquear("alta-trabajadores", ct);
        if (!await db.Set<InicializacionNegocio>().AnyAsync(x => x.CompletadaEnUtc != null, ct))
            return Respuesta.Error(403, "REGISTRO_NO_HABILITADO");
        var existente = await db.Set<Usuario>().SingleOrDefaultAsync(x => x.UidFirebase == identidad.Uid, ct);
        if (existente is not null) return new(200, new { idUsuario = existente.IdUsuario });
        if (entrada.Normalizar() is not { } nombre) return Invalido();
        var id = await db.Set<Usuario>().MaxAsync(x => x.IdUsuario, ct) + 1;
        db.Add(new Usuario(id, identidad.Uid, 1, nombre.Nombres, nombre.Apellidos));
        if (credencial is not null) db.Add(credencial);
        Auditar(id, "REGISTRAR_TRABAJADOR", "USUARIO", id.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(201, new { idUsuario = id });
    }

    public async Task<Respuesta> RolesDisponibles(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("USUARIOS.ASIGNAR_ROL") is { } error) return error;
        var roles = await db.Set<Rol>().Where(r => r.EstaActivo && r.Codigo != "PROPIETARIO" &&
                (acceso.EsPropietario || !(from rp in db.Set<RolPermiso>()
                    join p in db.Set<Permiso>() on rp.IdPermiso equals p.IdPermiso
                    where rp.IdRol == r.IdRol && p.EstaActivo && !acceso.Permisos.Contains(p.Codigo)
                    select p).Any()))
            .OrderBy(r => r.Codigo).Select(r => r.Codigo).ToArrayAsync(ct);
        return new(200, roles.Select(r => new SeleccionRol(r, [])));
    }

    public async Task<Respuesta> RolesEditables(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (!acceso.EsPropietario || !acceso.Completa) return Respuesta.Error(403, "PERMISO_INSUFICIENTE");
        var roles = await db.Set<Rol>().Where(r => r.EstaActivo && r.Codigo != RolPropietario).OrderBy(r => r.Codigo)
            .Select(r => new SeleccionRol(r.Codigo, (from rp in db.Set<RolPermiso>()
                join p in db.Set<Permiso>() on rp.IdPermiso equals p.IdPermiso
                where rp.IdRol == r.IdRol && p.EstaActivo
                orderby p.Codigo
                select p.Codigo).ToArray())).ToArrayAsync(ct);
        return new(200, new { roles, permisos = Permisos.Delegables });
    }

    public async Task<Respuesta> EditarRol(string uid, string codigo, PermisosRol entrada, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(ct);
        var acceso = await LeerAcceso(uid, ct);
        if (!acceso.EsPropietario || !acceso.Completa) return Respuesta.Error(403, "PERMISO_INSUFICIENTE");
        if (entrada.Permisos is null || !Permisos.SeleccionValida(codigo, entrada.Permisos)) return Invalido();
        await Bloquear($"permisos-rol:{codigo}", ct);
        var rol = await db.Set<Rol>().SingleOrDefaultAsync(x => x.Codigo == codigo && x.EstaActivo, ct);
        if (rol is null) return Respuesta.Error(404, "ROL_NO_ENCONTRADO");
        var permisos = await db.Set<Permiso>().Where(x => x.EstaActivo && entrada.Permisos.Contains(x.Codigo))
            .Select(x => x.IdPermiso).ToArrayAsync(ct);
        if (permisos.Length != entrada.Permisos.Length) return Invalido();
        var previos = await db.Set<RolPermiso>().Where(x => x.IdRol == rol.IdRol).ToArrayAsync(ct);
        db.RemoveRange(previos.Where(x => !permisos.Contains(x.IdPermiso)));
        db.AddRange(permisos.Except(previos.Select(x => x.IdPermiso)).Select(x => new RolPermiso(rol.IdRol, x)));
        Auditar(acceso.IdUsuario, "EDITAR_PERMISOS", "ROL", rol.IdRol.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(200, new SeleccionRol(rol.Codigo, entrada.Permisos));
    }
    public async Task<Respuesta> Trabajadores(string uid, CancellationToken ct)
    {
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("USUARIOS.CONSULTAR") is { } error) return error;
        var trabajadores = await (from u in db.Set<Usuario>()
            join e in db.Set<EstadoUsuario>() on u.IdEstadoUsuario equals e.IdEstadoUsuario
            where u.IdUsuario != 1
            orderby u.NombreParaMostrar, u.IdUsuario
            select new
            {
                u.IdUsuario, nombreVisible = u.NombreParaMostrar, estado = e.Codigo,
                rol = (from ur in db.Set<UsuarioRol>()
                    join r in db.Set<Rol>() on ur.IdRol equals r.IdRol
                    where ur.IdUsuario == u.IdUsuario select r.Codigo).SingleOrDefault()
            }).ToListAsync(ct);
        return new(200, trabajadores);
    }

    public async Task<Respuesta> GestionarTrabajador(string uid, int trabajador, GestionTrabajador gestion, CancellationToken ct)
    {
        await using var transaccion = await db.Database.BeginTransactionAsync(ct);
        var acceso = await LeerAcceso(uid, ct);
        if (acceso.Requiere("USUARIOS.CONSULTAR") is { } error) return error;
        if (trabajador == 1 || trabajador == acceso.IdUsuario) return Respuesta.Error(403, "PERMISO_INSUFICIENTE");
        if (trabajador <= 0 || gestion.Accion is not ("APROBAR" or "RECHAZAR" or "ASIGNAR_ROL" or "SUSPENDER" or "REACTIVAR"))
            return Invalido();
        bool asignaRol = gestion.Accion is "APROBAR" or "ASIGNAR_ROL" or "REACTIVAR";
        if (acceso.Requiere($"USUARIOS.{gestion.Accion}") is { } denegado) return denegado;
        if (asignaRol && acceso.Requiere("USUARIOS.ASIGNAR_ROL") is { } denegadoRol) return denegadoRol;
        await Bloquear($"usuario:{trabajador}", ct);
        var cuenta = await db.Set<Usuario>().SingleOrDefaultAsync(u => u.IdUsuario == trabajador, ct);
        if (cuenta is null) return Respuesta.Error(404, "USUARIO_NO_ENCONTRADO");
        var rolActual = await db.Set<UsuarioRol>().Where(x => x.IdUsuario == trabajador)
            .Select(x => (short?)x.IdRol).SingleOrDefaultAsync(ct);
        if (rolActual is { } actual && !await PuedeAdministrarRol(acceso, actual, ct))
            return Respuesta.Error(403, "PERMISO_INSUFICIENTE");
        short estado = cuenta.IdEstadoUsuario;
        short siguiente = (gestion.Accion, estado) switch
        {
            ("APROBAR", 1) or ("REACTIVAR", 4) or ("ASIGNAR_ROL", 2) => Activo,
            ("RECHAZAR", 1) => 3,
            ("SUSPENDER", 2) => 4,
            _ => 0
        };
        if (siguiente == 0) return Respuesta.Error(409, "ESTADO_TRABAJADOR_NO_VALIDO");
        if (asignaRol)
        {
            if (gestion.Rol is null || gestion.Rol == "PROPIETARIO") return Invalido();
            var rol = await db.Set<Rol>().SingleOrDefaultAsync(r => r.Codigo == gestion.Rol && r.EstaActivo, ct);
            if (rol is not null && !await PuedeAdministrarRol(acceso, rol.IdRol, ct))
                return Respuesta.Error(403, "PERMISO_INSUFICIENTE");
            if (rol is null) return Invalido();
            var asignacion = await db.Set<UsuarioRol>().FindAsync([trabajador], ct);
            if (asignacion is null) db.Add(new UsuarioRol(trabajador, rol.IdRol));
            else db.Entry(asignacion).CurrentValues.SetValues(asignacion with { IdRol = rol.IdRol });
        }
        db.Entry(cuenta).CurrentValues.SetValues(cuenta with { IdEstadoUsuario = siguiente });
        Auditar(acceso.IdUsuario, gestion.Accion, "USUARIO", trabajador.ToString());
        await db.SaveChangesAsync(ct);
        await transaccion.CommitAsync(ct);
        return new(200, new { idUsuario = trabajador, estado = siguiente == Activo ? "ACTIVO" : siguiente == 3 ? "RECHAZADO" : "SUSPENDIDO" });
    }

    private async Task<bool> PuedeAdministrarRol(BloqueAcceso acceso, short rol, CancellationToken ct) =>
        acceso.EsPropietario || !await (from rp in db.Set<RolPermiso>()
            join p in db.Set<Permiso>() on rp.IdPermiso equals p.IdPermiso
            where rp.IdRol == rol && p.EstaActivo && !acceso.Permisos.Contains(p.Codigo)
            select p).AnyAsync(ct);
}
