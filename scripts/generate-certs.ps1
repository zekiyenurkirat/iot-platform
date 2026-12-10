<#
.SYNOPSIS
  Projenin yerel CA'sını, Mosquitto ve API sunucu sertifikalarını ve MQTT parola dosyasını üretir (certs\ klasörü).

.DESCRIPTION
  CA, ad kısıtlamasıyla (nameConstraints) YALNIZCA "localhost", "mosquitto" ve 127.0.0.1 için geçerli sertifika
  verebilir: CA anahtarı ele geçse bile başka bir site için güvenilen sertifika üretilemez. "mosquitto", Docker Compose
  ağında servislerin brokera bağlandığı addır ve yalnızca broker sertifikasında bulunur. Süreler: CA 3 yıl, sunucu 1 yıl.

  Gizli değerler .env'den okunur ve yalnızca alt süreçlerin (openssl, docker) ortamına verilir. certs\ depoya girmez.
  Var olan sertifikalar -Yenile verilmeden değiştirilmez. -Yenile eski dosyaları SİLMEZ, certs\eski-<sıra>\ altına
  taşır; eski CA'yı güven deposundan kaldırıp yenisini ekleyin.

  Gerekli .env anahtarları: CA_KEY_PASSWORD, API_KEYSTORE_PASSWORD, MQTT_SIMULATOR_PASSWORD,
  MQTT_INGESTION_PASSWORD, MQTT_HEALTH_PASSWORD (hepsi en az 12 harf/rakam).

.EXAMPLE
  .\scripts\generate-certs.ps1
#>
param([string]$EnvDosyasi = "", [string]$Klasor = "", [switch]$Yenile)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "ortak.ps1")
$kok = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
if (-not $EnvDosyasi) { $EnvDosyasi = Join-Path $kok ".env" }
if (-not $Klasor) { $Klasor = Join-Path $kok "certs" }

$ayar = Zorunlu-Ayarlar @("CA_KEY_PASSWORD", "API_KEYSTORE_PASSWORD", "MQTT_SIMULATOR_PASSWORD",
    "MQTT_INGESTION_PASSWORD", "MQTT_HEALTH_PASSWORD") $EnvDosyasi
foreach ($a in $ayar.Keys) {
    if ($ayar[$a] -cnotmatch '^[A-Za-z0-9]{12,}$') { throw "$a en az 12 karakter olmalı ve yalnızca harf/rakam içermeli" }
}
if ((Test-Path -LiteralPath (Join-Path $Klasor "ca.crt")) -and -not $Yenile) {
    Write-Host "Sertifikalar zaten var: $Klasor  (üzerine yazmak için -Yenile)"
    exit 3
}
# Çalışan broker certs\ içindeki dosyaları bağlı tutar; dosyalar altından değiştirilirse yenisi oluşturulamıyor
# (problem notları P22). Hiçbir şeyi taşımadan önce denetlenir.
if ((Test-Path -LiteralPath (Join-Path $Klasor "ca.crt")) -and ((docker ps -q --filter "name=^iot-mosquitto$" 2>$null))) {
    Write-Host "iot-mosquitto çalışıyor. Önce durdurun (veri silinmez): docker compose stop mosquitto" -ForegroundColor Red
    exit 3
}
New-Item -ItemType Directory -Force -Path $Klasor | Out-Null
$Klasor = (Resolve-Path -LiteralPath $Klasor).Path
$eskiDosyalar = @(Get-ChildItem -LiteralPath $Klasor -File)
if ($eskiDosyalar.Count -gt 0) {
    $sira = 1
    while (Test-Path -LiteralPath (Join-Path $Klasor "eski-$sira")) { $sira++ }
    $yedek = Join-Path $Klasor "eski-$sira"
    New-Item -ItemType Directory -Path $yedek | Out-Null
    $eskiDosyalar | ForEach-Object { Move-Item -LiteralPath $_.FullName -Destination $yedek }
    Write-Host "Eski dosyalar taşındı (silinmedi): $yedek"
}
$openssl = OpenSsl-Yolu
$ortam = @{ CA_PW = $ayar.CA_KEY_PASSWORD; KS_PW = $ayar.API_KEYSTORE_PASSWORD }

