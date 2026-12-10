<#
.SYNOPSIS
  U7 ön testleri: T-A kayıpsızlık, T-B mükerrer, T-C baştan okuma, T-D1 gecikmeli/araya karışmış mükerrer,
  T-D2 eşzamanlı mükerrer. Her testte beklenen, gerçek ve GEÇTİ/KALDI yazar.

.DESCRIPTION
  Veri SİLMEZ (down -v, DROP, DELETE, TRUNCATE yok). Gerçek veritabanına eklediği okuma: T-A 1000, T-B 300, T-D1 10.
  T-C satır eklemez (yeni bir "iot-processing-tekrar-<sayı>" tüketici grubu oluşturur). T-D2 gerçek veritabanına
  dokunmaz: yalnızca ayrı "iotdb_test" veritabanında çalışır; bu veritabanı yoksa test ÇALIŞTIRILMAZ ve geçmiş
  SAYILMAZ (betik veritabanı oluşturmaz).

  Ön koşullar: yığın açık, işleme servisi ve simülatör KAPALI, JAVA_HOME tanımlı, jar'lar güncel. T-A, T-B ve T-D1 için
  ALIM SERVİSİ sizin terminalinizde açık olmalı (T-C ve T-D2 için gerekmez).

  Sonuçlar docs\test-results\u7-loglar\v9-sonrasi\sonuc.txt (seçmeli çalıştırmada alt klasöre) yazılır; var olan
  sonuç dosyasının üzerine yazılmaz (sonuc-2.txt, ...). Parola ekrana, loga ve
  komut satırına yazılmaz; MQTT_USERNAME / MQTT_PASSWORD tanımlanmaz.

  Not: Dosya BOM'lu UTF-8'dir (Windows PowerShell 5.1 için).

.PARAMETER SadeceOnKontrol
  Yalnızca ön koşulları ve şu anki sayıları gösterir.

.PARAMETER Testler
  Yalnızca verilen testler: TA, TB, TC, TD1, TD2 (T-A biçimi de olur). Örn. -Testler TA,TB

.PARAMETER IlkKalandaDur
  Bir test KALDI olursa sonraki testler çalıştırılmaz (özette ÇALIŞTIRILMADI görünür). Gözetimsiz çalıştırma için.

.EXAMPLE
  .\scripts\u7-on-testler.ps1 -Testler TA,TB,TC,TD1
#>
param([switch]$SadeceOnKontrol, [string[]]$Testler, [switch]$IlkKalandaDur)

# Ortak işlevler (yazdırma, veritabanı/Kafka sayımları, süreçler, ön kontrol): kanit-ortak.ps1
. (Join-Path $PSScriptRoot "kanit-ortak.ps1")
. (Join-Path $PSScriptRoot "ortak.ps1")
# U9 (TLS) sonrası sonuçlar ayrı klasöre: u7-loglar altındaki eski dosyalar U7'nin kanıtıdır, üzerine yazılmaz
$logKlasoru = Join-Path $kok "docs\test-results\u7-loglar\v9-sonrasi"
$TEST_VERITABANI = "iotdb_test"
$script:calistirilmayan = New-Object System.Collections.Generic.List[string]

# ------------------------------------------------------------------ yardımcılar (U7)
function Kafka-Toplam-Konum {
    $bas = Konu-Konumlari $ANA_KONU "earliest"
    $son = Konu-Konumlari $ANA_KONU "latest"
    $toplam = [int64]0
    foreach ($b in $son.Keys) { $toplam += $son[$b] - $bas[$b] }
    return $toplam
}

# Mesajı broker'a, mosquitto kapsayıcısının içinden mosquitto_pub ile gönderir (QoS 1). Gövde base64 ile taşınır:
# PowerShell 5.1 yerel programlara tırnak içeren argümanları bozarak geçirir.
function Mqtt-Yayinla([string]$konu, [string]$govde) {
    # TLS ve simülatör kimliği; parola yalnızca docker sürecine verilir, komut satırına yazılmaz
    $b64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($govde))
    $kabuk = 'echo "$1" | base64 -d | mosquitto_pub -h localhost -p 8883 --cafile /mosquitto/certs/ca.crt -u simulator -P "$P" -q 1 -t "$2" -s'
    $kod = Calistir "docker" @("exec", "-e", "P", "iot-mosquitto", "sh", "-c", $kabuk, "sh", $b64, $konu) @{ P = $script:simParola } -Sessiz
    if ($kod -ne 0) { throw "mosquitto_pub başarısız ($konu, çıkış $kod)" }
}

