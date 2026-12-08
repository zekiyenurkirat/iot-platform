# U5 kaniti: veri alim servisine DORT GECERSIZ mesaj gonderir (Mosquitto konteynerindeki mosquitto_pub ile, QoS 1).
# Calistirma (PowerShell, proje klasorunde; servis ve yigin acik olmali):
#   .\scripts\gecersiz-mesaj-gonder.ps1
# Beklenen (servisin logunda): 4 tane "REDDEDILDI" satiri (neden + kisaltilmis govde), ozet sayaclarinda
# reddedilen +4. Kafka'daki mesaj sayisi DEGISMEMELI. Servisi kapatip acinca bu mesajlar TEKRAR GELMEMELI
# (onaylandiklari icin).
# Gonderilenler: (1) bozuk JSON, (2) bilinmeyen alanli JSON, (3) konu-govde uyusmazligi (govdede sensor-001,
# konuda sensor-999), (4) 5000 bayt (sinir 4096).
# (Cikti ASCII: Windows PowerShell 5.1'de Turkce harfler bozulabilir, bkz. docs/karsilasilan-problemler-notlari.md P1.)

$ErrorActionPreference = "Stop"
$ci = [Globalization.CultureInfo]::InvariantCulture
$simdi = [DateTime]::UtcNow.ToString("yyyy-MM-dd'T'HH:mm:ss.fff'Z'", $ci)

function Yeni-Json([string]$ekAlan = "") {
    $id = [Guid]::NewGuid().ToString()
    '{"eventId":"' + $id + '","deviceId":"sensor-001","sensorType":"TEMPERATURE","value":23.5,"unit":"C","timestamp":"' + $simdi + '"' + $ekAlan + '}'
}

function Gonder([string]$konu, [string]$govde, [string]$aciklama) {
    $govde | docker exec -i iot-mosquitto mosquitto_pub -h localhost -q 1 -t $konu -s
    if ($LASTEXITCODE -ne 0) { Write-Host "HATA: gonderilemedi ($aciklama), kod $LASTEXITCODE"; exit 1 }
    Write-Host ("gonderildi: " + $aciklama + "  (konu " + $konu + ")")
}

Gonder "sensors/sensor-001/TEMPERATURE" "{bozuk json" "1) bozuk JSON"
Gonder "sensors/sensor-001/TEMPERATURE" (Yeni-Json ',"ekstra":1') "2) bilinmeyen alanli JSON"
Gonder "sensors/sensor-999/TEMPERATURE" (Yeni-Json) "3) konu-govde uyusmazligi"
Gonder "sensors/sensor-001/TEMPERATURE" ("a" * 5000) "4) 5000 bayt (sinir 4096)"
Write-Host "4 gecersiz mesaj gonderildi. Servis logunda 4 REDDEDILDI satiri ve reddedilen sayacinda +4 beklenir."