function Ssl([string[]]$argumanlar) {
    $kod = Calistir $openssl $argumanlar $ortam -Sessiz
    if ($kod -ne 0) { throw ("openssl başarısız (çıkış $kod): " + $argumanlar[0]) }
}
function P([string]$ad) { return Join-Path $Klasor $ad }

# ---------- CA ----------
Ssl @("genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-aes-256-cbc", "-pass", "env:CA_PW", "-out", (P "ca.key"))
Ssl @("req", "-x509", "-new", "-key", (P "ca.key"), "-passin", "env:CA_PW", "-sha256", "-days", "1095",
    "-subj", "/CN=IoT Platform Yerel CA 2",
    "-addext", "basicConstraints=critical,CA:TRUE,pathlen:0",
    "-addext", "keyUsage=critical,keyCertSign,cRLSign",
    "-addext", "nameConstraints=critical,permitted;DNS:localhost,permitted;DNS:mosquitto,permitted;IP:127.0.0.1/255.255.255.255",
    "-out", (P "ca.crt"))

# ---------- sunucu sertifikaları: her biri yalnızca kendisine bağlanılan adlar ----------
$adlar = @{ "mosquitto" = "DNS:localhost,DNS:mosquitto,IP:127.0.0.1"; "query-api" = "DNS:localhost,IP:127.0.0.1" }
$uzanti = P "sunucu.ext"
foreach ($ad in @("mosquitto", "query-api")) {
    Set-Content -LiteralPath $uzanti -Encoding ASCII -Value @(
        "basicConstraints=critical,CA:FALSE", "keyUsage=critical,digitalSignature", "extendedKeyUsage=serverAuth",
        "subjectAltName=$($adlar[$ad])", "authorityKeyIdentifier=keyid")
    Ssl @("genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-out", (P "$ad.key"))
    Ssl @("req", "-new", "-key", (P "$ad.key"), "-subj", "/CN=localhost", "-out", (P "$ad.csr"))
    Ssl @("x509", "-req", "-in", (P "$ad.csr"), "-CA", (P "ca.crt"), "-CAkey", (P "ca.key"), "-passin", "env:CA_PW",
        "-CAcreateserial", "-sha256", "-days", "365", "-extfile", $uzanti, "-out", (P "$ad.crt"))
    Remove-Item -LiteralPath (P "$ad.csr") -Force
}
Remove-Item -LiteralPath $uzanti -Force
Ssl @("pkcs12", "-export", "-inkey", (P "query-api.key"), "-in", (P "query-api.crt"), "-certfile", (P "ca.crt"),
    "-name", "query-api", "-passout", "env:KS_PW", "-out", (P "query-api.p12"))
# API anahtarı yalnızca parolalı anahtar deposunda kalır
Remove-Item -LiteralPath (P "query-api.key") -Force

# ---------- MQTT parola dosyası (özetlenmiş) ----------
$kabuk = 'set -e; f=/cikti/mosquitto-passwd; : > $f; mosquitto_passwd -b $f simulator "$S"; mosquitto_passwd -b $f ingestion "$I"; mosquitto_passwd -b $f saglik "$H"'
$kod = Calistir "docker" @("run", "--rm", "-e", "S", "-e", "I", "-e", "H", "-v", "${Klasor}:/cikti", "eclipse-mosquitto:2", "sh", "-c", $kabuk) `
    @{ S = $ayar.MQTT_SIMULATOR_PASSWORD; I = $ayar.MQTT_INGESTION_PASSWORD; H = $ayar.MQTT_HEALTH_PASSWORD } -Sessiz
if ($kod -ne 0) { throw "mosquitto parola dosyası üretilemedi (docker açık mı?)" }

Write-Host "Üretildi ($Klasor):"
Write-Host "  ca.crt, ca.key (parolalı), mosquitto.crt/.key, query-api.crt/.p12, mosquitto-passwd"
Ssl @("verify", "-CAfile", (P "ca.crt"), (P "mosquitto.crt"), (P "query-api.crt"))
Write-Host "Doğrulama: sunucu sertifikaları CA ile doğrulandı. CA'yı güven deposuna ekleme komutu README'de."
