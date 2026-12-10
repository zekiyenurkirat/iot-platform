<#
.SYNOPSIS
  Sorgulama API'sini %JAVA_HOME%\bin\java.exe ile calistirir (-Xmx256m, saat dilimi UTC). Varsayilan port 8080.

.DESCRIPTION
  Ayarlar ortam degiskenleridir: DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD, JWT_SECRET, SERVER_PORT,
  SERVER_ADDRESS, CORS_ALLOWED_ORIGINS, JWT_TTL_MINUTES, SWAGGER_ENABLED. Verilmemis olanlari betik .env'den tamamlar:
      POSTGRES_HOST_PORT -> DB_PORT, POSTGRES_DB -> DB_NAME, POSTGRES_USER -> DB_USER,
      POSTGRES_PASSWORD -> DB_PASSWORD, JWT_SECRET -> JWT_SECRET
  Gizli degerler YALNIZCA java surecine verilir: ekrana yazilmaz, komut satirina konmaz, betik bitince silinir.
  API varsayilan olarak yalnizca 127.0.0.1'i dinler; baska adres icin SERVER_ADDRESS ortam degiskeni.
  Durdurmak icin Ctrl+C. Swagger UI: http://127.0.0.1:8080/swagger-ui/index.html

.EXAMPLE
  .\scripts\run-query-api.ps1
#>

$ErrorActionPreference = "Stop"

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

$port = if ($env:SERVER_PORT) { [int]$env:SERVER_PORT } else { 8080 }
$dinleyen = @(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)
if ($dinleyen.Count -gt 0) {
    $no = $dinleyen[0].OwningProcess
    $ad = (Get-Process -Id $no -ErrorAction SilentlyContinue).ProcessName
    Stop-WithError ("$port PORTU DOLU: '$ad' (PID $no) dinliyor. API BASLATILMADI. O programi kapatin ya da baska port secin: " +
        "`$env:SERVER_PORT = '8081'  (diger betiklere de -Adres http://127.0.0.1:8081 verin)")
}
$adres = if ($env:SERVER_ADDRESS) { $env:SERVER_ADDRESS } else { "127.0.0.1" }

# Web sunucusu Java NIO Selector kullanir; bu makinede TEMP altindaki Unix domain socket basarisiz oluyor (P8)
$socketDir = Join-Path $kok ".tmp"
New-Item -ItemType Directory -Force -Path $socketDir | Out-Null
$socketDir = (Resolve-Path -LiteralPath $socketDir).Path

$eklenenler = @()
$esleme = [ordered]@{
    "DB_PORT" = "POSTGRES_HOST_PORT"; "DB_NAME" = "POSTGRES_DB"; "DB_USER" = "POSTGRES_USER"
    "DB_PASSWORD" = "POSTGRES_PASSWORD"; "JWT_SECRET" = "JWT_SECRET"
}
$eksikler = @($esleme.Keys | Where-Object { [string]::IsNullOrWhiteSpace((Get-Item -LiteralPath "Env:$_" -ErrorAction SilentlyContinue).Value) })
if ($eksikler.Count -gt 0) {
    $envDosyasi = Join-Path $kok ".env"
    if (-not (Test-Path -LiteralPath $envDosyasi)) { Stop-WithError ".env yok" }
    $satirlar = Get-Content -LiteralPath $envDosyasi
    foreach ($anahtar in $eksikler) {
        # -cmatch: Turkce yerel ayarda -match, [A-Z] icinde 'I' harfini kacirir (P5)
        $satir = $satirlar | Where-Object { $_ -cmatch ("^" + $esleme[$anahtar] + "=") } | Select-Object -First 1
        if ($satir) {
            $deger = ($satir -split '=', 2)[1].Trim().Trim('"').Trim("'")
            if ($deger) { Set-Item -LiteralPath "Env:$anahtar" -Value $deger; $eklenenler += $anahtar }
        }
    }
    $hala = @($esleme.Keys | Where-Object { [string]::IsNullOrWhiteSpace((Get-Item -LiteralPath "Env:$_" -ErrorAction SilentlyContinue).Value) })
    if ($hala.Count -gt 0) {
        foreach ($k in $eklenenler) { Remove-Item -LiteralPath "Env:$k" -ErrorAction SilentlyContinue }
        Stop-WithError (".env'de eksik anahtar: " + (($hala | ForEach-Object { $esleme[$_] }) -join ", "))
    }
    Write-Host (".env'den okundu (degerler gosterilmez): " + ($eklenenler -join ", "))
}
Write-Host ("API: http://127.0.0.1:$port   Swagger UI: http://127.0.0.1:$port/swagger-ui/index.html")
if ($adres -eq "127.0.0.1") { Write-Host "Dinlenen adres: 127.0.0.1 (yalnizca bu bilgisayar)" }
else { Write-Host "DIKKAT: dinlenen adres $adres - API agdan erisilebilir olabilir ve trafik sifresizdir (U9'a kadar)." -ForegroundColor Yellow }
Write-Host ("Veritabani hedefi: localhost:" + $env:DB_PORT + "/" + $env:DB_NAME)

try {
    # -D argumanlari TIRNAK icinde (PowerShell 5.1 noktadan boler, P7)
    & $java -Xmx256m "-Duser.timezone=UTC" "-Djdk.net.unixdomain.tmpdir=$socketDir" -jar $jar.FullName @args
}
finally {
    $kod = $LASTEXITCODE
    foreach ($k in $eklenenler) { Remove-Item -LiteralPath "Env:$k" -ErrorAction SilentlyContinue }
    exit $kod
}
