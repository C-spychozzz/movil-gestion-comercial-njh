param(
    [string]$Dispositivo,
    [switch]$SoloApi
)

$ErrorActionPreference = 'Stop'
$api = 'proyecto-web_api-gestcom-njh\api-gestion-comercial-njh'
$infraestructura = 'proyecto-web_api-gestcom-njh\Inventario.Infrastructure'
$paquete = 'com.example.gestion_comercial_njh'
$firebase = Join-Path $PSScriptRoot 'proyecto-aplicacion_movil\gestion-comercial-njh\app\google-services.json'

if (!(Test-Path -LiteralPath $firebase -PathType Leaf)) {
    throw 'Coloca el google-services.json de la app debug en app/google-services.json. Consulta el README.'
}
$configuracion = Get-Content -LiteralPath $firebase -Raw | ConvertFrom-Json
$proyecto = $configuracion.project_info.project_id
if ([string]::IsNullOrWhiteSpace($proyecto) -or
    $paquete -notin $configuracion.client.client_info.android_client_info.package_name) {
    throw "El google-services.json debe corresponder a la app $paquete."
}

if (!$SoloApi) {
    $adb = (Get-Command adb -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1).Source
    if (!$adb) {
        foreach ($sdk in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk")) {
            if (!$sdk) { continue }
            $candidato = Join-Path $sdk 'platform-tools\adb.exe'
            if (Test-Path -LiteralPath $candidato -PathType Leaf) {
                $adb = $candidato
                break
            }
        }
    }
    if (!$adb) { throw 'No se encontro adb. Configura ANDROID_HOME con la ruta del SDK que usa Android Studio.' }

    $equipos = & $adb devices
    if ($LASTEXITCODE) { throw 'adb no pudo listar los dispositivos.' }
    $listos = @($equipos | Where-Object { $_ -match '^\S+\s+device$' } | ForEach-Object { ($_ -split '\s+')[0] })
    if ($Dispositivo -and $Dispositivo -notin $listos) {
        throw "El dispositivo $Dispositivo no esta listo. Comprueba adb devices."
    }
    if (!$Dispositivo) {
        if (!$listos.Count) { throw 'Inicia el emulador en Android Studio o conecta el telefono y vuelve a ejecutar el script.' }
        if ($listos.Count -gt 1) { throw "Hay varios dispositivos: $($listos -join ', '). Usa -Dispositivo con el ID deseado." }
        $Dispositivo = $listos[0]
    }
}

$variables = @{
    'ConnectionStrings__Inventario' = 'Server=(localdb)\MSSQLLocalDB;Database=NJH_ValidacionLocal;Integrated Security=true'
    'Firebase__ProjectId' = $proyecto
    'AutenticacionLocal' = 'false'
}
$anteriores = @{}
Push-Location -LiteralPath $PSScriptRoot
try {
    foreach ($nombre in $variables.Keys) {
        $anteriores[$nombre] = [Environment]::GetEnvironmentVariable($nombre)
        [Environment]::SetEnvironmentVariable($nombre, $variables[$nombre])
    }
    dotnet tool restore
    if ($LASTEXITCODE) { throw 'No se pudo restaurar dotnet-ef. Comprueba el SDK de .NET 10 y el acceso a NuGet.' }
    dotnet ef database update --project $infraestructura --startup-project $api -- --environment Development
    if ($LASTEXITCODE) { throw 'No se pudo preparar NJH_ValidacionLocal. Comprueba que SQL Server Express LocalDB este instalado.' }
    if (!$SoloApi) {
        & $adb -s $Dispositivo reverse tcp:5044 tcp:5044
        if ($LASTEXITCODE) { throw "No se pudo conectar el dispositivo $Dispositivo al puerto 5044." }
    }
    Write-Host 'Cuando la API escuche en http://127.0.0.1:5044, ejecuta app en la variante debug.'
    dotnet run --no-build --project $api --launch-profile http
    if ($LASTEXITCODE) { throw 'La API no pudo ejecutarse. Revisa su salida y comprueba si el puerto 5044 esta ocupado.' }
} finally {
    foreach ($nombre in $anteriores.Keys) {
        [Environment]::SetEnvironmentVariable($nombre, $anteriores[$nombre])
    }
    Pop-Location
}
