<#
.SYNOPSIS
  Veri alım servisini %JAVA_HOME%\bin\java.exe ile çalıştırır (-Xmx256m, saat dilimi UTC).

.DESCRIPTION
  Neden var: PATH'teki "C:\Program Files\Common Files\Oracle\Java\javapath\java.exe" gerçek JVM değil, bir
  yönlendiricidir; Ctrl+C'de kabuk yönlendiriciyi bekler, servisin kapanış özeti yazılmadan istem döner
  (docs/karsilasilan-problemler-notlari.md, P3). Bu betik gerçek java.exe'yi doğrudan çağırır.

  Servis ayarları ortam değişkenleridir (parola dahil): MQTT_HOST, MQTT_PORT, MQTT_USERNAME, MQTT_PASSWORD,
  MQTT_CLIENT_ID, KAFKA_BOOTSTRAP_SERVERS, KAFKA_TOPIC ... Hepsi isteğe bağlıdır; varsayılanlar yerel Docker
  yığınına uyar. Tüm liste için:  .\scripts\run-ingestion.ps1 --help

  Durdurmak için Ctrl+C: servis bekleyen mesajların Kafka onayını bekler, özeti yazar ve çıkar (kod 0).
  Betiğin kendi hata kodu 4'tür (JAVA_HOME tanımsız/hatalı ya da jar yok).

  Not: Bu dosya BOM'lu UTF-8 kaydedilmiştir; Windows PowerShell 5.1 BOM'suz dosyayı ANSI sanıp Türkçe harfleri bozar.

.EXAMPLE
  .\scripts\run-ingestion.ps1
#>

$ErrorActionPreference = "Stop"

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

# MQTT portu: MQTT_PORT ortam değişkeni AÇIKÇA verilmişse o kullanılır; verilmemişse .env'deki MQTT_HOST_PORT
# (docker-compose'un yayımladığı host portu). Böylece başka bir proje 1883'ü tutarken yanlışlıkla onun brokerına
# gidilmez (problem notları P10). Yalnızca bu anahtar okunur; .env'deki diğer değerlere (parolalar) bakılmaz.
if ([string]::IsNullOrWhiteSpace($env:MQTT_PORT)) {
    $envDosyasi = Join-Path $PSScriptRoot "..\.env"
    if (Test-Path -LiteralPath $envDosyasi) {
        # -cmatch: Türkçe yerel ayarda -match, [A-Z] içinde 'I' harfini kaçırır (problem notları P5)
        $satir = Get-Content -LiteralPath $envDosyasi | Where-Object { $_ -cmatch '^MQTT_HOST_PORT=' } | Select-Object -First 1
        if ($satir) {
            $deger = ($satir -split '=', 2)[1].Trim()
            if ($deger -match '^[0-9]+$') {
                $env:MQTT_PORT = $deger
                Write-Host "MQTT portu .env'den okundu: $deger (MQTT_HOST_PORT)"
            }
        }
    }
}
if ([string]::IsNullOrWhiteSpace($env:MQTT_PORT)) {
    Stop-WithError "MQTT portu belli degil: .env'e MQTT_HOST_PORT yazin ya da MQTT_PORT ortam degiskenini verin"
}

# Ctrl+C servisi durdurur ama özet yazılıp java bitene kadar beklenir; çıkış kodu finally içinde iletilir
try {
    # "-Duser.timezone=UTC" TIRNAK İÇİNDE olmalı: Windows PowerShell 5.1 tırnaksız -Dx.y=z argümanını noktadan bölüp
    # Java'ya iki parça verir ("main class .timezone=UTC bulunamadı" hatası, problem notları P7)
    & $java -Xmx256m "-Duser.timezone=UTC" "-Djdk.net.unixdomain.tmpdir=$socketDir" -jar $jar.FullName @args
}
finally {
    exit $LASTEXITCODE
}
