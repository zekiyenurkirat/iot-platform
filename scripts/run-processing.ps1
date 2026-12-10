<#
.SYNOPSIS
  Isleme servisini %JAVA_HOME%\bin\java.exe ile calistirir (-Xmx256m, saat dilimi UTC).

.DESCRIPTION
  Neden var: PATH'teki "C:\Program Files\Common Files\Oracle\Java\javapath\java.exe" gercek JVM degil, bir
  yonlendiricidir; Ctrl+C'de kabuk yonlendiriciyi bekler, servisin kapanis ozeti yazilmadan istem doner
  (docs/karsilasilan-problemler-notlari.md, P3). Bu betik gercek java.exe'yi dogrudan cagirir.

  Veritabani ayarlari: DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD. Verilmemis olanlari betik .env'den
  tamamlar: POSTGRES_HOST_PORT -> DB_PORT, POSTGRES_DB -> DB_NAME, DB_PROCESSING_PASSWORD -> DB_PASSWORD;
  kullanici en az yetkili "iot_processing". Parola YALNIZCA java surecine verilir: ekrana ve komut satirina
  yazilmaz, bu terminalde tanimlanmaz.

  Kafka ve diger ayarlar da ortam degiskenidir (KAFKA_BOOTSTRAP_SERVERS, KAFKA_TOPIC, PROCESSING_GROUP_ID ...).
  Hepsi istege baglidir; varsayilanlar yerel Docker yigina uyar. Tum liste:  .\scripts\run-processing.ps1 --help

  Durdurmak icin Ctrl+C: servis o an islenen grubu bitirir, ozeti yazar ve cikar (kod 0).
  Betigin kendi hata kodu 4'tur (JAVA_HOME tanimsiz/hatali, jar yok ya da .env'de gereken anahtar yok).

.EXAMPLE
  .\scripts\run-processing.ps1
#>

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "ortak.ps1")

function Stop-WithError([string]$message) {
    [Console]::Error.WriteLine("HATA: $message")
    exit 4
}

if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    Stop-WithError ("JAVA_HOME tanimli degil. Bir kez ayarlayin (JDK 21 klasorunuzu yazin), sonra YENI bir terminal acin:`n" +
        '  setx JAVA_HOME "C:\Program Files\Java\jdk-21.0.10"')
}

$java = Join-Path $env:JAVA_HOME "bin\java.exe"
if (-not (Test-Path -LiteralPath $java -PathType Leaf)) {
    Stop-WithError "JAVA_HOME altinda bin\java.exe bulunamadi: $java"
}

$target = Join-Path $PSScriptRoot "..\processing-service\target"
$jar = Get-ChildItem -LiteralPath $target -Filter "processing-service-*.jar" -ErrorAction SilentlyContinue |
    Select-Object -First 1
if (-not $jar) {
    Stop-WithError "Isleme servisi jar'i bulunamadi ($target). Once proje kokunde: .\mvnw.cmd -B verify"
}

# Kafka istemcisi Java NIO Selector kullanir; Windows'ta JDK 21 bunun icin TEMP klasorunde bir Unix domain socket
# acar. Bu makinede TEMP (AppData\Local\Temp) altinda bu baglanti "Invalid argument: connect" hatasiyla basarisiz
# oldu; proje icindeki .tmp klasoruyle calisiyor (problem notlari P8; tuketicide de ayni sorun olustugu olculdu).
$socketDir = Join-Path $PSScriptRoot "..\.tmp"
New-Item -ItemType Directory -Force -Path $socketDir | Out-Null
$socketDir = (Resolve-Path -LiteralPath $socketDir).Path

# Veritabani ayarlari: acikca verilmis ortam degiskeni onceliklidir; verilmemisler .env'den. Degerler yalnizca
# java surecine verilir, bu terminalde tanimlanmaz.
$envDosyasi = Join-Path $PSScriptRoot "..\.env"
$ortam = @{}
$esleme = [ordered]@{ "DB_PORT" = "POSTGRES_HOST_PORT"; "DB_NAME" = "POSTGRES_DB"; "DB_PASSWORD" = "DB_PROCESSING_PASSWORD" }
$eksik = @()
foreach ($ad in $esleme.Keys) {
    if (-not [string]::IsNullOrWhiteSpace((Get-Item -LiteralPath "Env:$ad" -ErrorAction SilentlyContinue).Value)) { continue }
    $deger = Oku-Ayar $esleme[$ad] $envDosyasi
    if ($deger) { $ortam[$ad] = $deger } else { $eksik += $esleme[$ad] }
}
if ($eksik.Count -gt 0) { Stop-WithError (".env'de eksik ya da bos: " + ($eksik -join ", ")) }
if ([string]::IsNullOrWhiteSpace($env:DB_USER)) { $ortam.DB_USER = "iot_processing" }   # en az yetkili rol
$port = if ($ortam.DB_PORT) { $ortam.DB_PORT } else { $env:DB_PORT }
$ad = if ($ortam.DB_NAME) { $ortam.DB_NAME } else { $env:DB_NAME }
Write-Host "Veritabani hedefi: localhost:$port/$ad"

$calisan = @(Calisan-Compose-Servisi "processing")
if ($calisan.Count -gt 0) {
    Stop-WithError ("compose'da processing servisi calisiyor ($($calisan -join ', ')): ikinci kopya aynı tüketici grubunu bölüşür. Once: docker compose stop processing")
}

# Ctrl+C servise de gider; ozetini yazip bitmesi beklenir ve cikis kodu aynen iletilir
exit (Calistir $java (@("-Xmx256m", "-Duser.timezone=UTC", "-Djdk.net.unixdomain.tmpdir=$socketDir", "-jar", $jar.FullName) + $args) $ortam)
