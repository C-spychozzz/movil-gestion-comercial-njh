using Inventario.Application;
using Microsoft.Data.SqlClient;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

internal sealed record CredencialLocal(string Uid, string Correo, string Hash);

public sealed partial class InventarioSql
{
    public async Task<Respuesta> RegistrarCuentaLocal(string uid, string correo, string hash, Vinculo nombre,
        bool trabajador, CancellationToken ct)
    {
        var credencial = new CredencialLocal(uid, correo, hash);
        var identidad = new Identidad(uid, correo, true);
        try
        {
            return trabajador
                ? await RegistrarTrabajador(identidad, nombre, credencial, ct)
                : await Vincular(identidad, nombre, credencial, ct);
        }
        catch (DbUpdateException e) when (e.InnerException is SqlException { Number: 2601 or 2627 })
        {
            return Respuesta.Error(409, "ERROR_EMAIL_ALREADY_IN_USE");
        }
    }

    public async Task<(string Uid, string Hash)?> BuscarCuentaLocal(string correo, CancellationToken ct)
    {
        var cuenta = await db.Set<CredencialLocal>().SingleOrDefaultAsync(x => x.Correo == correo, ct);
        return cuenta is null ? null : (cuenta.Uid, cuenta.Hash);
    }

    public async Task<bool> VincularCredencialExistente(int id, string correo, string hash, CancellationToken ct)
    {
        var cuenta = await db.Set<Usuario>().SingleOrDefaultAsync(x => x.IdUsuario == id, ct);
        if (cuenta is null || await db.Set<CredencialLocal>().AnyAsync(x => x.Uid == cuenta.UidFirebase || x.Correo == correo, ct))
            return false;
        db.Add(new CredencialLocal(cuenta.UidFirebase, correo, hash));
        await db.SaveChangesAsync(ct);
        return true;
    }
}