function Yeni-Mesaj([string]$ad, [string]$cihaz, [string]$tip, [string]$birim, [double]$deger) {
    $id = [guid]::NewGuid().ToString()
    $zaman = [DateTime]::UtcNow.ToString("yyyy-MM-dd'T'HH:mm:ss.fff'Z'", [Globalization.CultureInfo]::InvariantCulture)
    $json = '{"eventId":"' + $id + '","deviceId":"' + $cihaz + '","sensorType":"' + $tip + '","value":' +
        $deger.ToString([Globalization.CultureInfo]::InvariantCulture) + ',"unit":"' + $birim + '","timestamp":"' + $zaman + '"}'
    return [pscustomobject]@{ Ad = $ad; Id = $id; Cihaz = $cihaz; Tip = $tip; Json = $json }
}

function Gonder($mesajlar, [string[]]$sira, [int64]$beklenenKonum) {
    foreach ($ad in $sira) {
        $m = $mesajlar[$ad.TrimEnd("*")]
        $etiket = "ilk"
        if ($ad.EndsWith("*")) { $etiket = "MÜKERRER" }
        Yaz ("    {0,-3} {1,-10} {2,-12} {3}" -f $m.Ad, $m.Cihaz, $m.Tip, $etiket)
        Mqtt-Yayinla "sensors/$($m.Cihaz)/$($m.Tip)" $m.Json
        Start-Sleep -Milliseconds 300
    }
    [void](Bekle { (Kafka-Toplam-Konum) -ge $beklenenKonum } 60 "mesajların Kafka'ya ulaşması" 2)
    [void](Bekle { (Lag $ANA_GRUP $ANA_KONU) -eq 0 } 60 "LAG 0" 2)
}

# ------------------------------------------------------------------ testler
function Test-TA {
    Baslik "T-A: kayıpsızlık (1000 benzersiz mesaj -> 1000 satır)"
    $r = Akis-Testi "TA" @("--count=1000", "--rate=200") "ta-simulator.json"
    $alarm = $r.Sonra.Alarms - $r.Once.Alarms
    Kontrol "TA" "anomali yok: yeni alarm oluşmadı" 0 $alarm ($alarm -eq 0)
    Ortak-Kontroller "TA" $r.Sonra
}

function Test-TB {
    Baslik "T-B: mükerrer oranı 0,3 (satır = benzersiz sayı, sayaç = mükerrer sayı)"
    $r = Akis-Testi "TB" @("--count=300", "--rate=100", "--duplicate-rate=0.3") "tb-simulator.json"
    $mukerrer = $r.SSonra["mükerrer"] - $r.SOnce["mükerrer"]
    Kontrol "TB" "simülatör mükerrer gönderdi (test anlamlı)" "> 0" $r.Ozet.duplicateSent ($r.Ozet.duplicateSent -gt 0)
    Kontrol "TB" "servis mükerrer sayacı = gönderilen mükerrer" $r.Ozet.duplicateSent $mukerrer ($mukerrer -eq $r.Ozet.duplicateSent)
    Mukerrer-Kaydi-Kontrol "TB" $r.Once $r.Sonra $r.Ozet.duplicateSent 0
    $kafkaFark = $r.Sonra.KafkaMesaj - $r.Once.KafkaMesaj
    Kontrol "TB" "mükerrerler Kafka'ya da gitti (mesaj artışı = toplam gönderilen)" $r.Ozet.totalSent $kafkaFark ($kafkaFark -eq $r.Ozet.totalSent)
    Ortak-Kontroller "TB" $r.Sonra
}

