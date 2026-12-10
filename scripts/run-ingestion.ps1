<#
.SYNOPSIS
  Veri alım servisini %JAVA_HOME%\bin\java.exe ile çalıştırır (-Xmx256m, saat dilimi UTC).

.DESCRIPTION
  Neden var: PATH'teki "C:\Program Files\Common Files\Oracle\Java\javapath\java.exe" gerçek JVM değil, bir
  yönlendiricidir; Ctrl+C'de kabuk yönlendiriciyi bekler, servisin kapanış özeti yazılmadan istem döner
  (docs/karsilasilan-problemler-notlari.md, P3). Bu betik gerçek java.exe'yi doğrudan çağırır.

  Bağlantı TLS'dir; port, parola ve CA .env ve certs\ klasöründen okunur ve yalnızca java sürecine verilir.
  İsteğe bağlı ortam değişkenleri: MQTT_HOST, MQTT_CLIENT_ID, KAFKA_BOOTSTRAP_SERVERS, KAFKA_TOPIC ...
  Tüm liste için:  .\scripts\run-ingestion.ps1 --help

  Durdurmak için Ctrl+C: servis bekleyen mesajların Kafka onayını bekler, özeti yazar ve çıkar (kod 0).
  Betiğin kendi hata kodu 4'tür (JAVA_HOME tanımsız/hatalı ya da jar yok).

  Not: Bu dosya BOM'lu UTF-8 kaydedilmiştir; Windows PowerShell 5.1 BOM'suz dosyayı ANSI sanıp Türkçe harfleri bozar.

.EXAMPLE
  .\scripts\run-ingestion.ps1
#>

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "ortak.ps1")

function Stop-WithError([string]$message) {
    [Console]::Error.WriteLine("HATA: $message")
    exit 4
}

if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    Stop-WithError ("JAVA_HOME tanımlı değil. Bir kez ayarlayın (JDK 21 klasörünüzü yazın), sonra YENİ bir terminal açın:`n" +
        '  setx JAVA_HOME "C:\Program Files\Java\jdk-21.0.10"')
}

$java = Join-Path $env:JAVA_HOME "bin\java.exe"
if (-not (Test-Path -LiteralPath $java -PathType Leaf)) {
    Stop-WithError "JAVA_HOME altında bin\java.exe bulunamadı: $java"
}

$target = Join-Path $PSScriptRoot "..\ingestion-service\target"
$jar = Get-ChildItem -LiteralPath $target -Filter "ingestion-service-*.jar" -ErrorAction SilentlyContinue |
    Select-Object -First 1
if (-not $jar) {
    Stop-WithError "Veri alım servisi jar'ı bulunamadı ($target). Önce proje kökünde: .\mvnw.cmd -B verify"
}

# Kafka istemcisi Java NIO Selector kullanır; Windows'ta JDK 21 bunun için TEMP klasöründe bir Unix domain socket
# açar. Bu makinede TEMP (AppData\Local\Temp) altında bu bağlantı "Unable to establish loopback connection / Invalid
# argument: connect" hatasıyla başarısız oldu; proje içindeki .tmp klasörüyle çalışıyor (problem notları P8).
$socketDir = Join-Path $PSScriptRoot "..\.tmp"
New-Item -ItemType Directory -Force -Path $socketDir | Out-Null
$socketDir = (Resolve-Path -LiteralPath $socketDir).Path

# Bağlantı ayarları: açıkça verilmiş ortam değişkeni önceliklidir; verilmemişse .env'den. Parola ve diğerleri
# YALNIZCA java sürecine verilir (bu terminalde tanımlanmaz, ekrana yazılmaz).
$envDosyasi = Join-Path $PSScriptRoot "..\.env"
$ortam = @{}
if ([string]::IsNullOrWhiteSpace($env:MQTT_PORT)) {
    $port = Oku-Ayar "MQTT_HOST_PORT" $envDosyasi
    if (-not $port) { Stop-WithError "MQTT portu belli degil: .env'e MQTT_HOST_PORT yazin ya da MQTT_PORT verin" }
    $ortam.MQTT_PORT = $port
    Write-Host "MQTT portu .env'den okundu: $port (MQTT_HOST_PORT)"
}
if ([string]::IsNullOrWhiteSpace($env:MQTT_USERNAME)) { $ortam.MQTT_USERNAME = "ingestion" }
if ([string]::IsNullOrWhiteSpace($env:MQTT_PASSWORD)) {
    $parola = Oku-Ayar "MQTT_INGESTION_PASSWORD" $envDosyasi
    if (-not $parola) { Stop-WithError ".env'de MQTT_INGESTION_PASSWORD yok" }
    $ortam.MQTT_PASSWORD = $parola
}
if ([string]::IsNullOrWhiteSpace($env:MQTT_CA_FILE)) {
    $ca = Join-Path $PSScriptRoot "..\certs\ca.crt"
    if (-not (Test-Path -LiteralPath $ca)) { Stop-WithError "certs\ca.crt yok. Once: .\scripts\generate-certs.ps1" }
    $ortam.MQTT_CA_FILE = (Resolve-Path -LiteralPath $ca).Path
}

$calisan = @(Calisan-Compose-Servisi "ingestion")
if ($calisan.Count -gt 0) {
    Stop-WithError ("compose'da ingestion servisi calisiyor ($($calisan -join ', ')): aynı MQTT kimliğiyle iki alım servisi birbirini düşürür. Once: docker compose stop ingestion")
}

# Ctrl+C servise de gider; kapanış özetini yazıp bitmesi beklenir ve çıkış kodu aynen iletilir.
# "-Duser.timezone=UTC" tek argüman olarak verilir (P7).
exit (Calistir $java (@("-Xmx256m", "-Duser.timezone=UTC", "-Djdk.net.unixdomain.tmpdir=$socketDir", "-jar", $jar.FullName) + $args) $ortam)
