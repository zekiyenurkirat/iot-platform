<#
.SYNOPSIS
  Sorgulama API'sini %JAVA_HOME%\bin\java.exe ile calistirir (-Xmx256m, saat dilimi UTC). Varsayilan port 8080.

.DESCRIPTION
  Yalnizca HTTPS (varsayilan port 8443). Ayarlar: DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD, JWT_SECRET,
  API_KEYSTORE, API_KEYSTORE_PASSWORD, SERVER_PORT, SERVER_ADDRESS, CORS_ALLOWED_ORIGINS, SWAGGER_ENABLED.
  Verilmemis olanlari betik .env'den (parolalar) ve certs\ klasorunden (anahtar deposu) tamamlar; veritabani
  kullanicisi en az yetkili "iot_api". Gizli degerler YALNIZCA java surecine verilir.
  API varsayilan olarak yalnizca 127.0.0.1'i dinler. Durdurmak icin Ctrl+C.
  Swagger UI: https://127.0.0.1:8443/swagger-ui/index.html

.EXAMPLE
  .\scripts\run-query-api.ps1
#>

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "ortak.ps1")

function Stop-WithError([string]$message) {
    [Console]::Error.WriteLine("HATA: $message")
    exit 4
}

if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) { Stop-WithError "JAVA_HOME tanimli degil." }
$java = Join-Path $env:JAVA_HOME "bin\java.exe"
if (-not (Test-Path -LiteralPath $java -PathType Leaf)) { Stop-WithError "JAVA_HOME altinda bin\java.exe bulunamadi: $java" }

$kok = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$jar = Get-ChildItem -LiteralPath (Join-Path $kok "query-api\target") -Filter "query-api-*.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jar) { Stop-WithError "query-api jar'i yok. Once: .\mvnw.cmd -B -pl query-api -am package -DskipTests" }
$enYeni = Get-ChildItem -LiteralPath (Join-Path $kok "query-api\src\main"), (Join-Path $kok "common\src\main") -Recurse -File |
    Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1
if ($enYeni.LastWriteTimeUtc -gt $jar.LastWriteTimeUtc) {
    Stop-WithError "query-api jar'i kaynaktan eski ($($enYeni.Name)). Once: .\mvnw.cmd -B -pl query-api -am package -DskipTests"
}

$port = if ($env:SERVER_PORT) { [int]$env:SERVER_PORT } else { 8443 }
$dinleyen = @(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)
if ($dinleyen.Count -gt 0) {
    $no = $dinleyen[0].OwningProcess
    $ad = (Get-Process -Id $no -ErrorAction SilentlyContinue).ProcessName
    Stop-WithError ("$port PORTU DOLU: '$ad' (PID $no) dinliyor. API BASLATILMADI. O programi kapatin ya da baska port secin: " +
        "`$env:SERVER_PORT = '8444'  (diger betiklere de -Adres https://127.0.0.1:8444 verin)")
}
$adres = if ($env:SERVER_ADDRESS) { $env:SERVER_ADDRESS } else { "127.0.0.1" }

# Web sunucusu Java NIO Selector kullanir; bu makinede TEMP altindaki Unix domain socket basarisiz oluyor (P8)
$socketDir = Join-Path $kok ".tmp"
New-Item -ItemType Directory -Force -Path $socketDir | Out-Null
$socketDir = (Resolve-Path -LiteralPath $socketDir).Path

# Acikca verilmis ortam degiskeni onceliklidir; verilmemisler .env'den. Degerler yalnizca java surecine verilir.
$envDosyasi = Join-Path $kok ".env"
$ortam = @{}
$esleme = [ordered]@{
    "DB_PORT" = "POSTGRES_HOST_PORT"; "DB_NAME" = "POSTGRES_DB"; "DB_PASSWORD" = "DB_API_PASSWORD"
    "JWT_SECRET" = "JWT_SECRET"; "API_KEYSTORE_PASSWORD" = "API_KEYSTORE_PASSWORD"
}
$eksik = @()
foreach ($k in $esleme.Keys) {
    if (-not [string]::IsNullOrWhiteSpace((Get-Item -LiteralPath "Env:$k" -ErrorAction SilentlyContinue).Value)) { continue }
    $deger = Oku-Ayar $esleme[$k] $envDosyasi
    if ($deger) { $ortam[$k] = $deger } else { $eksik += $esleme[$k] }
}
if ($eksik.Count -gt 0) { Stop-WithError (".env'de eksik ya da bos: " + ($eksik -join ", ")) }
if ([string]::IsNullOrWhiteSpace($env:DB_USER)) { $ortam.DB_USER = "iot_api" }   # en az yetkili rol
if ([string]::IsNullOrWhiteSpace($env:API_KEYSTORE)) {
    $depo = Join-Path $kok "certs\query-api.p12"
    if (-not (Test-Path -LiteralPath $depo)) { Stop-WithError "certs\query-api.p12 yok. Once: .\scripts\generate-certs.ps1" }
    $ortam.API_KEYSTORE = (Resolve-Path -LiteralPath $depo).Path.Replace('\', '/')
}
$dbPort = if ($ortam.DB_PORT) { $ortam.DB_PORT } else { $env:DB_PORT }
$dbAd = if ($ortam.DB_NAME) { $ortam.DB_NAME } else { $env:DB_NAME }
Write-Host ("API: https://127.0.0.1:$port   Swagger UI: https://127.0.0.1:$port/swagger-ui/index.html")
if ($adres -eq "127.0.0.1") { Write-Host "Dinlenen adres: 127.0.0.1 (yalnizca bu bilgisayar)" }
else { Write-Host "DIKKAT: dinlenen adres $adres - API agdan erisilebilir olabilir." -ForegroundColor Yellow }
Write-Host ("Veritabani hedefi: localhost:" + $dbPort + "/" + $dbAd)

# -D argumanlari tek arguman olarak verilir (P7)
exit (Calistir $java (@("-Xmx256m", "-Duser.timezone=UTC", "-Djdk.net.unixdomain.tmpdir=$socketDir", "-jar", $jar.FullName) + $args) $ortam)