function Test-TC {
    Baslik "T-C: konunun tamamı yeni bir grupla baştan okunur (offset kaydedilmemiş gibi yeniden işleme)"
    if ($null -ne $script:anaServis) { Durdur $script:anaServis; $script:anaServis = $null }
    [void](Bekle { (Lag $ANA_GRUP $ANA_KONU) -eq 0 } 60 "başlangıçta LAG 0" 2)
    $once = Sayimlar
    $offsetOnce = Kayitli-Offsetler
    $toplam = Kafka-Toplam-Konum
    $grup = "iot-processing-tekrar-" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    Yaz "  Kafka'da $toplam mesaj; yeni grup: $grup (iot-processing grubuna dokunulmaz)"
    $c = Baslat-Isleme "tc-bastan-okuma.log" $ANA_KONU $grup
    [void](Bekle { $s = Son-Sayac $c; $s -and ($s["alınan"] -ge $toplam) } 300 "tüm mesajların yeniden işlenmesi" 2)
    $s = Yeni-Sayac $c
    $grupLag = Lag $grup $ANA_KONU
    Durdur $c
    $sonra = Sayimlar
    $offsetSonra = Kayitli-Offsetler
    Tablo $once $sonra
    Yaz ("  yeniden okuyan servis: alınan={0} kaydedilen={1} mükerrer={2} reddedilen={3} reddedilen_zaten_kayıtlı={4}" -f
        $s["alınan"], $s["kaydedilen"], $s["mükerrer"], $s["reddedilen"], $s["reddedilen_zaten_kayıtlı"])
    Kontrol "TC" "tüm mesajlar yeniden okundu (alınan = Kafka'daki mesaj)" $toplam $s["alınan"] ($s["alınan"] -eq $toplam)
    Kontrol "TC" "yeni satır eklenmedi (kaydedilen)" 0 $s["kaydedilen"] ($s["kaydedilen"] -eq 0)
    Kontrol "TC" "hepsi mükerrer sayıldı" $toplam $s["mükerrer"] ($s["mükerrer"] -eq $toplam)
    Kontrol "TC" "yeni grupta LAG 0" 0 $grupLag ($grupLag -eq 0)
    Kontrol "TC" "readings değişmedi" $once.Readings $sonra.Readings ($sonra.Readings -eq $once.Readings)
    Kontrol "TC" "alarms değişmedi (mükerrer alarm üretmez)" $once.Alarms $sonra.Alarms ($sonra.Alarms -eq $once.Alarms)
    Kontrol "TC" "rejected_messages değişmedi" $once.Rejected $sonra.Rejected ($sonra.Rejected -eq $once.Rejected)
    Kontrol "TC" "iot-processing kayıtlı offset'leri aynı" $offsetOnce $offsetSonra ($offsetOnce -eq $offsetSonra)
    Kontrol "TC" "duplicate_events: TEKRAR_GONDERIM değişmedi (yeniden okuma tekrar gönderim sayılmaz)" $once.DupTekrar $sonra.DupTekrar ($sonra.DupTekrar -eq $once.DupTekrar)
    $bas = Konu-Konumlari $ANA_KONU "earliest"
    if (@($bas.Values | Where-Object { $_ -gt 0 }).Count -eq 0) {
        $konum = DbSayi "select count(*) from duplicate_events where topic='$ANA_KONU'"
        Kontrol "TC" "duplicate_events: her Kafka konumu için tek kayıt" $toplam $konum ($konum -eq $toplam)
    } else {
        Yaz "  not: Kafka saklama süresi eski mesajları sildiği için konum sayısı eşitliği aranmadı." "Yellow"
    }
    Ortak-Kontroller "TC" $sonra
}

