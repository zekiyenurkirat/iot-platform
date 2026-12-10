<#
.SYNOPSIS
  Sensör simülatörünü %JAVA_HOME%\bin\java.exe ile çalıştırır; parametreleri aynen simülatöre geçirir.

.DESCRIPTION
  Neden var: PATH'teki "C:\Program Files\Common Files\Oracle\Java\javapath\java.exe" gerçek JVM değil, bir
  yönlendiricidir (gerçek JVM'i alt süreç olarak başlatır). Ctrl+C'de kabuk yönlendiriciyi bekler; istem özet
  yazılmadan döner ve çıkış kodu 130 yerine 0xC000013A olarak görünür (docs/karsilasilan-problemler-notlari.md, P3).
  Bu betik gerçek java.exe'yi doğrudan çağırır.

  Çıkış kodları: simülatörün kodları aynen döner (0, 1, 2, 3, 130). Betiğin kendi hata kodu 4'tür
  (JAVA_HOME tanımsız/hatalı ya da jar yok).

  Not: Bu dosya BOM'lu UTF-8 kaydedilmiştir; Windows PowerShell 5.1 BOM'suz dosyayı ANSI sanıp Türkçe harfleri bozar.

.EXAMPLE
  .\scripts\run-simulator.ps1 --devices=3 --rate=5 --count=100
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

$target = Join-Path $PSScriptRoot "..\simulator\target"
$jar = Get-ChildItem -LiteralPath $target -Filter "simulator-*.jar" -ErrorAction SilentlyContinue |
    Select-Object -First 1
if (-not $jar) {
    Stop-WithError "Simülatör jar'ı bulunamadı ($target). Önce proje kökünde: .\mvnw.cmd -B verify"
}

# MQTT portu: --port= AÇIKÇA verilmişse o kullanılır; verilmemişse .env'deki MQTT_HOST_PORT (docker-compose'un
# yayımladığı host portu). Böylece başka bir proje 1883'ü tutarken yanlışlıkla onun brokerına gidilmez (problem
# notları P10). Yalnızca bu anahtar okunur; .env'deki diğer değerlere (parolalar) bakılmaz.
$simulatorArgs = @($args)
if (-not ($simulatorArgs | Where-Object { $_ -like '--port=*' })) {
    $envDosyasi = Join-Path $PSScriptRoot "..\.env"
    if (Test-Path -LiteralPath $envDosyasi) {
        # -cmatch: Türkçe yerel ayarda -match, [A-Z] içinde 'I' harfini kaçırır (problem notları P5)
        $satir = Get-Content -LiteralPath $envDosyasi | Where-Object { $_ -cmatch '^MQTT_HOST_PORT=' } | Select-Object -First 1
        if ($satir) {
            $deger = ($satir -split '=', 2)[1].Trim()
            if ($deger -match '^[0-9]+$') {
                $simulatorArgs += "--port=$deger"
                Write-Host "MQTT portu .env'den okundu: $deger (MQTT_HOST_PORT)"
            }
        }
    }
}
if (-not ($simulatorArgs | Where-Object { $_ -like '--port=*' })) {
    Stop-WithError "MQTT portu belli degil: .env'e MQTT_HOST_PORT yazin ya da --port=N verin"
}

# Kimlik ve CA: açıkça verilmemişse simülatör kullanıcısı ve projenin CA'sı. Parola yalnızca java sürecine verilir.
if (-not ($simulatorArgs | Where-Object { $_ -like '--username=*' })) { $simulatorArgs += "--username=simulator" }
if (-not ($simulatorArgs | Where-Object { $_ -like '--cafile=*' })) {
    $ca = Join-Path $PSScriptRoot "..\certs\ca.crt"
    if (-not (Test-Path -LiteralPath $ca)) { Stop-WithError "certs\ca.crt yok. Önce: .\scripts\generate-certs.ps1" }
    $simulatorArgs += "--cafile=$((Resolve-Path -LiteralPath $ca).Path)"
}
$ortam = @{}
if ([string]::IsNullOrWhiteSpace($env:MQTT_PASSWORD)) {
    $parola = Oku-Ayar "MQTT_SIMULATOR_PASSWORD" (Join-Path $PSScriptRoot "..\.env")
    if (-not $parola) { Stop-WithError ".env'de MQTT_SIMULATOR_PASSWORD yok" }
    $ortam.MQTT_PASSWORD = $parola
}

# Ctrl+C simülatöre de gider; özetini yazıp bitmesi beklenir ve çıkış kodu aynen iletilir
exit (Calistir $java (@("-jar", $jar.FullName) + $simulatorArgs) $ortam)
