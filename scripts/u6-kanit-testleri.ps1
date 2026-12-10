<#
.SYNOPSIS
  U6 kanıt testleri (E0-E7): otomatik çalıştırır, her testte öncesi/sonrası sayıları ve GEÇTİ/KALDI yazar.

.DESCRIPTION
  Veri SİLMEZ: down -v, DROP, DELETE, TRUNCATE yoktur. "docker compose down" yalnızca E7'de ve -v OLMADAN çalışır.
  Yalnızca iot-platform projesinin kapsayıcılarına dokunur.

  Eklediği veri (gerçek tablolara ve Kafka'ya): E1 50, E2 100, E3 100, E4 2000, E5 200, E7 10 okuma (yaklaşık 2460),
  E3 alarmları, E6'da rejected_messages'a 1 satır ve her çalıştırmada yeni bir test.bozuk-<sayı> konusu
  (iot-processing-test grubuyla okunur).

  Ön koşullar: yığın açık (docker compose up -d), ALIM SERVİSİ sizin terminalinizde açık (scripts\run-ingestion.ps1),
  işleme servisi ve simülatör KAPALI, JAVA_HOME tanımlı, jar'lar üretilmiş (.\mvnw.cmd -B verify).

  İşleme servisi bu betiğin ayrı alt süreci olarak başlatılır; logları docs\test-results\u6-loglar\v9-sonrasi\ altına
  yazılır ve kontroller o loglardan yapılır. Var olan sonuc.txt dosyalarının üzerine yazılmaz (sonuc-2.txt, ...). Veritabanı parolası .env'den okunur, yalnızca alt sürecin ortam değişkenine verilir;
  ekrana, loga ve komut satırına yazılmaz. Sizin oturumunuzda hiçbir ortam değişkeni ayarlanmaz.
  MQTT_USERNAME / MQTT_PASSWORD tanımlanmaz. Portlar .env'den okunur.

  E8 (Ctrl+C ile temiz kapanış) betikte YOKTUR; elle yapılır.

  Not: Dosya BOM'lu UTF-8'dir (Windows PowerShell 5.1 için).

.PARAMETER SadeceOnKontrol
  Yalnızca ön koşulları ve şu anki sayıları gösterir; hiçbir şeyi başlatmaz, durdurmaz, göndermez.

.PARAMETER Testler
  Yalnızca verilen testleri çalıştırır (örn. -Testler E5,E7). Sıra her zaman E0..E7'dir. Kısmi çalıştırmanın log ve
  sonuç dosyaları u6-loglar\v9-sonrasi altında ayrı bir klasöre (örn. E5-E7) yazılır.

.PARAMETER IlkKalandaDur
  Bir test KALDI olursa sonraki testler çalıştırılmaz (özette ÇALIŞTIRILMADI görünür). Gözetimsiz çalıştırma için.

.EXAMPLE
  .\scripts\u6-kanit-testleri.ps1 -SadeceOnKontrol
.EXAMPLE
  .\scripts\u6-kanit-testleri.ps1
#>
param([switch]$SadeceOnKontrol, [string[]]$Testler, [switch]$IlkKalandaDur)

# Ortak işlevler (yazdırma, veritabanı/Kafka sayımları, süreçler, ön kontrol): kanit-ortak.ps1
. (Join-Path $PSScriptRoot "kanit-ortak.ps1")
# U9 (TLS) sonrası sonuçlar ayrı klasöre: u6-loglar altındaki eski dosyalar U6'nın kanıtıdır, üzerine yazılmaz
$logKlasoru = Join-Path $kok "docs\test-results\u6-loglar\v9-sonrasi"
# Her çalıştırmada YENİ konu: rejected_messages (konu, bölüm, offset) üzerinde tekildir. Aynı adlı konu silinip yeniden
# yaratılırsa offset 0'dan başlar, eski satırla çakışır ve yeni bozuk mesaj tabloya eklenmez (problem notları P13).
$BOZUK_KONU = "test.bozuk-" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$BOZUK_GRUP = "iot-processing-test"

# ------------------------------------------------------------------ testler
function Test-E0 {
    Baslik "E0: V5 göçü uygulanmış ve tüm testler geçiyor"
    Db "select version || ' | ' || description || ' | success=' || success from flyway_schema_history order by installed_rank" |
        ForEach-Object { Yaz "    $_" }
    $surum = DbSayi "select coalesce(max(version::int),0) from flyway_schema_history where success"
    Kontrol "E0" "Flyway sürümü (V6 uygulandı)" ">= 6" $surum ($surum -ge 6)
    $tablo = @(Db "select coalesce(to_regclass('public.rejected_messages')::text,'yok')")[0]
    Kontrol "E0" "rejected_messages tablosu var" "rejected_messages" $tablo ($tablo -eq "rejected_messages")
    Yaz "  testler çalışıyor: .\mvnw.cmd -B test (jar'lara dokunmaz; Docker ister, yaklaşık 2 dakika) ..."
    $cikti = & .\mvnw.cmd -B test 2>&1 | ForEach-Object { [string]$_ }
    $toplamlar = @($cikti | Where-Object { $_ -match '^\[(INFO|WARNING|ERROR)\] Tests run: \d+, Failures: \d+, Errors: \d+, Skipped: \d+\s*$' })
    $calisan = 0; $kotu = 0; $atlanan = 0
    foreach ($t in $toplamlar) {
        $m = [regex]::Match($t, 'Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)')
        $atlanan += [int]$m.Groups[4].Value
        $calisan += [int]$m.Groups[1].Value; $kotu += [int]$m.Groups[2].Value + [int]$m.Groups[3].Value
        Yaz "    $t"
    }
    $basarili = (@($cikti | Where-Object { $_ -match "BUILD SUCCESS" }).Count -gt 0)
    Kontrol "E0" "mvn test: BUILD SUCCESS, başarısız/hatalı 0" "5 modül, 0 hata" "$($toplamlar.Count) modül, $($calisan - $atlanan) test çalıştı, $atlanan atlandı (geçmiş sayılmaz), $kotu hata" ($basarili -and $kotu -eq 0 -and $toplamlar.Count -eq 5)
}

function Test-E1 {
    Baslik "E1: uçtan uca akış (simülatör -> MQTT -> alım -> Kafka -> işleme -> PostgreSQL)"
    $r = Akis-Testi "E1" @("--count=50", "--rate=25") "e1-simulator.json"
    $sema = Log-Iceriyor $script:anaServis "Şema doğrulandı"
    Kontrol "E1" "servis logu: şema doğrulandı" "var" $(if ($sema) { "var" } else { "yok" }) $sema
    $alarm = $r.Sonra.Alarms - $r.Once.Alarms
    Kontrol "E1" "anomali yok: yeni alarm oluşmadı" 0 $alarm ($alarm -eq 0)
    Ortak-Kontroller "E1" $r.Sonra
}

function Test-E2 {
    Baslik "E2: mükerrer mesaj (aynı eventId tekrar gönderilir)"
    $r = Akis-Testi "E2" @("--count=100", "--rate=50", "--duplicate-rate=0.3") "e2-simulator.json"
    $mukerrer = $r.SSonra["mükerrer"] - $r.SOnce["mükerrer"]
    Kontrol "E2" "simülatör mükerrer gönderdi (test anlamlı)" "> 0" $r.Ozet.duplicateSent ($r.Ozet.duplicateSent -gt 0)
    Kontrol "E2" "servis mükerrer sayacı = simülatörün gönderdiği mükerrer" $r.Ozet.duplicateSent $mukerrer ($mukerrer -eq $r.Ozet.duplicateSent)
    $kafkaFark = $r.Sonra.KafkaMesaj - $r.Once.KafkaMesaj
    Kontrol "E2" "mükerrerler Kafka'ya da gitti (mesaj artışı = toplam gönderilen)" $r.Ozet.totalSent $kafkaFark ($kafkaFark -eq $r.Ozet.totalSent)
    Mukerrer-Kaydi-Kontrol "E2" $r.Once $r.Sonra $r.Ozet.duplicateSent 0
    Ortak-Kontroller "E2" $r.Sonra
}

function Test-E3 {
    Baslik "E3: eşik aşımı ve alarm (anomalili ve mükerrerli)"
    $r = Akis-Testi "E3" @("--count=100", "--rate=50", "--anomaly-rate=0.3", "--duplicate-rate=0.3") "e3-simulator.json"
    $disi = DbSayi ("select count(*) from readings r join devices d on d.device_id=r.device_id join thresholds t on t.sensor_type=d.sensor_type " +
        "where r.id > $($r.EnSonId) and (r.value < t.min_value or r.value > t.max_value)")
    $alarm = $r.Sonra.Alarms - $r.Once.Alarms
    Kontrol "E3" "eşik dışı yeni okuma var (test anlamlı)" "> 0" $disi ($disi -gt 0)
    Kontrol "E3" "yeni alarm sayısı = eşik dışı yeni okuma sayısı" $disi $alarm ($alarm -eq $disi)
    $sayac = $r.SSonra["alarm"] - $r.SOnce["alarm"]
    Kontrol "E3" "servis logu: alarm artışı" $alarm $sayac ($sayac -eq $alarm)
    $coklu = DbSayi "select count(*) from (select reading_id from alarms group by reading_id having count(*) > 1) x"
    Kontrol "E3" "bir okumaya birden fazla alarm yok" 0 $coklu ($coklu -eq 0)
    Mukerrer-Kaydi-Kontrol "E3" $r.Once $r.Sonra $r.Ozet.duplicateSent 0
    Yaz "  son 3 alarm:"
    Db "select r.device_id || '  ' || a.message from alarms a join readings r on r.id=a.reading_id order by a.id desc limit 3" | ForEach-Object { Yaz "    $_" }
    Ortak-Kontroller "E3" $r.Sonra
}

function Test-E4 {
    Baslik "E4: çökme testi (işlem sürerken işleme servisi sert öldürülür)"
    $c = Ana-Servis
    [void](Bekle { (Lag $ANA_GRUP $ANA_KONU) -eq 0 } 120 "başlangıçta LAG 0" 2)
    $once = Sayimlar
    $bas = Yeni-Sayac $c
    $sim = Baslat-Simulator @("--count=2000", "--rate=200") "e4-simulator.json"
    $artti = Bekle { $s = Son-Sayac $c; $s -and ($s["kaydedilen"] -ge $bas["kaydedilen"] + 200) } 60 "logda kaydedilen sayısının artması"
    $son = Son-Sayac $c
    $simCalisiyor = -not $sim.Surec.HasExited
    # Yalnızca komut satırında processing-service jar'ı olan VE bu betiğin başlattığı java süreci öldürülür
    $hedef = @(Surecler 'processing-service-[^\\/" ]*\.jar' | Where-Object { $_.ProcessId -eq $c.Surec.Id })
    if ($hedef.Count -ne 1) { throw "Öldürülecek işleme servisi süreci bulunamadı (PID $($c.Surec.Id))" }
    Stop-Process -Id $hedef[0].ProcessId -Force
    [void]$c.Surec.WaitForExit(10000)
    $script:anaServis = $null
    $olumdeSatir = DbSayi "select count(*) from readings"
    Yaz ("  işleme servisi ÖLDÜRÜLDÜ (PID {0}). Logdaki son kaydedilen={1} (servis başladığından beri toplam); veritabanında şu an readings={2}" -f $hedef[0].ProcessId, $son["kaydedilen"], $olumdeSatir)
    Kontrol "E4" "öldürüldüğünde simülatör hâlâ çalışıyordu ve işlem sürüyordu" "evet" $(if ($simCalisiyor -and $artti) { "evet" } else { "hayır" }) ($simCalisiyor -and $artti)
    $ozet = Bitir-Simulator $sim
    Yaz "  servis kapalıyken biriken mesaj (LAG): $(Lag $ANA_GRUP $ANA_KONU)"
    Yaz "  işleme servisi yeniden başlatılıyor ..."
    $yeni = Ana-Servis "e4-yeniden-baslatma.log"
    Hat-Durulsun ($once.Readings + $ozet.uniqueSent) 180
    $s = Yeni-Sayac $yeni
    $sonra = Sayimlar
    Tablo $once $sonra
    Yaz ("  yeniden başlatılan servis: alınan={0} kaydedilen={1} mükerrer={2}" -f $s["alınan"], $s["kaydedilen"], $s["mükerrer"])
    $fark = $sonra.Readings - $once.Readings
    Kontrol "E4" "readings artışı = simülatörün benzersiz sayısı (kayıp yok)" $ozet.uniqueSent $fark ($fark -eq $ozet.uniqueSent)
    $toplam = $olumdeSatir + $s["kaydedilen"]
    Kontrol "E4" "ölümdeki satır + yeniden başlatmada kaydedilen = son satır" $sonra.Readings $toplam ($toplam -eq $sonra.Readings)
    if ($s["mükerrer"] -gt 0) {
        Yaz ("  BİLGİ: yeniden başlatmada mükerrer={0}. Bu mesajlar veritabanına yazılmış (COMMIT) ama offset'i kaydedilmeden servis öldürülmüştü;" -f $s["mükerrer"]) "Yellow"
        Yaz "         yeniden okundular ve UNIQUE(event_id) ikinci kez eklemedi. Beklenen davranıştır, kayıp ya da çift satır yoktur." "Yellow"
    } else {
        Yaz "  BİLGİ: yeniden başlatmada mükerrer=0. Bu çalıştırmada 'COMMIT yapıldı, offset kaydedilmedi' anı denk gelmedi." "Yellow"
    }
    # Simülatör mükerrer göndermedi: engellenenlerin hepsi yeniden okuma olmalı
    Mukerrer-Kaydi-Kontrol "E4" $once $sonra 0 $s["mükerrer"]
    Ortak-Kontroller "E4" $sonra
}

function Test-E5 {
    Baslik "E5: veritabanı kesintisi (postgres simülatörden önce durdurulur)"
    $c = Ana-Servis
    [void](Bekle { (Lag $ANA_GRUP $ANA_KONU) -eq 0 } 120 "başlangıçta LAG 0" 2)
    $once = Sayimlar
    $oncekiDeneme = @(Log-Satirlari $c | Where-Object { $_.Contains("yeniden denenecek") }).Count
    Yaz "  docker compose stop postgres (-v yok; veri silinmez)"
    $script:postgresDurduruldu = $true
    $kod = Compose @("stop", "postgres")
    Kontrol "E5" "docker compose stop çıkış kodu" 0 $kod ($kod -eq 0)
    $durum = ([string](docker inspect -f "{{.State.Running}}" iot-postgres 2>$null)).Trim()
    Kontrol "E5" "postgres durduruldu" "Running=false" "Running=$durum" ($durum -eq "false")
    if ($durum -ne "false") { throw "postgres durmadı; test kesildi, simülatör çalıştırılmadı" }
    $sim = Baslat-Simulator @("--count=200", "--rate=50") "e5-simulator.json"
    $goruldu = Bekle { @(Log-Satirlari $c | Where-Object { $_.Contains("yeniden denenecek") }).Count -ge $oncekiDeneme + 4 } 90 "logda 'yeniden denenecek' satırları"
    $ozet = Bitir-Simulator $sim
    $kapaliykenLag = Lag $ANA_GRUP $ANA_KONU
    Yaz "  veritabanı kapalıyken servis logundaki yeniden deneme satırları:"
    $satirlar = @(Log-Satirlari $c | Where-Object { $_.Contains("yeniden denenecek") } | Select-Object -Skip $oncekiDeneme)
    foreach ($x in $satirlar) { Yaz ("    " + $x.Substring(0, [Math]::Min(170, $x.Length))) "DarkYellow" }
    $sureler = @($satirlar | ForEach-Object { $m = [regex]::Match($_, '(\d+) ms sonra'); if ($m.Success) { [int]$m.Groups[1].Value } })
    $artan = ($sureler.Count -ge 3 -and $sureler[1] -gt $sureler[0] -and $sureler[2] -gt $sureler[1])
    Kontrol "E5" "logda yeniden deneme satırları, bekleme süresi artıyor" "1000, 2000, 4000 ... ms" (($sureler -join ", ") + " ms") ($goruldu -and $artan)
    Kontrol "E5" "kapalıyken offset ilerlemedi (LAG > 0)" "> 0" $kapaliykenLag ($kapaliykenLag -gt 0)
    Kontrol "E5" "servis kapanmadı" "çalışıyor" $(if ($c.Surec.HasExited) { "kapandı" } else { "çalışıyor" }) (-not $c.Surec.HasExited)
    $kod = Compose @("start", "postgres")
    Kontrol "E5" "docker compose start çıkış kodu" 0 $kod ($kod -eq 0)
    [void](Bekle { Saglikli "iot-postgres" } 60 "postgres sağlıklı")
    $script:postgresDurduruldu = $false
    Hat-Durulsun ($once.Readings + $ozet.uniqueSent) 150
    $sonra = Sayimlar
    Tablo $once $sonra
    $fark = $sonra.Readings - $once.Readings
    Kontrol "E5" "readings artışı = simülatörün benzersiz sayısı (kayıp yok)" $ozet.uniqueSent $fark ($fark -eq $ozet.uniqueSent)
    Ortak-Kontroller "E5" $sonra
}

function Test-E6 {
    Baslik "E6: bozuk mesaj (ayrı konu ve grup; rejected_messages'a 1 satır)"
    $ortamOnce = "KAFKA_TOPIC=" + $env:KAFKA_TOPIC + "; PROCESSING_GROUP_ID=" + $env:PROCESSING_GROUP_ID
    docker exec iot-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --if-not-exists --topic $BOZUK_KONU --partitions 1 --replication-factor 1 2>$null | Out-Null
    $offset = (Konu-Konumlari $BOZUK_KONU "latest")[0]
    $readingsOnce = DbSayi "select count(*) from readings"
    $retOnce = DbSayi "select count(*) from rejected_messages"
    $konudaOnce = DbSayi "select count(*) from rejected_messages where topic='$BOZUK_KONU'"
    Kontrol "E6" "bu konu için tabloda önceden satır yok ($BOZUK_KONU)" 0 $konudaOnce ($konudaOnce -eq 0)
    docker exec iot-kafka sh -c "echo 'sensor-001|{bozuk json' | /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic $BOZUK_KONU --property parse.key=true --property 'key.separator=|'" 2>$null | Out-Null
    Yaz "  '$BOZUK_KONU' konusuna bozuk mesaj gönderildi (offset $offset)"
    $c = Baslat-Isleme "e6-bozuk-mesaj.log" $BOZUK_KONU $BOZUK_GRUP
    [void](Bekle { Log-Iceriyor $c "Mesaj reddedildi" } 120 "logda ret satırı")
    [void](Bekle { (Lag $BOZUK_GRUP $BOZUK_KONU) -eq 0 } 60 "test grubunda LAG 0" 2)
    $s = Yeni-Sayac $c
    $lag = Lag $BOZUK_GRUP $BOZUK_KONU
    Durdur $c
    Log-Satirlari $c | Where-Object { $_.Contains("Mesaj reddedildi") } | ForEach-Object { Yaz ("    " + $_.Substring(0, [Math]::Min(230, $_.Length))) "DarkYellow" }
    $retSonra = DbSayi "select count(*) from rejected_messages"
    $readingsSonra = DbSayi "select count(*) from readings"
    Yaz ("  {0,-28} {1,10} {2,10}" -f "sayı", "önce", "sonra")
    Yaz ("  {0,-28} {1,10} {2,10}" -f "rejected_messages", $retOnce, $retSonra)
    Yaz ("  {0,-28} {1,10} {2,10}" -f "readings", $readingsOnce, $readingsSonra)
    $satir = @(Db "select left(reason,60) || ' | govde=' || left(payload,30) from rejected_messages where topic='$BOZUK_KONU' and kafka_partition=0 and kafka_offset=$offset")
    Kontrol "E6" "rejected_messages artışı" 1 ($retSonra - $retOnce) (($retSonra - $retOnce) -eq 1)
    Kontrol "E6" "bu mesajın satırı (konu, offset) tabloda" "var" $(if ($satir.Count -eq 1 -and $satir[0]) { $satir[0] } else { "yok" }) ($satir.Count -eq 1 -and [bool]$satir[0])
    Kontrol "E6" "servis logu: reddedilen sayacı" 1 $s["reddedilen"] ($s["reddedilen"] -eq 1)
    Kontrol "E6" "offset ilerledi (test grubunda LAG 0)" 0 $lag ($lag -eq 0)
    Kontrol "E6" "readings değişmedi" $readingsOnce $readingsSonra ($readingsSonra -eq $readingsOnce)
    $ortamSonra = "KAFKA_TOPIC=" + $env:KAFKA_TOPIC + "; PROCESSING_GROUP_ID=" + $env:PROCESSING_GROUP_ID
    Kontrol "E6" "oturumunuzun ortam değişkenleri değişmedi" $ortamOnce $ortamSonra ($ortamOnce -eq $ortamSonra)
}

function Akilli-Ev-Durumu {
    $adlar = @(docker ps -a --filter "name=akilli-ev" --format "{{.Names}}" 2>$null | Sort-Object)
    return (@($adlar | ForEach-Object { docker inspect -f "{{.Name}} {{.Id}} {{.State.StartedAt}}" $_ 2>$null }) -join "; ")
}

function Test-E7 {
    Baslik "E7: offset kalıcılığı (docker compose down, -v OLMADAN, sonra up -d)"
    $c = Ana-Servis
    [void](Bekle { (Lag $ANA_GRUP $ANA_KONU) -eq 0 } 120 "başlangıçta LAG 0" 2)
    Durdur $c
    $script:anaServis = $null
    $once = Sayimlar
    $offsetOnce = Kayitli-Offsetler
    $akilliOnce = Akilli-Ev-Durumu
    # Çalışan compose projesinin diskleri (iot-platform; ayrı projede denenirken o projeninkiler)
    $projeAdi = ("$(docker compose config --format json 2>$null)" | ConvertFrom-Json).name
    $volOnce = @(docker volume ls --format "{{.Name}}" | Where-Object { $_ -like "$($projeAdi)_*" } | Sort-Object) -join ", "
    Yaz "  kayıtlı offset'ler (bölüm:offset): $offsetOnce"
    Yaz "  docker compose down   (-v YOK: volume'ler korunur)"
    $script:composeKapali = $true
    $kod = Compose @("down")
    Kontrol "E7" "docker compose down çıkış kodu" 0 $kod ($kod -eq 0)
    $kalan = @(docker ps -a --format "{{.Names}}" | Where-Object { $_ -like "iot-*" }).Count
    Kontrol "E7" "iot-platform kapsayıcıları kaldırıldı" 0 $kalan ($kalan -eq 0)
    if ($kalan -ne 0) { throw "kapsayıcılar kaldırılmadı; test kesildi" }
    $kod = Compose (@("up", "-d") + @("mosquitto", "kafka", "kafka-init", "postgres", "db-roles", "flyway"))
    Kontrol "E7" "docker compose up -d çıkış kodu" 0 $kod ($kod -eq 0)
    $hazir = Bekle { (Saglikli "iot-postgres") -and (Saglikli "iot-kafka") -and (Saglikli "iot-mosquitto") } 180 "kapsayıcıların sağlıklı olması" 3
    $script:composeKapali = -not $hazir
    Kontrol "E7" "yığın yeniden ayakta ve sağlıklı" "evet" $(if ($hazir) { "evet" } else { "hayır" }) $hazir
    $yeni = Ana-Servis "e7-down-up-sonrasi.log"
    Start-Sleep -Seconds 5
    $s = Yeni-Sayac $yeni
    $sonra = Sayimlar
    $offsetSonra = Kayitli-Offsetler
    Tablo $once $sonra
    Yaz "  kayıtlı offset'ler sonra: $offsetSonra"
    $volSonra = @(docker volume ls --format "{{.Name}}" | Where-Object { $_ -like "$($projeAdi)_*" } | Sort-Object) -join ", "
    Kontrol "E7" "volume'ler yerinde" $volOnce $volSonra ($volOnce -eq $volSonra -and $volSonra -ne "")
    Kontrol "E7" "kayıtlı offset'ler aynı" $offsetOnce $offsetSonra ($offsetOnce -eq $offsetSonra -and $offsetSonra -ne "")
    Kontrol "E7" "servis logu: yeniden açılışta hiçbir mesaj tekrar işlenmedi (alınan)" 0 $s["alınan"] ($s["alınan"] -eq 0)
    Kontrol "E7" "readings değişmedi" $once.Readings $sonra.Readings ($once.Readings -eq $sonra.Readings)
    $akilliSonra = Akilli-Ev-Durumu
    Kontrol "E7" "akilli-ev kapsayıcılarına dokunulmadı (kimlik ve başlama zamanı aynı)" "aynı" $(if ($akilliOnce -eq $akilliSonra) { "aynı" } else { "farklı" }) ($akilliOnce -eq $akilliSonra)
    # Yeniden açılan yığında akış yine uçtan uca çalışıyor mu (alım servisi kendiliğinden yeniden bağlanmalı)
    $alim = @(Surecler 'ingestion-service-[^\\/" ]*\.jar')
    $baglandi = $false
    if ($alim.Count -gt 0) {
        $baglandi = Bekle { [bool](Get-NetTCPConnection -OwningProcess $alim[0].ProcessId -RemotePort ([int]$script:mqttPort) -State Established -ErrorAction SilentlyContinue) } 90 "alım servisinin yeniden bağlanması" 3
    }
    Kontrol "E7" "alım servisi broker'a yeniden bağlandı" "evet" $(if ($baglandi) { "evet" } else { "hayır" }) $baglandi
    Start-Sleep -Seconds 5
    $portHazir = Broker-Hazir-Bekle 60
    Kontrol "E7" "broker host portu bağlantı kabul ediyor (simülatörden önce)" "evet" $(if ($portHazir) { "evet" } else { "hayır" }) $portHazir
    if (-not $portHazir) { throw "broker portu açılmadı; simülatör çalıştırılmadı" }
    $sim = Baslat-Simulator @("--count=10", "--rate=5") "e7-simulator.json" -Tani
    $ozet = Bitir-Simulator $sim
    Hat-Durulsun ($sonra.Readings + $ozet.uniqueSent)
    $son = Sayimlar
    $fark = $son.Readings - $sonra.Readings
    Kontrol "E7" "yeniden açılıştan sonra uçtan uca akış çalışıyor" $ozet.uniqueSent $fark ($fark -eq $ozet.uniqueSent)
    Ortak-Kontroller "E7" $son
}

# ------------------------------------------------------------------ ana akış
$testAdlari = [ordered]@{
    "E0" = "V5 göçü ve birim testler"; "E1" = "uçtan uca akış"; "E2" = "mükerrer mesaj"; "E3" = "eşik aşımı ve alarm"
    "E4" = "çökme (sert öldürme)"; "E5" = "veritabanı kesintisi"; "E6" = "bozuk mesaj"; "E7" = "offset kalıcılığı (down/up)"
}
$cikisKodu = 0

# -Testler: "E5,E7" (powershell -File ile tek metin gelir) ya da E5,E7 (dizi) kabul edilir
$secilen = @($testAdlari.Keys)
if ($Testler) {
    $istenen = @($Testler | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim().ToUpperInvariant() } | Where-Object { $_ })
    $bilinmeyen = @($istenen | Where-Object { @($testAdlari.Keys) -notcontains $_ })
    if ($bilinmeyen.Count -gt 0 -or $istenen.Count -eq 0) {
        Write-Host ("Bilinmeyen test: " + ($bilinmeyen -join ", ") + ". Geçerli olanlar: " + (@($testAdlari.Keys) -join ", ")) -ForegroundColor Red
        exit 2
    }
    $secilen = @($testAdlari.Keys | Where-Object { $istenen -contains $_ })
    if ($secilen.Count -lt $testAdlari.Count) { $logKlasoru = Join-Path $logKlasoru ($secilen -join "-") }
}
$script:secilen = $secilen
$script:composeDenemesi = ($secilen -contains "E5" -or $secilen -contains "E7")