function Test-TD1 {
    Baslik "T-D1: araya karışmış ve gecikmeli mükerrer (elle sıralı MQTT mesajları)"
    $c = Ana-Servis "td1-once.log"
    [void](Bekle { (Lag $ANA_GRUP $ANA_KONU) -eq 0 } 120 "başlangıçta LAG 0" 2)
    $mesajlar = @{}
    foreach ($m in @(
            (Yeni-Mesaj "A" "sensor-001" "TEMPERATURE" "C" 75), (Yeni-Mesaj "B" "sensor-002" "HUMIDITY" "%" 55),
            (Yeni-Mesaj "C" "sensor-003" "VIBRATION" "mm/s" 2), (Yeni-Mesaj "D" "sensor-004" "TEMPERATURE" "C" 22),
            (Yeni-Mesaj "E" "sensor-005" "HUMIDITY" "%" 60), (Yeni-Mesaj "F" "sensor-006" "VIBRATION" "mm/s" 1.5),
            (Yeni-Mesaj "G" "sensor-007" "TEMPERATURE" "C" 24), (Yeni-Mesaj "H" "sensor-008" "HUMIDITY" "%" 45),
            (Yeni-Mesaj "I" "sensor-009" "VIBRATION" "mm/s" 3), (Yeni-Mesaj "J" "sensor-010" "TEMPERATURE" "C" 18))) {
        $mesajlar[$m.Ad] = $m
    }
    $uyumsuz = @($mesajlar.Values | Where-Object {
            $kayitli = @(Db "select sensor_type from devices where device_id='$($_.Cihaz)'")[0]
            $kayitli -and $kayitli.Trim() -ne $_.Tip
        }).Count
    Kontrol "TD1" "mesajlardaki cihaz tipleri kayıtlı tiplerle uyumlu" 0 $uyumsuz ($uyumsuz -eq 0)
    $once = Sayimlar
    $konum = Kafka-Toplam-Konum
    $s0 = Yeni-Sayac $c

    Yaz "  1. bölüm (A ve B araya karışmış biçimde tekrar gelir):"
    Gonder $mesajlar @("A", "B", "C", "D", "A*", "E", "B*", "F") ($konum + 8)
    $s1 = Yeni-Sayac $c
    Durdur $c
    $script:anaServis = $null
    Yaz "  işleme servisi durduruldu; 60 sn bekleniyor (gecikme), sonra yeniden başlatılacak: bellek önbelleği sıfırlanır"
    $durdu = Get-Date
    Start-Sleep -Seconds 60
    $c2 = Ana-Servis "td1-sonra.log"
    $gecen = [int]((Get-Date) - $durdu).TotalSeconds
    $t0 = Yeni-Sayac $c2
    Yaz "  2. bölüm ($gecen sn sonra; C ve A gecikmeli olarak yeniden gelir):"
    Gonder $mesajlar @("G", "C*", "H", "A*", "I", "J") ($konum + 14)
    $t1 = Yeni-Sayac $c2
    $sonra = Sayimlar
    Tablo $once $sonra

    $idler = "'" + (($mesajlar.Values | ForEach-Object { $_.Id }) -join "','") + "'"
    $satir = DbSayi "select count(*) from readings where event_id in ($idler)"
    $alarmA = DbSayi "select count(*) from alarms a join readings r on r.id=a.reading_id where r.event_id='$($mesajlar['A'].Id)'"
    $kafkaArtis = (Kafka-Toplam-Konum) - $konum
    $k1 = $s1["kaydedilen"] - $s0["kaydedilen"]; $m1 = $s1["mükerrer"] - $s0["mükerrer"]
    $k2 = $t1["kaydedilen"] - $t0["kaydedilen"]; $m2 = $t1["mükerrer"] - $t0["mükerrer"]
    Yaz "  servis sayaç farkı: 1. bölüm kaydedilen=$k1 mükerrer=$m1 ; 2. bölüm kaydedilen=$k2 mükerrer=$m2"
    Kontrol "TD1" "yayımlanan 14 mesajın hepsi Kafka'ya ulaştı" 14 $kafkaArtis ($kafkaArtis -eq 14)
    Kontrol "TD1" "10 farklı eventId için satır sayısı" 10 $satir ($satir -eq 10)
    Kontrol "TD1" "readings artışı" 10 ($sonra.Readings - $once.Readings) (($sonra.Readings - $once.Readings) -eq 10)
    Kontrol "TD1" "1. bölüm: kaydedilen 6, mükerrer 2" "6 / 2" "$k1 / $m1" ($k1 -eq 6 -and $m1 -eq 2)
    Kontrol "TD1" "2. bölüm (yeniden başlatma sonrası): kaydedilen 4, mükerrer 2" "4 / 2" "$k2 / $m2" ($k2 -eq 4 -and $m2 -eq 2)
    Kontrol "TD1" "3 kez gelen eşik dışı mesaj (A) için tek alarm" 1 $alarmA ($alarmA -eq 1)
    Mukerrer-Kaydi-Kontrol "TD1" $once $sonra 4 0
    Ortak-Kontroller "TD1" $sonra
}

