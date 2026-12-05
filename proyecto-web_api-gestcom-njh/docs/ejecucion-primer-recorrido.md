# Ejecutar el primer recorrido de NJH

## API y LocalDB

Desde `proyecto-web_api-gestcom-njh`, usa una base nueva si todavía no has comparado el esquema de una base existente con `Inventario.Infrastructure/Migrations`. El arranque de la API no crea ni migra bases automáticamente.

```powershell
dotnet build
dotnet test
dotnet tool restore

$env:ConnectionStrings__Inventario = 'Server=(localdb)\MSSQLLocalDB;Database=NJH_ValidacionLocal;Integrated Security=true'
dotnet ef database update --project Inventario.Infrastructure --startup-project api-gestion-comercial-njh
dotnet run --project api-gestion-comercial-njh --launch-profile http
```

`dotnet ef` usa la versión `10.0.15`. `dotnet test` ejecuta las pruebas de saldo y un recorrido HTTP con identidades de prueba. Esa suite crea su propia base LocalDB con nombre único, aplica la migración y elimina exclusivamente la base que creó.

El perfil `http` ejecuta la API y el almacenamiento en la PC y escucha en `127.0.0.1:5044`. El asistente conserva Firebase para crear la cuenta propietaria y verificar el correo. Configura `Firebase:ProjectId` en User Secrets del proyecto web. En una base nueva, la primera cuenta verificada y vinculada queda como propietaria.

Los trabajadores nuevos se registran desde la app y quedan pendientes hasta que una cuenta autorizada los apruebe. El propietario puede actualizar un rol existente en **Usuarios → Editar permisos de roles**.

En Debug, mantén presionada la zona transparente junto al control de tema para abrir **Reiniciar datos de prueba**. **Borrar datos del teléfono** solo afecta a ese dispositivo. **Reiniciar el negocio de prueba** requiere iniciar sesión como propietario y configurar `ReinicioPruebas:Base` con el nombre exacto de la LocalDB `NJH_Reinicio_*` autorizada. En modo local conserva la cuenta de Firebase y borra los registros y archivos locales del negocio.

La API guarda imágenes de productos y PDF en `%LOCALAPPDATA%\NJH\archivos` (o `ArchivosLocales:Directorio`) y entrega enlaces temporales. El imagotipo se guarda en el dispositivo. El mapa interactivo usa OpenFreeMap y requiere Internet. Después del asistente, **Configuración** también permite introducir coordenadas manualmente.

### Boletas de prueba

