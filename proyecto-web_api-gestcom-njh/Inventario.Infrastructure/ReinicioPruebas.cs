#if DEBUG
using Inventario.Application;
using Microsoft.Data.SqlClient;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public enum EstadoReinicioFirebase { Vacio, OtrasCuentas, SinConfirmar, DatosProtegidos }

public sealed partial class InventarioSql
{
    public async Task<Respuesta> ReiniciarPruebas(string uid, string baseAutorizada,
        Func<bool, CancellationToken, Task<EstadoReinicioFirebase>> borrarCuenta, CancellationToken ct,
        bool soloLocal = false)
    {
        var conexion = new SqlConnectionStringBuilder(db.Database.GetDbConnection().ConnectionString);
        if (!conexion.DataSource.Equals(@"(localdb)\MSSQLLocalDB", StringComparison.OrdinalIgnoreCase) ||
            !baseAutorizada.StartsWith("NJH_Reinicio_", StringComparison.Ordinal) ||
            !conexion.InitialCatalog.Equals(baseAutorizada, StringComparison.Ordinal))
            return Respuesta.Error(403, "REINICIO_NO_DISPONIBLE");

        await using var transaccion = await db.Database.BeginTransactionAsync(System.Data.IsolationLevel.Serializable, ct);
        await Bloquear("asistente", ct);
        await Bloquear("alta-trabajadores", ct);
        var cuenta = await db.Set<Usuario>().SingleOrDefaultAsync(x => x.IdUsuario == 1, ct);
        if (cuenta is null || cuenta.UidFirebase != uid)
            return Respuesta.Error(403, "REINICIO_NO_DISPONIBLE");
        if (soloLocal && (imagenStorage.Bucket != "njh-local" ||
             await db.Set<ProductoImagen>().AnyAsync(x => !x.ReferenciaStorage.StartsWith("njh-local/"), ct) ||
             await db.Set<ReportePdf>().AnyAsync(x => !x.ReferenciaStorage.StartsWith("njh-local/"), ct) ||
            await db.Set<BoletaVenta>().AnyAsync(ct)))
            return Respuesta.Error(409, "REINICIO_DATOS_PROTEGIDOS");
        var objetos = soloLocal
            ? await db.Set<ProductoImagen>().Select(x => x.ReferenciaStorage)
                .Union(db.Set<ReportePdf>().Select(x => x.ReferenciaStorage)).ToArrayAsync(ct)
            : [];
        bool datosProtegidos = !soloLocal && (await db.Set<Usuario>().AnyAsync(x => x.IdUsuario != 1, ct) ||
            await db.Set<ProductoImagen>().AnyAsync(ct) || await db.Set<ReportePdf>().AnyAsync(ct) ||
            await db.Set<BoletaVenta>().AnyAsync(ct));
        var firebase = soloLocal ? EstadoReinicioFirebase.Vacio : await borrarCuenta(datosProtegidos, ct);
        if (firebase == EstadoReinicioFirebase.OtrasCuentas)
        {
            // Retain the owner row for references, but reject tokens issued before deletion.
            await db.Set<Usuario>().Where(u => u.IdUsuario == cuenta.IdUsuario)
                .ExecuteUpdateAsync(u => u.SetProperty(x => x.IdEstadoUsuario, (short)4), CancellationToken.None);
            var estado = await EstadoInicial(CancellationToken.None);
            await transaccion.CommitAsync(CancellationToken.None);
            return new(200, new { reiniciado = false,
                estado = estado == "PROPIETARIO_REGISTRADO" ? estado : "ACCESO_TRABAJADOR" });
        }
        if (firebase == EstadoReinicioFirebase.DatosProtegidos || datosProtegidos && firebase == EstadoReinicioFirebase.Vacio)
            return Respuesta.Error(409, "REINICIO_DATOS_PROTEGIDOS");
        if (firebase != EstadoReinicioFirebase.Vacio)
            return Respuesta.Error(409, "REINICIO_FIREBASE_REINTENTAR");

        if (soloLocal)
        {
            foreach (var objeto in objetos)
            {
                var (bucket, ruta) = imagenStorage.Ubicacion(objeto);
                await imagenStorage.Borrar(bucket, ruta, ct);
            }
        }
        await db.Database.ExecuteSqlRawAsync("""
            DELETE FROM dbo.DETALLE_BOLETA_VENTA;
            DELETE FROM dbo.BOLETA_VENTA;
            DELETE FROM dbo.REPORTE_PDF;
            DELETE FROM dbo.PRODUCTO_IMAGEN;
            DELETE FROM dbo.CREDENCIAL_LOCAL;
            DELETE FROM dbo.AUDITORIA;
            DELETE FROM dbo.KARDEX;
            DELETE FROM dbo.DETALLE_VENTA;
            DELETE FROM dbo.VENTA;
            DELETE FROM dbo.CLIENTE_DOCUMENTO;
            DELETE FROM dbo.CLIENTE;
            DELETE FROM dbo.OPERACION_MOVIL;
            DELETE FROM dbo.PRODUCTO_ATRIBUTO;
            DELETE FROM dbo.PRODUCTO;
            DELETE FROM dbo.CATEGORIA_ATRIBUTO;
            DELETE FROM dbo.CATEGORIA;
            DELETE FROM dbo.ATRIBUTO;
            DELETE FROM dbo.INICIALIZACION_NEGOCIO;
            DELETE FROM dbo.SERIE_COMPROBANTE;
            DELETE FROM dbo.NEGOCIO;
            DELETE FROM dbo.USUARIO_ROL;
            DELETE FROM dbo.USUARIO;
            DELETE FROM dbo.ROL_PERMISO WHERE id_rol <> 1;
            DELETE FROM dbo.ROL WHERE id_rol <> 1;
            """, CancellationToken.None);
        await transaccion.CommitAsync(CancellationToken.None);
        return new(200, new { reiniciado = true, estado = "REGISTRO_HABILITADO" });
    }
}
#endif