function Test-TD2 {
    Baslik "T-D2: iki bağlantı aynı eventId'leri aynı anda yazar (gerçek PostgreSQL, ayrı '$TEST_VERITABANI')"
    $var = @(Db "select count(*) from pg_database where datname='$TEST_VERITABANI'")[0].ToString().Trim()
    if ($var -ne "1") {
        Yaz "  '$TEST_VERITABANI' veritabanı YOK: T-D2 ÇALIŞTIRILMADI (geçmiş sayılmaz). Betik veritabanı oluşturmaz." "Yellow"
        $script:calistirilmayan.Add("TD2")
        return
    }
    $surum = (docker exec iot-postgres psql -U $script:pgKullanici -d $TEST_VERITABANI -tAc "select coalesce(max(version::int),0) from flyway_schema_history where success" 2>$null)
    $surum = [int]("0$surum".Trim())   # çıktı yoksa 0
    Kontrol "TD2" "$TEST_VERITABANI şeması Flyway ile kurulu (V6)" ">= 6" $surum ($surum -ge 6)
    $gercekOnce = DbSayi "select count(*) from readings"

    $komut = '.\mvnw.cmd -B -pl processing-service -am test "-Dtest=PostgresEszamanlilikTest" "-Dsurefire.failIfNoSpecifiedTests=false"'
    Yaz "  komut: $komut"
    Yaz "  ortam (yalnızca bu Maven sürecine): U7_TEST_DB_NAME=$TEST_VERITABANI U7_TEST_DB_PORT=$($script:pgPort) U7_TEST_DB_USER U7_TEST_DB_PASSWORD (gösterilmez)"
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = "cmd.exe"
    $psi.Arguments = "/c $komut"
    $psi.WorkingDirectory = $kok
    $psi.UseShellExecute = $false
    $psi.CreateNoWindow = $true
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8
    $psi.EnvironmentVariables["U7_TEST_DB_NAME"] = $TEST_VERITABANI
    $psi.EnvironmentVariables["U7_TEST_DB_PORT"] = $script:pgPort
    $psi.EnvironmentVariables["U7_TEST_DB_USER"] = "iot_processing"
    $psi.EnvironmentVariables["U7_TEST_DB_PASSWORD"] = $script:islemeParola
    $psi.EnvironmentVariables["JAVA_TOOL_OPTIONS"] = "-Dstdout.encoding=UTF-8"   # test çıktısındaki Türkçe harfler
    $surec = [System.Diagnostics.Process]::Start($psi)
    $cikti = $surec.StandardOutput.ReadToEndAsync()
    $hata = $surec.StandardError.ReadToEndAsync()
    if (-not $surec.WaitForExit(600000)) { Stop-Process -Id $surec.Id -Force; throw "Maven 10 dakikada bitmedi" }
    $satirlar = $cikti.Result -split "`r?`n"
    Set-Content -LiteralPath (Join-Path $logKlasoru "td2-maven.log") -Value $satirlar -Encoding UTF8
    foreach ($x in $satirlar) {
        # yalnızca testin kendi çıktısı, sayıları, hata özetleri ve derleme sonucu (tamamı td2-maven.log'da)
        if ($x -cmatch "T-D2 \||Tests run:.*PostgresEszamanlilik|^\[ERROR\]\s+PostgresEszamanlilikTest\.|BUILD ") {
            Yaz ("    " + $x.Substring(0, [Math]::Min(220, $x.Length)))
        }
    }
    $ozet = [regex]::Match(($satirlar -join "`n"), 'Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)[^\n]*PostgresEszamanlilikTest')
    $calisan = 0; $kotu = 0; $atlanan = 0
    if ($ozet.Success) { $calisan = [int]$ozet.Groups[1].Value; $kotu = [int]$ozet.Groups[2].Value + [int]$ozet.Groups[3].Value; $atlanan = [int]$ozet.Groups[4].Value }
    Kontrol "TD2" "4 test çalıştı, atlanan yok (atlanan test geçmiş sayılmaz)" "4 test, 0 atlanan" "$calisan test, $atlanan atlanan" ($calisan -eq 4 -and $atlanan -eq 0)
    Kontrol "TD2" "başarısız/hatalı test yok, Maven çıkış kodu 0" "0 / 0" "$kotu / $($surec.ExitCode)" ($ozet.Success -and $kotu -eq 0 -and $surec.ExitCode -eq 0)
    $gercekSonra = DbSayi "select count(*) from readings"
    Kontrol "TD2" "gerçek veritabanı (iotdb) değişmedi" $gercekOnce $gercekSonra ($gercekOnce -eq $gercekSonra)
}