SUNAT BETA corresponde a la etapa en línea y queda desactivada por defecto. Para una prueba autorizada, usa una LocalDB aislada `NJH_Reinicio_*` con datos sintéticos. Configura `SunatBeta:BaseDePrueba` con el nombre exacto de esa base y `SunatBeta:RucEmisor` con un RUC autorizado para pruebas. Para enviar XML, configura `SunatBeta:CertificadoPfx` y, si el archivo lo requiere, `SunatBeta:ClavePfx` fuera del repositorio. La aplicación solo contacta [la dirección BETA publicada por SUNAT](https://orientacion.sunat.gob.pe/12-pautas-servicio-beta).

La reserva produce una boleta en la serie `B001` con PDF marcado **Sin validez tributaria**. El envío firma el XML y lo guarda antes de invocar SOAP. Un resultado desconocido queda en `CONFIRMACION_PENDIENTE`: el próximo intento consulta `getStatusAR` por el mismo RUC, serie y correlativo. El CDR se guarda en el bucket privado. El flujo cubre ventas gravadas al 18 %; los otros tratamientos de IGV y las bajas fiscales quedan fuera de esta prueba.

Para probar una boleta gravada contra el servicio oficial BETA sin inscribirte ni introducir datos personales, desde `proyecto-web_api-gestcom-njh` ejecuta:

```powershell
$env:NJH_SUNAT_BETA_EVIDENCIA = "$HOME\Downloads\NJH-Desarrollo\evidencia\sunat-beta"
try {
    dotnet test --no-restore --project pruebas/funcionales --filter-method '*BoletaDemoObtieneCdrDelServicioBeta*'
} finally {
    Remove-Item Env:NJH_SUNAT_BETA_EVIDENCIA
}
```

La prueba usa el RUC `20000000001` documentado por [Greenter](https://greenter.dev/starter#configuracion) para BETA. Genera un PFX autofirmado, crea una LocalDB exclusiva, envía una sola boleta y conserva el XML, el PDF, el CDR si se recibe y la respuesta de la API en el directorio indicado. Usa almacenamiento en memoria para la prueba y borra el PFX y la base al salir. La suite habitual omite el envío externo si la variable no está configurada.

El modelo de destino conserva como pendientes la gestión de clientes en Android, la jerarquía de categorías, el catálogo de tipos de atributo, las notificaciones persistentes y la ampliación de la auditoría técnica. Los flujos existentes siguen usando categorías planas, tipos de atributo validados en la API y alertas de stock calculadas en el panel.

## Android y recorrido integrado

Abre `proyecto-aplicacion_movil/gestion-comercial-njh` en Android Studio. Coloca `google-services.json` del proyecto Firebase autorizado en `app/` y habilita el proveedor **Correo electrónico/contraseña**.

Para las revisiones habituales, ejecuta `.\gradlew.bat :app:testDebugUnitTest` y usa Design/Split para revisar las interfaces. Estas comprobaciones no requieren empaquetar un APK.

Cuando esté listo el dispositivo del recorrido final, ejecuta:

```powershell
adb reverse tcp:5044 tcp:5044
.\gradlew.bat :app:connectedDebugAndroidTest
```

La tarea instrumentada genera e instala automáticamente los APK de depuración necesarios. No hace falta ejecutar `assembleDebug` ni `assembleDebugAndroidTest` por separado antes de esa prueba.

El APK `debug` usa HTTP a través de `adb reverse`. Una compilación fuera de depuración puede definir su URL HTTPS con la propiedad de Gradle `njhApiUrl`, terminada en `/`.

1. Conecta el teléfono por USB y conserva Internet para el asistente. Registra al propietario, verifica el correo y vuelve a NJH App. Agrega un rol, selecciona sus permisos e ingresa los datos del negocio. Usa el mapa para elegir su ubicación si corresponde.
2. En **Inventario → Categoría → + Categoría**, crea una categoría y luego un producto. Abre el producto, carga una imagen y registra una entrada inicial.
3. En **Ventas**, elige el producto, escribe la cantidad, agrégalo a la venta y selecciona el método de pago. Comprueba que la API confirma la venta y el stock.
4. Genera y abre un PDF en **Reportes**. Prueba también el acceso de un trabajador aprobado con el rol elegido.

Las vistas prioritarias están en `app/src/main/res/layout`: `screen_login.xml`, `screen_owner.xml`, `screen_setup.xml`, `screen_setup_complete.xml`, `drawer_header.xml`, `screen_catalog.xml`, `screen_product.xml`, `screen_movement.xml` y `screen_result.xml`. Abre cada archivo en **Design** o **Split**. Elige Claro y Oscuro con el selector de configuración del Layout Editor; los datos de ejemplo de `tools:` no requieren Firebase ni la API.

## Otros destinos del MVP

- **Inventario:** `screen_manage_catalog.xml`, `screen_create_product.xml` y `screen_images.xml` permiten gestionar categorías, atributos, productos e imágenes según permiso. Se pueden consultar las fotos desde la ficha y retirar una foto confirmada. Si falla la carga en línea, reintentar conserva el identificador mientras se mantiene la selección.
- **Dashboard, Reportes y Auditoría:** muestran los datos confirmados que autoriza la API. Reportes permite filtrar por producto y, para movimientos, por fecha de confirmación UTC, y generar PDF.
- **Configuración:** permite consultar y editar nombre, celular, dirección, imagotipo y ubicación del negocio según permisos. El mapa usa MapLibre; el selector permite ingresar coordenadas sin conexión.

## Objetivo: finalizar la modernización de interfaces

- En **Catálogo**, combina búsqueda, categoría y orden; comprueba que al volver del detalle puedas seguir navegando y que el stock y las miniaturas correspondan a cada producto.
- En **Kardex**, recorre ambas secciones con un solo desplazamiento, abre un intento local y un movimiento confirmado, y carga otra página. Comprueba que reconectar no duplica el movimiento ni cambia el saldo antes de la confirmación.
- En **Auditoría**, abre un evento y carga más resultados. En **Reportes**, prueba filtros válidos, un rango invertido, una búsqueda sin resultados y el estado sin conexión.
- En **Configuración**, modifica y elimina una ubicación, guarda los cambios y vuelve a abrir el perfil.
- Revisa los XML modificados en Claro y Oscuro y repite estas comprobaciones en un dispositivo con la API local por USB.
