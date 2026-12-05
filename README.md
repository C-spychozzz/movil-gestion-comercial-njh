# Guía para ejecutar Gestión Comercial NJH

El proyecto gestiona el catálogo y los movimientos de inventario de Novedades Jhoel y Henrry. Consta de una aplicación Android nativa y una API REST. La app se ejecuta desde Android Studio para pruebas locales; este proyecto no publica ni distribuye APK o AAB.

## Ubicación de los proyectos

```text
D:\proyecto-final\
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

| Componente | Estructura actual | Arquitectura prevista |
| --- | --- | --- |
| Android nativo | Módulo `app`, `MainActivity.java` y `activity_main.xml`. | Java y XML con MVVM: `views`, `viewmodels`, `models`, `services`, `utils`, `repositories` y `sync`. SQLite conservará el inventario local y WorkManager sincronizará las operaciones pendientes. |
| API REST | Proyecto ASP.NET Core `net10.0` con `Program.cs`, el controlador de muestra `WeatherForecast` y OpenAPI en desarrollo. | Clean Architecture: el proyecto web expone HTTP; `Inventario.Application` contiene casos de uso y contratos; `Inventario.Domain` conserva las reglas; `Inventario.Infrastructure` implementa el acceso a SQL Server LocalDB mediante EF Core y a Supabase Storage. |

Firebase Authentication identificará al usuario. La API verificará los permisos y gestionará el acceso a las fotos del bucket privado de Supabase. MapLibre Native mostrará la ubicación de la tienda con teselas basadas en OpenStreetMap. Estas integraciones y el flujo de inventario son parte del plan; las comprobaciones de abajo corresponden a los proyectos actuales.

## Iniciar los proyectos

### 1. Inicia la API local

1. Abre `D:\proyecto-final\proyecto-web_api-gestcom-njh\proyecto-web_api-gestcom-njh.slnx` en Visual Studio Community.
2. Selecciona `api-gestion-comercial-njh` como proyecto de inicio y el perfil `http`. Inicia con **Ctrl + F5**.
3. Comprueba que la consola muestre `http://localhost:5044`. Abre [`/WeatherForecast`](http://localhost:5044/WeatherForecast) para probar el endpoint de muestra o [`/openapi/v1.json`](http://localhost:5044/openapi/v1.json) para consultar el contrato OpenAPI en desarrollo.

Como alternativa, usa PowerShell con el SDK de .NET 10:

```powershell
Set-Location -LiteralPath 'D:\proyecto-final\proyecto-web_api-gestcom-njh'
dotnet --version
dotnet run --project '.\api-gestion-comercial-njh\api-gestion-comercial-njh.csproj' --launch-profile http
```

Mantén la API abierta mientras haces pruebas. Para detenerla desde PowerShell, presiona **Ctrl + C**.

### 2. Ejecuta Android en el teléfono físico

1. En Android Studio, abre `D:\proyecto-final\proyecto-aplicacion_movil\gestion-comercial-njh`, la carpeta que contiene `settings.gradle.kts`.
2. Sincroniza Gradle. El proyecto declara `compileSdk` 37 y `minSdk` 28: el IDE necesita el SDK de compilación y el dispositivo debe tener API 28 o superior.
3. Conecta el teléfono por USB, habilita la depuración USB y autoriza el equipo. Confirma que `adb devices` lo muestre como `device`. Selecciónalo junto con el módulo `app` y presiona **Run**.

### 3. Conecta Android a la API cuando se integre Retrofit

- Ejecuta `adb reverse tcp:5044 tcp:5044` desde **Platform-Tools**. La URL base de depuración en el teléfono es `http://127.0.0.1:5044/`.
- Al implementar Retrofit, el perfil de depuración USB de la API escuchará solo en loopback y no redirigirá a HTTPS. Android declarará `INTERNET` y permitirá HTTP a loopback solo en `debug`. Las demás configuraciones usarán HTTPS.

## Problemas frecuentes

| Síntoma | Qué comprobar |
| --- | --- |
| Visual Studio no abre la solución o Android Studio no reconoce Gradle. | Vuelve a abrir el `.slnx` o la carpeta Android desde `D:\proyecto-final`. En Android, verifica que `local.properties` apunte a un SDK instalado en este equipo. |
| No responde la API de muestra. | Revisa si sigue ejecutándose y si el puerto en la consola coincide con el de la URL. Para el perfil HTTPS, usa la URL HTTPS indicada en la consola y comprueba el certificado de desarrollo. |
| Android no llega a la API. | Comprueba `/WeatherForecast` en el equipo, el estado `device` en `adb devices` y el túnel en `adb reverse --list`. Si el teléfono se desconectó, vuelve a ejecutar `adb reverse tcp:5044 tcp:5044`. |

## Comprobaciones opcionales

Desde la raíz Android, ejecuta `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest` para compilar y ejecutar las pruebas JVM. Desde la raíz de la API, ejecuta `dotnet build .\proyecto-web_api-gestcom-njh.slnx` para comprobar la compilación de la solución.

Consulta el [contrato del primer recorrido](docs/contrato-primer-recorrido.md) para implementar y verificar el acceso, catálogo y kardex. La especificación completa se mantiene en las notas del proyecto.