Push-Location $kok
try {
    $hazirlik = $true
    try { On-Kontrol }
    catch {
        Yaz ""
        Yaz ("DURDU: " + $_.Exception.Message) "Red"
        $cikisKodu = 2
        $hazirlik = $false
    }
    if ($hazirlik -and $SadeceOnKontrol) {
        $s = Sayimlar
        Yaz ""
        Yaz "  şu anki sayılar:"
        Tablo $s $s
        Yaz "  kayıtlı offset'ler (bölüm:offset): $(Kayitli-Offsetler)"
        Yaz ""
        Yaz "Ön kontrol tamam. Hiçbir şey başlatılmadı, durdurulmadı ya da gönderilmedi." "Green"
    }
    elseif ($hazirlik) {

    $calistirilmayan = @()
    foreach ($ad in $secilen) {
        if ($IlkKalandaDur -and @($script:sonuclar | Where-Object { -not $_.Gecti }).Count -gt 0) {
            $calistirilmayan += $ad
            Yaz "$ad ÇALIŞTIRILMADI: önceki bir test KALDI (-IlkKalandaDur)" "Yellow"
            continue
        }
        try { & "Test-$ad" }
        catch {
            Kontrol $ad "test beklenmeyen hatayla kesildi" "hatasız" $_.Exception.Message $false
            if ($script:composeKapali) {
                [void](Compose (@("up", "-d") + @("mosquitto", "kafka", "kafka-init", "postgres", "db-roles", "flyway")))
                $script:composeKapali = $false
            }
            if ($script:postgresDurduruldu) {
                [void](Compose @("start", "postgres"))
                [void](Bekle { Saglikli "iot-postgres" } 60 "postgres sağlıklı")
                $script:postgresDurduruldu = $false
            }
        }
        Test-Sonucu $ad
    }

    Baslik "Gizlilik: veritabanı parolası loglarda ve çıktıda geçiyor mu"
    $sizinti = 0
    foreach ($dosya in Get-ChildItem -LiteralPath $logKlasoru -File) {
        if (Select-String -LiteralPath $dosya.FullName -SimpleMatch -Pattern $script:gizliler -Quiet) { $sizinti++ }
    }
    if (@($script:cikti | Where-Object { $satir = $_; @($script:gizliler | Where-Object { $satir.Contains($_) }).Count -gt 0 }).Count -gt 0) { $sizinti++ }
    Kontrol "Gizlilik" "parola geçen log/çıktı sayısı" 0 $sizinti ($sizinti -eq 0)

    Baslik "ÖZET"
    if ($secilen.Count -lt $testAdlari.Count) { Yaz ("  yalnızca seçilen testler çalıştırıldı: " + ($secilen -join ", ")) "Yellow" }
    Yaz ("  {0,-9} {1,-32} {2,9}  {3}" -f "test", "ne gösterir", "kontrol", "sonuç")
    foreach ($ad in @($secilen) + @("Gizlilik")) {
        $kendi = @($script:sonuclar | Where-Object { $_.Test -eq $ad })
        $gecen = @($kendi | Where-Object { $_.Gecti }).Count
        $durum = "KALDI"; $renk = "Red"
        if ($calistirilmayan -contains $ad) { $durum = "ÇALIŞTIRILMADI"; $renk = "Yellow"; $cikisKodu = 1 }
        elseif ($kendi.Count -gt 0 -and $gecen -eq $kendi.Count) { $durum = "GEÇTİ"; $renk = "Green" }
        else { $cikisKodu = 1 }
        $aciklama = $testAdlari[$ad]
        if (-not $aciklama) { $aciklama = "parola sızıntısı yok" }
        Yaz ("  {0,-9} {1,-32} {2,9}  {3}" -f $ad, $aciklama, "$gecen/$($kendi.Count)", $durum) $renk
    }
    $kalanlar = @($script:sonuclar | Where-Object { -not $_.Gecti })
    foreach ($k in $kalanlar) { Yaz "  kaldı: $($k.Test) - $($k.Ad)" "Red" }
    Yaz ""
    Yaz "E8 (elle): .\scripts\run-processing.ps1 çalıştırın, sayaç satırını görün, Ctrl+C ile durdurun; 'SONUÇ: TEMİZ KAPANIŞ' beklenir."
    }
}
finally {
    foreach ($c in $script:cocuklar) { Durdur $c }
    if ($script:composeKapali) {
        Write-Host "Yığın kapalı kalmasın diye: docker compose up -d" -ForegroundColor Yellow
        [void](Compose (@("up", "-d") + @("mosquitto", "kafka", "kafka-init", "postgres", "db-roles", "flyway")))
    }
    if ($script:postgresDurduruldu) {
        Write-Host "Postgres durdurulmuş kalmasın diye: docker compose start postgres" -ForegroundColor Yellow
        [void](Compose @("start", "postgres"))
    }
    if (-not $SadeceOnKontrol -and (Test-Path -LiteralPath $logKlasoru) -and $script:sonuclar.Count -gt 0) {
        $script:cikti | Set-Content -LiteralPath (Yeni-Sonuc-Yolu $logKlasoru) -Encoding UTF8
    }
    Pop-Location
}
exit $cikisKodu