# ------------------------------------------------------------------ ana akış
$testAdlari = [ordered]@{
    "TA" = "kayıpsızlık"; "TB" = "mükerrer oranı"; "TC" = "baştan yeniden okuma"
    "TD1" = "gecikmeli, araya karışmış mükerrer"; "TD2" = "eşzamanlı mükerrer (iotdb_test)"
}
$cikisKodu = 0
$secilen = @($testAdlari.Keys)
if ($Testler) {
    $istenen = @($Testler | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim().Replace("-", "").ToUpperInvariant() } | Where-Object { $_ })
    $bilinmeyen = @($istenen | Where-Object { @($testAdlari.Keys) -notcontains $_ })
    if ($bilinmeyen.Count -gt 0 -or $istenen.Count -eq 0) {
        Write-Host ("Bilinmeyen test: " + ($bilinmeyen -join ", ") + ". Geçerli olanlar: " + (@($testAdlari.Keys) -join ", ")) -ForegroundColor Red
        exit 2
    }
    $secilen = @($testAdlari.Keys | Where-Object { $istenen -contains $_ })
    if ($secilen.Count -lt $testAdlari.Count) { $logKlasoru = Join-Path $logKlasoru ($secilen -join "-") }
}
$script:secilen = $secilen
$script:alimGerekli = ($secilen -contains "TA" -or $secilen -contains "TB" -or $secilen -contains "TD1")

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
        $var = @(Db "select count(*) from pg_database where datname='$TEST_VERITABANI'")[0].ToString().Trim()
        Yaz ("  T-D2 test veritabanı '$TEST_VERITABANI': " + $(if ($var -eq "1") { "var" } else { "YOK (T-D2 çalıştırılamaz)" }))
        Yaz ""
        Yaz "Ön kontrol tamam. Hiçbir şey başlatılmadı, durdurulmadı ya da gönderilmedi." "Green"
    }
    elseif ($hazirlik) {
        foreach ($ad in $secilen) {
            if ($IlkKalandaDur -and @($script:sonuclar | Where-Object { -not $_.Gecti }).Count -gt 0) {
                $script:calistirilmayan.Add($ad)
                Yaz "$ad ÇALIŞTIRILMADI: önceki bir test KALDI (-IlkKalandaDur)" "Yellow"
                continue
            }
            try { & "Test-$ad" }
            catch { Kontrol $ad "test beklenmeyen hatayla kesildi" "hatasız" $_.Exception.Message $false }
            if ($script:calistirilmayan -contains $ad) { Yaz "$ad SONUÇ: ÇALIŞTIRILMADI (geçmiş sayılmaz)" "Yellow" }
            else { Test-Sonucu $ad }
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
        Yaz ("  {0,-9} {1,-38} {2,9}  {3}" -f "test", "ne gösterir", "kontrol", "sonuç")
        foreach ($ad in @($secilen) + @("Gizlilik")) {
            $kendi = @($script:sonuclar | Where-Object { $_.Test -eq $ad })
            $gecen = @($kendi | Where-Object { $_.Gecti }).Count
            $durum = "KALDI"; $renk = "Red"
            if ($script:calistirilmayan -contains $ad) { $durum = "ÇALIŞTIRILMADI"; $renk = "Yellow"; $cikisKodu = 1 }
            elseif ($kendi.Count -gt 0 -and $gecen -eq $kendi.Count) { $durum = "GEÇTİ"; $renk = "Green" }
            else { $cikisKodu = 1 }
            $aciklama = $testAdlari[$ad]
            if (-not $aciklama) { $aciklama = "parola sızıntısı yok" }
            Yaz ("  {0,-9} {1,-38} {2,9}  {3}" -f $ad, $aciklama, "$gecen/$($kendi.Count)", $durum) $renk
        }
        foreach ($k in @($script:sonuclar | Where-Object { -not $_.Gecti })) { Yaz "  kaldı: $($k.Test) - $($k.Ad)" "Red" }
        if ($secilen -contains "TC") { Yaz "  not: T-C'nin 'iot-processing-tekrar-...' grubu Kafka'da kalır." }
    }
}
finally {
    foreach ($c in $script:cocuklar) { Durdur $c }
    if (-not $SadeceOnKontrol -and (Test-Path -LiteralPath $logKlasoru) -and $script:sonuclar.Count -gt 0) {
        $script:cikti | Set-Content -LiteralPath (Yeni-Sonuc-Yolu $logKlasoru) -Encoding UTF8
    }
    Pop-Location
}
exit $cikisKodu
