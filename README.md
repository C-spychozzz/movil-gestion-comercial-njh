# Guía para ejecutar NJH App

NJH App gestiona el catálogo, las existencias, las ventas y el kardex de Novedades Jhoel y Henrry. Incluye una aplicación Android nativa y una API REST.

## Probar la aplicación desde cualquier red

La variante `releasePruebas` usa por defecto `https://njh-staging.runasp.net/`. El mismo APK se instala en teléfonos y dispositivos virtuales con Android 9 (API 28) o posterior. Para el primer acceso se requiere Internet. No se necesita una API local, `adb reverse`, un certificado de laboratorio ni las credenciales de SQL Server o Supabase.

- **Con el APK:** instala el APK de staging que comparte el equipo. Para emularlo, crea un dispositivo en **Device Manager** con una imagen **Google APIs** de API 28 o posterior, arráncalo y arrastra el APK a su ventana. También puedes instalarlo con `adb -s <dispositivo> install -r <ruta-del-apk>`. El APK ya incluye la configuración cliente de Firebase.
- **Desde el código:** abre `proyecto-aplicacion_movil/gestion-comercial-njh` en Android Studio con el SDK de compilación API 37 instalado. Coloca el `google-services.json` de la aplicación `com.example.gestion_comercial_njh.releasepruebas` del proyecto Firebase `njh-staging` en `app/src/releasePruebas/`. Solicita ese archivo al equipo; Git lo excluye. Sincroniza Gradle, selecciona `releasePruebas` en **Build Variants** y pulsa **Run**. Para generar el APK desde la raíz del proyecto Android, ejecuta `.\gradlew.bat :app:assembleReleasePruebas` en Windows o `sh ./gradlew :app:assembleReleasePruebas` en macOS o Linux. El APK queda en `app/build/outputs/apk/releasePruebas/`.
- **Primer inicio:** si la base de la API no tiene usuarios, la app muestra el asistente de configuración. En staging, el primer registro exige correo verificado y el UID de Firebase autorizado en el servidor; la API le asigna el rol `PROPIETARIO`. Mientras el asistente esté incompleto, no se admiten altas de trabajadores.
- **Después de configurar el negocio:** cada trabajador se registra con su propio correo, lo verifica y espera a que el propietario apruebe su perfil y le asigne permisos. Las cuentas aprobadas comparten los datos de staging; usa datos de prueba.

Si una actualización firmada en otra computadora no se puede instalar encima, usa el APK firmado que comparte el equipo. Una firma local de depuración se genera por máquina.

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
    └── api-gestion-comercial-njh\
```

## Componentes y estado actual

| Componente | Implementación |
| --- | --- |
| Android | Java, vistas XML y MVVM. SQLite conserva el catálogo y los movimientos pendientes; WorkManager programa su envío. |
| API REST | ASP.NET Core en .NET 10. `Inventario.Application` define los casos de uso y contratos, `Inventario.Domain` conserva las reglas e `Inventario.Infrastructure` conecta con SQL Server y Supabase Storage. |

Firebase Authentication identifica a los usuarios. La API aplica los permisos y obtiene enlaces temporales a los archivos del bucket privado de Supabase.

## Ejecutar el entorno local (`debug`)

### 1. Inicia la API local

1. Abre `proyecto-web_api-gestcom-njh/proyecto-web_api-gestcom-njh.slnx` en Visual Studio Community.
2. Selecciona `api-gestion-comercial-njh` como proyecto de inicio y el perfil `http`. Inicia con **Ctrl + F5**.
3. Comprueba que la consola muestre `http://localhost:5044`. Abre [`/WeatherForecast`](http://localhost:5044/WeatherForecast) para probar el endpoint de muestra o [`/openapi/v1.json`](http://localhost:5044/openapi/v1.json) para consultar el contrato OpenAPI en desarrollo.

Como alternativa, usa PowerShell con el SDK de .NET 10:

```powershell
Set-Location -LiteralPath '.\proyecto-web_api-gestcom-njh'
dotnet --version
dotnet run --project '.\api-gestion-comercial-njh\api-gestion-comercial-njh.csproj' --launch-profile http
```

Mantén la API abierta mientras haces pruebas. Para detenerla desde PowerShell, presiona **Ctrl + C**.

### 2. Ejecuta Android en el teléfono físico

1. En Android Studio, abre `proyecto-aplicacion_movil/gestion-comercial-njh`, la carpeta que contiene `settings.gradle.kts`.
2. Sincroniza Gradle. El proyecto declara `compileSdk` 37 y `minSdk` 28: el IDE necesita el SDK de compilación y el dispositivo debe tener API 28 o superior.
3. Conecta el teléfono por USB, habilita la depuración USB y autoriza el equipo. Confirma que `adb devices` lo muestre como `device`. Selecciónalo junto con el módulo `app` y presiona **Run**.

### 3. Conecta Android a la API local

- Ejecuta `adb reverse tcp:5044 tcp:5044` desde **Platform-Tools**. La URL base de depuración en el teléfono es `http://127.0.0.1:5044/`.
- El perfil de depuración USB de la API escucha en loopback. Android permite HTTP a loopback solo en `debug`.

## Problemas frecuentes

| Síntoma | Qué comprobar |
| --- | --- |
| Visual Studio no abre la solución o Android Studio no reconoce Gradle. | Vuelve a abrir el `.slnx` o la carpeta Android desde `D:\proyecto-final`. En Android, verifica que `local.properties` apunte a un SDK instalado en este equipo. |
| No responde la API de muestra. | Revisa si sigue ejecutándose y si el puerto en la consola coincide con el de la URL. Para el perfil HTTPS, usa la URL HTTPS indicada en la consola y comprueba el certificado de desarrollo. |
| Android no llega a la API. | Comprueba `/WeatherForecast` en el equipo, el estado `device` en `adb devices` y el túnel en `adb reverse --list`. Si el teléfono se desconectó, vuelve a ejecutar `adb reverse tcp:5044 tcp:5044`. |

## Comprobaciones opcionales

Desde la raíz Android, ejecuta `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest` para compilar y ejecutar las pruebas JVM. Desde la raíz de la API, ejecuta `dotnet build .\proyecto-web_api-gestcom-njh.slnx` para comprobar la compilación de la solución.

Consulta el [contrato del primer recorrido](docs/contrato-primer-recorrido.md) para implementar y verificar el acceso, catálogo y kardex. La especificación completa se mantiene en las notas del proyecto.
