# Guía para ejecutar NJH App

NJH App gestiona el catálogo, las existencias, las ventas y el kardex de Novedades Jhoel y Henrry. Incluye una aplicación Android nativa y una API REST.

Para probar NJH App, inicia primero la API y SQL Server LocalDB en tu PC Windows. Luego ejecuta la variante `debug` en un emulador de esa PC o en un teléfono conectado por USB. Cada PC tiene su propia base de negocio.

Si ya instalaste el APK de staging, abre la instalación de `debug` desde **Run** en Android Studio para conectarte a la API local.

## Ubicación de los proyectos

```text
proyecto-final\
├── README.md
├── proyecto-aplicacion_movil\
│   └── gestion-comercial-njh\             # Abrir en Android Studio
│       ├── settings.gradle.kts
│       └── app\
└── proyecto-web_api-gestcom-njh\
    ├── proyecto-web_api-gestcom-njh.slnx  # Abrir en Visual Studio Community 2026
    ├── iniciar-local.ps1
    ├── docs\
    └── api-gestion-comercial-njh\
```

## Componentes y estado actual

| Componente | Implementación |
| --- | --- |
| Android | Java, vistas XML y MVVM. SQLite conserva el catálogo y los movimientos pendientes; WorkManager programa su envío. |
| API REST | ASP.NET Core en .NET 10. `Inventario.Application` define los casos de uso y contratos, `Inventario.Domain` conserva las reglas e `Inventario.Infrastructure` conecta con SQL Server LocalDB. |

Firebase Authentication registra y verifica las cuentas. La API local aplica los permisos, guarda los datos del negocio en LocalDB y almacena las fotos y los PDF en el disco de la PC.

## Ejecutar el entorno local (`debug`)

En cada PC Windows necesitas el SDK de .NET 10, SQL Server Express LocalDB, Android Studio con el SDK de compilación API 37 y un dispositivo Android 9 (API 28) o posterior. Se requiere Internet para descargar dependencias y para verificar el correo con Firebase.

1. Abre `proyecto-aplicacion_movil/gestion-comercial-njh` en Android Studio. Solicita al equipo el `google-services.json` de la aplicación `com.example.gestion_comercial_njh` y colócalo en `app/google-services.json`. Git excluye ese archivo.
2. Sincroniza Gradle, selecciona `debug` en **Build Variants** e inicia un emulador existente en **Device Manager**. Todavía no pulses **Run** en la app.
3. En PowerShell, desde la raíz del repositorio, ejecuta:

   ```powershell
   .\proyecto-web_api-gestcom-njh\iniciar-local.ps1
   ```

   El script toma el proyecto Firebase del archivo Android, aplica las migraciones a la LocalDB `NJH_ValidacionLocal`, configura `adb reverse` e inicia la API en `http://127.0.0.1:5044`. Si hay varios dispositivos, añade `-Dispositivo <id>` al comando. Consulta los ID con `adb devices`.
4. Cuando la consola indique que la API está escuchando, déjala abierta y pulsa **Run** en Android Studio. La [consulta de estado](http://127.0.0.1:5044/api/v1/configuracion/inicial/estado) debe devolver `REGISTRO_HABILITADO` en una base nueva. La primera cuenta con correo verificado que complete el alta recibe `PROPIETARIO` sin configurar un UID. Si el correo ya está registrado en ese mismo proyecto Firebase, usa **Retomar registro**.

Para iniciar solo la API, añade `-SoloApi` al comando. Si reinicias el emulador mientras la API sigue abierta, puedes restablecer el túnel con `adb -s <id-del-dispositivo> reverse tcp:5044 tcp:5044`.

## Problemas frecuentes

| Síntoma | Qué comprobar |
| --- | --- |
| Visual Studio no abre la solución o Android Studio no reconoce Gradle. | Vuelve a abrir el `.slnx` o la carpeta Android desde `D:\proyecto-final`. En Android, verifica que `local.properties` apunte a un SDK instalado en este equipo. |
| El endpoint de estado falla en la PC. | Comprueba que la API use el perfil `http` y que las migraciones se hayan aplicado a la base configurada. |
| Android muestra «Volver a consultar». | Comprueba el endpoint de estado en la PC y verifica el túnel con `adb -s <id-del-dispositivo> reverse --list`. |

## Comprobaciones opcionales

Desde la raíz Android, ejecuta `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest` para compilar y ejecutar las pruebas JVM. Desde la raíz de la API, ejecuta `dotnet build .\proyecto-web_api-gestcom-njh.slnx` para comprobar la compilación de la solución.

Consulta la [guía del primer recorrido](proyecto-web_api-gestcom-njh/docs/ejecucion-primer-recorrido.md) y el [contrato de la API](proyecto-web_api-gestcom-njh/docs/contrato-primer-recorrido.md) para verificar el acceso, el catálogo y el kardex. La especificación completa se mantiene en las notas del proyecto.
