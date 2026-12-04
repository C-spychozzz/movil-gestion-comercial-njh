-- Ejecutar en la base de la aplicación, como administrador local, con el UID
-- del trabajador previamente verificado en el proyecto Firebase de NJH.
-- Sustituir ambos parámetros antes de ejecutar.
DECLARE @uid nvarchar(128) = N'';
DECLARE @nombre nvarchar(150) = N'';

SET NOCOUNT ON;
SET XACT_ABORT ON;
IF LEN(TRIM(@uid)) = 0 OR LEN(TRIM(@nombre)) = 0
    THROW 51001, 'Se requiere el UID verificado y el nombre visible.', 1;

BEGIN TRANSACTION;
DECLARE @lock int;
EXEC @lock = sys.sp_getapplock @Resource=N'alta-trabajadores', @LockMode='Exclusive',
    @LockOwner='Transaction', @LockTimeout=10000;
IF @lock < 0
    THROW 51002, 'No se pudo bloquear el alta de trabajadores.', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.INICIALIZACION_NEGOCIO WHERE id_inicializacion=1 AND completada_en_utc IS NOT NULL)
    THROW 51003, 'La configuración inicial sigue pendiente.', 1;

IF NOT EXISTS (SELECT 1 FROM dbo.USUARIO WHERE uid_firebase=@uid)
BEGIN
    DECLARE @id int = (SELECT MAX(id_usuario) + 1 FROM dbo.USUARIO);
    INSERT dbo.USUARIO(id_usuario, uid_firebase, nombre_visible, id_estado_usuario)
        SELECT @id, @uid, TRIM(@nombre), id_estado_usuario FROM dbo.ESTADO_USUARIO WHERE codigo=N'PENDIENTE';
    INSERT dbo.AUDITORIA(id_usuario, accion, recurso, id_recurso, fecha_hora_utc)
        VALUES (1, N'VINCULAR_TRABAJADOR_LOCAL', N'USUARIO', CONVERT(nvarchar(150), @id), SYSUTCDATETIME());
END;
COMMIT TRANSACTION;
