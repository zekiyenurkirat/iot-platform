# U5 kaniti: Kafka konusundaki mesajlari ve BENZERSIZ eventId sayisini sayar (kayipsizlik kaniti).
# Calistirma (PowerShell, proje klasorunde; docker compose up -d ile yigin acik olmali):
#   .\scripts\kafka-eventid-say.ps1                      # sensor.readings konusu
#   .\scripts\kafka-eventid-say.ps1 -Topic smoke.readings -Ornek 5
# Konuyu BASTAN okur (--from-beginning); okuma bitince tuketici "TimeoutException" yazar, bu hata degildir:
# --timeout-ms suresince yeni mesaj gelmeyince tuketici normal bicimde kapanir (betik bu satiri gostermez).
#
# Dogru olcut BENZERSIZ eventId sayisidir. Toplam mesaj daha buyuk olabilir: servis kapanirken onaylanmamis
# mesajlar, ya da baglanti yenilenince broker tekrar yolladigi mesajlar Kafka'ya ikinci kez gidebilir
# (mukerrer; isleme servisi UNIQUE(event_id) ile tek satira indirir).
# (Cikti ASCII: Windows PowerShell 5.1'de Turkce harfler bozulabilir, bkz. docs/karsilasilan-problemler-notlari.md P1.)

param(
    [string]$Topic = "sensor.readings",
    [int]$TimeoutMs = 10000,
    [int]$Ornek = 3
)

$ErrorActionPreference = "Continue"
$ids = New-Object 'System.Collections.Generic.HashSet[string]'
$anahtarlar = New-Object 'System.Collections.Generic.HashSet[string]'
$toplam = 0
$ornekler = New-Object System.Collections.Generic.List[string]

docker exec iot-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic $Topic `
    --from-beginning --timeout-ms $TimeoutMs --property print.key=true --property key.separator="|" 2>$null |
    ForEach-Object {
        $satir = [string]$_
        $m = [regex]::Match($satir, '"eventId":"([0-9a-fA-F-]{36})"')
        if ($m.Success) {
            $toplam++
            [void]$ids.Add($m.Groups[1].Value.ToLowerInvariant())
            $bar = $satir.IndexOf("|")
            if ($bar -gt 0) { [void]$anahtarlar.Add($satir.Substring(0, $bar)) }
            if ($ornekler.Count -lt $Ornek) { $ornekler.Add($satir) }
        }
    }

Write-Host "Kafka konusu: $Topic"
foreach ($o in $ornekler) { Write-Host ("  ornek: " + $o) }
Write-Host ("toplam mesaj           : " + $toplam)
Write-Host ("benzersiz eventId      : " + $ids.Count)
Write-Host ("farkli anahtar (cihaz) : " + $anahtarlar.Count)
Write-Host ("mukerrer (toplam - benzersiz): " + ($toplam - $ids.Count))
