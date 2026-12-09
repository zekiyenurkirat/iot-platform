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

  İşleme servisi bu betiğin ayrı alt süreci olarak başlatılır; logları docs\test-results\u6-loglar\ altına yazılır ve
  kontroller o loglardan yapılır. Veritabanı parolası .env'den okunur, yalnızca alt sürecin ortam değişkenine verilir;
  ekrana, loga ve komut satırına yazılmaz. Sizin oturumunuzda hiçbir ortam değişkeni ayarlanmaz.
  MQTT_USERNAME / MQTT_PASSWORD tanımlanmaz. Portlar .env'den okunur.

  E8 (Ctrl+C ile temiz kapanış) betikte YOKTUR; elle yapılır.

  Not: Dosya BOM'lu UTF-8'dir (Windows PowerShell 5.1 için).

.PARAMETER SadeceOnKontrol
  Yalnızca ön koşulları ve şu anki sayıları gösterir; hiçbir şeyi başlatmaz, durdurmaz, göndermez.

.PARAMETER Testler
  Yalnızca verilen testleri çalıştırır (örn. -Testler E5,E7). Sıra her zaman E0..E7'dir. Kısmi çalıştırmanın log ve
  sonuç dosyaları u6-loglar altında ayrı bir klasöre (örn. E5-E7) yazılır; tam çalıştırmanın dosyaları ezilmez.

.EXAMPLE
  .\scripts\u6-kanit-testleri.ps1 -SadeceOnKontrol
.EXAMPLE
  .\scripts\u6-kanit-testleri.ps1
#>
param([switch]$SadeceOnKontrol, [string[]]$Testler)

# Yerel programlar (docker, java) stderr'e bilgi yazar; 5.1'de "Stop" bunu hataya çevirir. Hatalar $LASTEXITCODE ile denetlenir.
$ErrorActionPreference = "Continue"
$ProgressPreference = "SilentlyContinue"

$kok = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$logKlasoru = Join-Path $kok "docs\test-results\u6-loglar"
$ANA_KONU = "sensor.readings"
$ANA_GRUP = "iot-processing"
# Her çalıştırmada YENİ konu: rejected_messages (konu, bölüm, offset) üzerinde tekildir. Aynı adlı konu silinip yeniden
# yaratılırsa offset 0'dan başlar, eski satırla çakışır ve yeni bozuk mesaj tabloya eklenmez (problem notları P13).
$BOZUK_KONU = "test.bozuk-" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$BOZUK_GRUP = "iot-processing-test"

$script:cikti = New-Object System.Collections.Generic.List[string]
$script:sonuclar = New-Object System.Collections.Generic.List[object]
$script:cocuklar = New-Object System.Collections.Generic.List[object]
$script:anaServis = $null
$script:composeKapali = $false
$script:postgresDurduruldu = $false

# ------------------------------------------------------------------ yazdırma
function Yaz([string]$metin = "", [string]$renk = "Gray") {
    Write-Host $metin -ForegroundColor $renk
    $script:cikti.Add($metin)
}

function Baslik([string]$metin) {
    Yaz ""
    Yaz ("=== " + $metin + " ===") "Cyan"
}

function Kontrol([string]$test, [string]$ad, $beklenen, $gercek, [bool]$gecti) {
    $durum = "KALDI"; $renk = "Red"
    if ($gecti) { $durum = "GEÇTİ"; $renk = "Green" }
    Yaz ("  [{0}] {1} | beklenen: {2} | gerçek: {3}" -f $durum, $ad, $beklenen, $gercek) $renk
    $script:sonuclar.Add([pscustomobject]@{ Test = $test; Ad = $ad; Gecti = $gecti })
}

function Test-Sonucu([string]$test) {
    $kendi = @($script:sonuclar | Where-Object { $_.Test -eq $test })
    $kalan = @($kendi | Where-Object { -not $_.Gecti })
    if ($kendi.Count -gt 0 -and $kalan.Count -eq 0) { Yaz ("$test SONUÇ: GEÇTİ ($($kendi.Count) kontrol)") "Green" }
    else { Yaz ("$test SONUÇ: KALDI ($($kalan.Count) / $($kendi.Count) kontrol)") "Red" }
}

# ------------------------------------------------------------------ yardımcılar
# docker compose'u çalıştırır; komutu, çıktısını (stdout + stderr) ve çıkış kodunu yazar, kodu döndürür.
function Compose([string[]]$argumanlar) {
    # Güvence: volume silen seçenekler bu betikten hiçbir koşulda geçemez
    if (@($argumanlar | Where-Object { $_ -eq "-v" -or $_ -eq "--volumes" }).Count -gt 0) { throw "docker compose için -v / --volumes yasak" }
    Yaz ("  > docker compose " + ($argumanlar -join " "))
    $satirlar = @(& docker compose @argumanlar 2>&1 | ForEach-Object { [string]$_ })
    $kod = $LASTEXITCODE
    foreach ($x in $satirlar) {
        if ($x.Trim() -and $x -ne "System.Management.Automation.RemoteException") { Yaz ("    | " + $x.Trim()) }
    }
    Yaz ("    çıkış kodu: " + $kod)
    return $kod
}

function Bekle([scriptblock]$kosul, [int]$saniye, [string]$ne, [int]$aralik = 1) {
    $son = (Get-Date).AddSeconds($saniye)
    while ((Get-Date) -lt $son) {
        if (& $kosul) { return $true }
        Start-Sleep -Seconds $aralik
    }
    Yaz "  UYARI: $saniye sn içinde olmadı: $ne" "Yellow"
    return $false
}

function Oku-Env([string]$anahtar) {
    # -cmatch: Türkçe yerel ayarda -match 'I' harfini kaçırır (problem notları P5)
    $satir = Get-Content -LiteralPath (Join-Path $kok ".env") -Encoding UTF8 |
        Where-Object { $_ -cmatch ("^" + $anahtar + "=") } | Select-Object -First 1
    if ($satir) { return ($satir -split '=', 2)[1].Trim().Trim('"').Trim("'") }
    return $null
}

function Db([string]$sql) {
    $sonuc = docker exec iot-postgres psql -U $script:pgKullanici -d $script:pgAdi -tAc $sql 2>$null
    if ($LASTEXITCODE -ne 0) { throw "psql başarısız (çıkış $LASTEXITCODE): $sql" }
    return $sonuc
}

function DbSayi([string]$sql) {
    return [int64](@(Db $sql)[0]).ToString().Trim()
}

function Kafka-Olaylar([string]$konu) {
    $ids = New-Object 'System.Collections.Generic.HashSet[string]'
    $toplam = 0
    docker exec iot-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic $konu `
        --from-beginning --timeout-ms 5000 2>$null | ForEach-Object {
        $m = [regex]::Match([string]$_, '"eventId":"([0-9a-fA-F-]{36})"')
        if ($m.Success) { $toplam++; [void]$ids.Add($m.Groups[1].Value.ToLowerInvariant()) }
    }
    return @{ Toplam = $toplam; Idler = $ids }
}

function Konu-Konumlari([string]$konu, [string]$zaman) {
    $h = @{}
    docker exec iot-kafka /opt/kafka/bin/kafka-get-offsets.sh --bootstrap-server localhost:9092 --topic $konu --time $zaman 2>$null |
        ForEach-Object { $p = ([string]$_).Trim() -split ':'; if ($p.Count -eq 3) { $h[[int]$p[1]] = [int64]$p[2] } }
    return $h
}

function Grup-Satirlari([string]$grup) {
    docker exec iot-kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --group $grup 2>$null |
        ForEach-Object {
            $f = ([string]$_).Trim() -split '\s+'
            if ($f.Count -ge 7 -and $f[0] -eq $grup) {
                [pscustomobject]@{ Konu = $f[1]; Bolum = [int]$f[2]; Simdi = $f[3]; Son = $f[4]; Lag = $f[5] }
            }
        }
}

# Toplam gecikme (LAG); grup/konu için kayıtlı offset yoksa $null
function Lag([string]$grup, [string]$konu) {
    $satirlar = @(Grup-Satirlari $grup | Where-Object { $_.Konu -eq $konu })
    if ($satirlar.Count -eq 0) { return $null }
    $toplam = [int64]0
    foreach ($s in $satirlar) {
        if ($s.Lag -eq "-") { return $null }
        $toplam += [int64]$s.Lag
    }
    return $toplam
}

function Kayitli-Offsetler {
    return (@(Grup-Satirlari $ANA_GRUP | Where-Object { $_.Konu -eq $ANA_KONU } | Sort-Object Bolum |
            ForEach-Object { "{0}:{1}" -f $_.Bolum, $_.Simdi }) -join " ")
}

function Sayimlar {
    $k = Kafka-Olaylar $ANA_KONU
    return [pscustomobject]@{
        Readings = DbSayi "select count(*) from readings"
        Benzersiz = DbSayi "select count(distinct event_id) from readings"
        Devices = DbSayi "select count(*) from devices"
        Alarms = DbSayi "select count(*) from alarms"
        Rejected = DbSayi "select count(*) from rejected_messages"
        KafkaMesaj = [int64]$k.Toplam
        KafkaBenzersiz = [int64]$k.Idler.Count
        Lag = Lag $ANA_GRUP $ANA_KONU
        Idler = $k.Idler
    }
}

function Tablo($once, $sonra) {
    Yaz ("  {0,-28} {1,10} {2,10} {3,8}" -f "sayı", "önce", "sonra", "fark")
    foreach ($satir in @(
            @("readings", "Readings"), @("benzersiz event_id (db)", "Benzersiz"), @("devices", "Devices"),
            @("alarms", "Alarms"), @("rejected_messages", "Rejected"), @("Kafka mesaj (sensor.readings)", "KafkaMesaj"),
            @("Kafka benzersiz eventId", "KafkaBenzersiz"), @("iot-processing LAG", "Lag"))) {
        $a = $once.($satir[1]); $b = $sonra.($satir[1])
        $fark = ""
        if ($null -ne $a -and $null -ne $b) { $fark = "{0:+#;-#;0}" -f ($b - $a) }
        Yaz ("  {0,-28} {1,10} {2,10} {3,8}" -f $satir[0], $a, $b, $fark)
    }
}

function Eksik-Sayisi($kafkaIdler) {
    $db = New-Object 'System.Collections.Generic.HashSet[string]'
    foreach ($s in @(Db "select event_id from readings")) { [void]$db.Add($s.Trim().ToLowerInvariant()) }
    $eksik = 0
    foreach ($id in $kafkaIdler) { if (-not $db.Contains($id)) { $eksik++ } }
    return $eksik
}

# Her testte: kayıp yok, mükerrer satır yok, readings = Kafka benzersiz eventId, gecikme 0
function Ortak-Kontroller([string]$test, $s) {
    $eksik = Eksik-Sayisi $s.Idler
    Kontrol $test "kayıp yok: Kafka'daki her eventId veritabanında" "eksik 0" "eksik $eksik" ($eksik -eq 0)
    Kontrol $test "mükerrer satır yok: count(*) - count(distinct event_id)" 0 ($s.Readings - $s.Benzersiz) ($s.Readings -eq $s.Benzersiz)
    $bas = Konu-Konumlari $ANA_KONU "earliest"
    if (@($bas.Values | Where-Object { $_ -gt 0 }).Count -eq 0) {
        Kontrol $test "readings = Kafka benzersiz eventId" $s.KafkaBenzersiz $s.Readings ($s.Readings -eq $s.KafkaBenzersiz)
    } else {
        Yaz "  not: Kafka saklama süresi eski mesajları sildiği için 'readings = Kafka benzersiz' eşitliği aranmadı (kayıp kontrolü yukarıda)." "Yellow"
    }
    Kontrol $test "iot-processing LAG" 0 $s.Lag ($s.Lag -eq 0)
}

# ------------------------------------------------------------------ süreçler
function Tirnakla([string]$a) {
    if ($a -match '[\s"]') { return '"' + $a.Replace('"', '\"') + '"' }
    return $a
}

# Ayrı süreç: ortam değişkenleri YALNIZCA bu alt sürece verilir (oturumunuz değişmez)
function Baslat-Java([string[]]$jvm, [string]$jar, [string[]]$argumanlar, [hashtable]$ortam) {
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $script:java
    $psi.Arguments = (@($jvm) + @("-jar", $jar) + @($argumanlar) | Where-Object { $_ } | ForEach-Object { Tirnakla $_ }) -join " "
    $psi.WorkingDirectory = $kok
    $psi.UseShellExecute = $false
    $psi.CreateNoWindow = $true
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8
    $psi.StandardErrorEncoding = [System.Text.Encoding]::UTF8
    foreach ($ad in @("MQTT_USERNAME", "MQTT_PASSWORD")) { if ($psi.EnvironmentVariables.ContainsKey($ad)) { $psi.EnvironmentVariables.Remove($ad) } }
    foreach ($ad in $ortam.Keys) { $psi.EnvironmentVariables[$ad] = [string]$ortam[$ad] }
    $surec = [System.Diagnostics.Process]::Start($psi)
    $cocuk = [pscustomobject]@{ Surec = $surec; Cikti = $surec.StandardOutput.ReadToEndAsync(); Hata = $surec.StandardError.ReadToEndAsync(); Log = $null }
    $script:cocuklar.Add($cocuk)
    return $cocuk
}

function Durdur($cocuk) {
    if ($null -ne $cocuk -and -not $cocuk.Surec.HasExited) {
        Stop-Process -Id $cocuk.Surec.Id -Force -ErrorAction SilentlyContinue
        [void]$cocuk.Surec.WaitForExit(10000)
    }
}

function Log-Satirlari($cocuk) {
    if (Test-Path -LiteralPath $cocuk.Log) { return @(Get-Content -LiteralPath $cocuk.Log -Encoding UTF8) }
    return @()
}

function Log-Iceriyor($cocuk, [string]$parca) {
    return (@(Log-Satirlari $cocuk | Where-Object { $_.Contains($parca) }).Count -gt 0)
}

# Logdaki son [sayaç] satırını sözlüğe çevirir
function Son-Sayac($cocuk) {
    $satir = Log-Satirlari $cocuk | Where-Object { $_.Contains("[sayaç]") } | Select-Object -Last 1
    if (-not $satir) { return $null }
    $h = @{}
    foreach ($m in [regex]::Matches($satir, '(\S+)=(\d+)')) { $h[$m.Groups[1].Value] = [int64]$m.Groups[2].Value }
    return $h
}

function Yeni-Sayac($cocuk) { Start-Sleep -Seconds 3; return Son-Sayac $cocuk }

function Baslat-Isleme([string]$logAdi, [string]$konu = $ANA_KONU, [string]$grup = $ANA_GRUP) {
    $log = Join-Path $logKlasoru $logAdi
    Set-Content -LiteralPath $log -Value $null -Encoding UTF8
    $jvm = @("-Xmx256m", "-Duser.timezone=UTC", "-Dstderr.encoding=UTF-8", "-Djdk.net.unixdomain.tmpdir=$($script:soketKlasoru)",
        "-Dorg.slf4j.simpleLogger.logFile=$log", "-Dorg.slf4j.simpleLogger.log.org.apache.kafka=info")
    $ortam = @{
        DB_HOST = "localhost"; DB_PORT = $script:pgPort; DB_NAME = $script:pgAdi; DB_USER = $script:pgKullanici
        DB_PASSWORD = $script:pgParola; KAFKA_BOOTSTRAP_SERVERS = "localhost:9092"; KAFKA_TOPIC = $konu
        PROCESSING_GROUP_ID = $grup; PROCESSING_OFFSET_RESET = "earliest"; PROCESSING_STATS_INTERVAL_SECONDS = "1"
    }
    $c = Baslat-Java $jvm $script:islemeJar @() $ortam
    $c.Log = $log
    $hazir = Bekle { $c.Surec.HasExited -or (Log-Iceriyor $c "İşleme servisi çalışıyor") } 60 "işleme servisinin başlaması"
    if (-not $hazir -or $c.Surec.HasExited) {
        $hata = ""
        if ($c.Surec.HasExited) { $hata = $c.Hata.Result }
        Log-Satirlari $c | Select-Object -Last 5 | ForEach-Object { Yaz "    $_" "Yellow" }
        throw "İşleme servisi başlamadı (log: $logAdi) $hata"
    }
    Yaz "  işleme servisi başladı (PID $($c.Surec.Id), log: $($log.Substring($kok.Length + 1)))"
    return $c
}

# Ana grup için çalışan bir servis döndürür (bölüm ataması alınana kadar bekler; sert durdurulan bir önceki
# üyenin oturumu en çok 45 sn sonra düşer)
function Ana-Servis([string]$logAdi = "ana-servis.log") {
    if ($null -eq $script:anaServis -or $script:anaServis.Surec.HasExited) {
        $script:anaServis = Baslat-Isleme $logAdi
        [void](Bekle { Log-Iceriyor $script:anaServis "Adding newly assigned partitions: [$ANA_KONU-" } 120 "bölüm ataması")
    }
    return $script:anaServis
}

function Baslat-Simulator([string[]]$argumanlar, [string]$ozetAdi, [switch]$Tani) {
    $ozet = Join-Path $logKlasoru $ozetAdi
    $tum = @("--host=localhost", "--port=$($script:mqttPort)", "--devices=10", "--summary-file=$ozet") + $argumanlar
    Yaz ("  simülatör: " + ($argumanlar -join " "))
    $jvm = @("-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
    # Tanı: Paho'nun kendi günlüğü stderr'e açılır; bağlantı hatasının ALTINDAKİ Java istisnası görünür (yalnızca az mesajlı çalıştırmada)
    if ($Tani) { $jvm += "-Djava.util.logging.config.file=$($script:soketKlasoru)\paho-gunluk.properties" }
    $baslama = (Get-Date).ToUniversalTime()
    $c = Baslat-Java $jvm $script:simulatorJar $tum @{}
    $c.Log = $ozet
    $c | Add-Member -NotePropertyName Basladi -NotePropertyValue $baslama
    return $c
}

# Host'taki porta yalnızca TCP bağlantısı açıp kapatır (MQTT mesajı yok); sonucu metin olarak döndürür
function Port-Dene([string]$adres, [int]$port) {
    $istemci = New-Object System.Net.Sockets.TcpClient([System.Net.IPAddress]::Parse($adres).AddressFamily)
    try { $istemci.Connect($adres, $port); return "kabul edildi" }
    catch { return $_.Exception.GetBaseException().Message }
    finally { $istemci.Close() }
}

# Simülatörden önce açık hazır olma beklemesi: her denemeyi yazar. Java "localhost" için 127.0.0.1 kullanır.
function Broker-Hazir-Bekle([int]$saniye = 60) {
    $port = [int]$script:mqttPort
    Yaz "  broker host portu bekleniyor: 127.0.0.1:$port (en çok $saniye sn)"
    $saat = [System.Diagnostics.Stopwatch]::StartNew()
    $deneme = 0
    do {
        $deneme++
        $sonuc = Port-Dene "127.0.0.1" $port
        Yaz ("    deneme {0} ({1:N1} sn): {2}" -f $deneme, $saat.Elapsed.TotalSeconds, $sonuc)
        if ($sonuc -eq "kabul edildi") { return $true }
        Start-Sleep -Seconds 2
    } while ($saat.Elapsed.TotalSeconds -lt $saniye)
    return $false
}

# Simülatör başarısız olunca: kök istisna, portun o anki durumu ve broker'ın ne gördüğü. Testi KURTARMAZ, yalnızca kaydeder.
function Simulator-Tanisi($c) {
    $hata = $c.Hata.Result
    Set-Content -LiteralPath ($c.Log + ".hata.txt") -Value $hata -Encoding UTF8
    Yaz "  --- tanı: simülatör başarısız ---" "Yellow"
    $hata -split "`r?`n" | Where-Object { $_ -cmatch "Exception:|Caused by" } | Select-Object -Unique -First 5 |
        ForEach-Object { Yaz ("    " + $_.Substring(0, [Math]::Min(180, $_.Length))) "Yellow" }
    $port = [int]$script:mqttPort
    Yaz ("    şu an 127.0.0.1:{0} -> {1} ; [::1]:{0} -> {2}" -f $port, (Port-Dene "127.0.0.1" $port), (Port-Dene "::1" $port)) "Yellow"
    Yaz "    broker logu (simülatör başladıktan sonra; kapsayıcı içi sağlık denetimi hariç):" "Yellow"
    $satirlar = @(docker logs --since $c.Basladi.ToString("yyyy-MM-ddTHH:mm:ssZ") iot-mosquitto 2>&1 | ForEach-Object { [string]$_ } |
            Where-Object { $_.Trim() -and $_ -notmatch "::1|Saving in-memory|RemoteException" })
    if ($satirlar.Count -eq 0) { Yaz "      (satır yok)" "Yellow" }
    else { $satirlar | Select-Object -First 8 | ForEach-Object { Yaz "      $_" "Yellow" } }
}

function Bitir-Simulator($c, [int]$saniye = 180) {
    if (-not $c.Surec.WaitForExit($saniye * 1000)) { Durdur $c; throw "Simülatör $saniye sn içinde bitmedi" }
    if ($c.Surec.ExitCode -ne 0) {
        Simulator-Tanisi $c
        $son = @($c.Hata.Result -split "`r?`n" | Where-Object { $_ -cmatch "^MQTT |Exception:" }) | Select-Object -Last 1
        throw "Simülatör çıkış kodu $($c.Surec.ExitCode): $son"
    }
    $o = Get-Content -LiteralPath $c.Log -Raw -Encoding UTF8 | ConvertFrom-Json
    Yaz ("  simülatör özeti: benzersiz={0} mükerrer={1} toplam={2} onaylanan={3} sonuç={4}" -f $o.uniqueSent, $o.duplicateSent, $o.totalSent, $o.acknowledged, $o.outcome)
    return $o
}

# Mesajlar Kafka'ya geçip işlenene kadar: beklenen satır sayısı ve LAG 0
function Hat-Durulsun([int64]$hedefSatir, [int]$saniye = 120) {
    [void](Bekle { (DbSayi "select count(*) from readings") -ge $hedefSatir } $saniye "readings >= $hedefSatir" 2)
    [void](Bekle { (Lag $ANA_GRUP $ANA_KONU) -eq 0 } 60 "LAG 0" 2)
}

function Surecler([string]$desen) {
    return @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { [string]$_.CommandLine -match $desen })
}

function Saglikli([string]$kapsayici) {
    $d = docker inspect -f "{{.State.Health.Status}}" $kapsayici 2>$null
    return ([string]$d).Trim() -eq "healthy"
}

# ------------------------------------------------------------------ ön kontrol
function On-Kontrol {
    Baslik "Ön kontrol"
    if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) { throw "JAVA_HOME tanımlı değil." }
    $script:java = Join-Path $env:JAVA_HOME "bin\java.exe"
    if (-not (Test-Path -LiteralPath $script:java)) { throw "java.exe bulunamadı: $($script:java)" }
    foreach ($x in @(@("processing-service", "islemeJar"), @("simulator", "simulatorJar"), @("ingestion-service", "alimJar"))) {
        $jar = Get-ChildItem -LiteralPath (Join-Path $kok "$($x[0])\target") -Filter "$($x[0])-*.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
        if (-not $jar) { throw "$($x[0]) jar'ı yok. Önce: .\mvnw.cmd -B verify" }
        Set-Variable -Scope Script -Name $x[1] -Value $jar.FullName
    }
    if (-not (Test-Path -LiteralPath (Join-Path $kok ".env"))) { throw ".env dosyası yok." }
    $script:mqttPort = Oku-Env "MQTT_HOST_PORT"
    $script:pgPort = Oku-Env "POSTGRES_HOST_PORT"
    $script:pgAdi = Oku-Env "POSTGRES_DB"
    $script:pgKullanici = Oku-Env "POSTGRES_USER"
    $script:pgParola = Oku-Env "POSTGRES_PASSWORD"
    foreach ($x in @(@("MQTT_HOST_PORT", $script:mqttPort), @("POSTGRES_HOST_PORT", $script:pgPort), @("POSTGRES_DB", $script:pgAdi),
            @("POSTGRES_USER", $script:pgKullanici), @("POSTGRES_PASSWORD", $script:pgParola))) {
        if ([string]::IsNullOrWhiteSpace($x[1])) { throw ".env içinde $($x[0]) yok ya da boş." }
    }
    Yaz "  .env okundu (parola gösterilmez). MQTT portu $($script:mqttPort), PostgreSQL portu $($script:pgPort)"

    foreach ($k in @("iot-mosquitto", "iot-kafka", "iot-postgres")) {
        if (-not (Saglikli $k)) { throw "$k çalışmıyor ya da sağlıklı değil. Önce: docker compose up -d" }
    }
    if (-not ((docker port iot-mosquitto 1883/tcp 2>$null) -match ":$($script:mqttPort)$")) { throw "iot-mosquitto $($script:mqttPort) portunda yayımlanmamış." }
    if (-not ((docker port iot-postgres 5432/tcp 2>$null) -match ":$($script:pgPort)$")) { throw "iot-postgres $($script:pgPort) portunda yayımlanmamış." }
    Yaz "  iot-mosquitto, iot-kafka, iot-postgres sağlıklı; portlar .env ile aynı"

    $alim = @(Surecler 'ingestion-service-[^\\/" ]*\.jar')
    if ($alim.Count -eq 0) {
        throw "ALIM SERVİSİ KAPALI. Kendi terminalinizde başlatın (.\scripts\run-ingestion.ps1) ve açık bırakın, sonra bu betiği yeniden çalıştırın."
    }
    $bagli = Get-NetTCPConnection -OwningProcess $alim[0].ProcessId -RemotePort ([int]$script:mqttPort) -State Established -ErrorAction SilentlyContinue
    if (-not $bagli) { throw "Alım servisi (PID $($alim[0].ProcessId)) $($script:mqttPort) portundaki broker'a bağlı değil; logunu kontrol edin." }
    Yaz "  alım servisi açık (PID $($alim[0].ProcessId)) ve $($script:mqttPort) portuna bağlı"
    if (@(Surecler 'processing-service-[^\\/" ]*\.jar').Count -gt 0) { throw "Bir işleme servisi zaten çalışıyor. Önce onu durdurun (Ctrl+C)." }
    if (@(Surecler 'simulator-[^\\/" ]*\.jar').Count -gt 0) { throw "Bir simülatör zaten çalışıyor. Önce bitmesini bekleyin." }

    New-Item -ItemType Directory -Force -Path $logKlasoru | Out-Null
    $soket = Join-Path $kok ".tmp"
    New-Item -ItemType Directory -Force -Path $soket | Out-Null
    $script:soketKlasoru = $soket
    Set-Content -LiteralPath (Join-Path $soket "paho-gunluk.properties") -Encoding ASCII -Value @(
        "handlers=java.util.logging.ConsoleHandler", "java.util.logging.ConsoleHandler.level=ALL",
        ".level=INFO", "org.eclipse.paho.client.mqttv3.level=ALL")

    if ($script:secilen -contains "E5" -or $script:secilen -contains "E7") {
        # Kuru çalıştırma hiçbir şeyi değiştirmez; E5/E7'nin kullanacağı komut yolunu önceden dener
        foreach ($a in @(@("--dry-run", "stop", "postgres"), @("--dry-run", "down"))) {
            $kod = Compose $a
            if ($kod -ne 0) { throw "docker compose kuru çalıştırması başarısız (çıkış kodu $kod); E5/E7 yapılamaz." }
        }
    }
}

# ------------------------------------------------------------------ testler
function Test-E0 {
    Baslik "E0: V4 göçü uygulanmış ve tüm testler geçiyor"
    Db "select version || ' | ' || description || ' | success=' || success from flyway_schema_history order by installed_rank" |
        ForEach-Object { Yaz "    $_" }
    $surum = DbSayi "select coalesce(max(version::int),0) from flyway_schema_history where success"
    Kontrol "E0" "Flyway sürümü (V4 uygulandı)" ">= 4" $surum ($surum -ge 4)
    $tablo = @(Db "select coalesce(to_regclass('public.rejected_messages')::text,'yok')")[0]
    Kontrol "E0" "rejected_messages tablosu var" "rejected_messages" $tablo ($tablo -eq "rejected_messages")
    Yaz "  testler çalışıyor: .\mvnw.cmd -B test (jar'lara dokunmaz; yaklaşık 1 dakika) ..."
    $cikti = & .\mvnw.cmd -B test 2>&1 | ForEach-Object { [string]$_ }
    $toplamlar = @($cikti | Where-Object { $_ -match '^\[(INFO|WARNING|ERROR)\] Tests run: \d+, Failures: \d+, Errors: \d+, Skipped: \d+\s*$' })
    $calisan = 0; $kotu = 0
    foreach ($t in $toplamlar) {
        $m = [regex]::Match($t, 'Tests run: (\d+), Failures: (\d+), Errors: (\d+)')
        $calisan += [int]$m.Groups[1].Value; $kotu += [int]$m.Groups[2].Value + [int]$m.Groups[3].Value
        Yaz "    $t"
    }
    $basarili = (@($cikti | Where-Object { $_ -match "BUILD SUCCESS" }).Count -gt 0)
    Kontrol "E0" "mvn test: BUILD SUCCESS, başarısız/hatalı 0" "4 modül, 0 hata" "$($toplamlar.Count) modül, $calisan test, $kotu hata" ($basarili -and $kotu -eq 0 -and $toplamlar.Count -eq 4)
}

function Akis-Testi([string]$test, [string[]]$simArgumanlari, [string]$ozetAdi) {
    $c = Ana-Servis
    [void](Bekle { (Lag $ANA_GRUP $ANA_KONU) -eq 0 } 120 "başlangıçta LAG 0" 2)
    $once = Sayimlar
    $enSonId = DbSayi "select coalesce(max(id),0) from readings"
    $sOnce = Yeni-Sayac $c
    $sim = Baslat-Simulator $simArgumanlari $ozetAdi
    $ozet = Bitir-Simulator $sim
    Hat-Durulsun ($once.Readings + $ozet.uniqueSent)
    $sSonra = Yeni-Sayac $c
    $sonra = Sayimlar
    Tablo $once $sonra
    Yaz ("  servis sayaç farkı: kaydedilen={0} mükerrer={1} alarm={2} reddedilen={3}" -f ($sSonra["kaydedilen"] - $sOnce["kaydedilen"]),
        ($sSonra["mükerrer"] - $sOnce["mükerrer"]), ($sSonra["alarm"] - $sOnce["alarm"]), ($sSonra["reddedilen"] - $sOnce["reddedilen"]))
    $fark = $sonra.Readings - $once.Readings
    Kontrol $test "readings artışı = simülatörün benzersiz sayısı" $ozet.uniqueSent $fark ($fark -eq $ozet.uniqueSent)
    $kaydedilen = $sSonra["kaydedilen"] - $sOnce["kaydedilen"]
    Kontrol $test "servis logu: kaydedilen artışı" $ozet.uniqueSent $kaydedilen ($kaydedilen -eq $ozet.uniqueSent)
    return @{ Once = $once; Sonra = $sonra; Ozet = $ozet; SOnce = $sOnce; SSonra = $sSonra; EnSonId = $enSonId }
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
    $volOnce = @(docker volume ls --format "{{.Name}}" | Where-Object { $_ -like "iot-platform_*" } | Sort-Object) -join ", "
    Yaz "  kayıtlı offset'ler (bölüm:offset): $offsetOnce"
    Yaz "  docker compose down   (-v YOK: volume'ler korunur)"
    $script:composeKapali = $true
    $kod = Compose @("down")
    Kontrol "E7" "docker compose down çıkış kodu" 0 $kod ($kod -eq 0)
    $kalan = @(docker ps -a --format "{{.Names}}" | Where-Object { $_ -like "iot-*" }).Count
    Kontrol "E7" "iot-platform kapsayıcıları kaldırıldı" 0 $kalan ($kalan -eq 0)
    if ($kalan -ne 0) { throw "kapsayıcılar kaldırılmadı; test kesildi" }
    $kod = Compose @("up", "-d")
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
    $volSonra = @(docker volume ls --format "{{.Name}}" | Where-Object { $_ -like "iot-platform_*" } | Sort-Object) -join ", "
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
    "E0" = "V4 göçü ve birim testler"; "E1" = "uçtan uca akış"; "E2" = "mükerrer mesaj"; "E3" = "eşik aşımı ve alarm"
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

    foreach ($ad in $secilen) {
        try { & "Test-$ad" }
        catch {
            Kontrol $ad "test beklenmeyen hatayla kesildi" "hatasız" $_.Exception.Message $false
            if ($script:composeKapali) {
                [void](Compose @("up", "-d"))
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
        if (Select-String -LiteralPath $dosya.FullName -SimpleMatch -Pattern $script:pgParola -Quiet) { $sizinti++ }
    }
    if (@($script:cikti | Where-Object { $_.Contains($script:pgParola) }).Count -gt 0) { $sizinti++ }
    Kontrol "Gizlilik" "parola geçen log/çıktı sayısı" 0 $sizinti ($sizinti -eq 0)

    Baslik "ÖZET"
    if ($secilen.Count -lt $testAdlari.Count) { Yaz ("  yalnızca seçilen testler çalıştırıldı: " + ($secilen -join ", ")) "Yellow" }
    Yaz ("  {0,-9} {1,-32} {2,9}  {3}" -f "test", "ne gösterir", "kontrol", "sonuç")
    foreach ($ad in @($secilen) + @("Gizlilik")) {
        $kendi = @($script:sonuclar | Where-Object { $_.Test -eq $ad })
        $gecen = @($kendi | Where-Object { $_.Gecti }).Count
        $durum = "KALDI"; $renk = "Red"
        if ($kendi.Count -gt 0 -and $gecen -eq $kendi.Count) { $durum = "GEÇTİ"; $renk = "Green" }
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
        [void](Compose @("up", "-d"))
    }
    if ($script:postgresDurduruldu) {
        Write-Host "Postgres durdurulmuş kalmasın diye: docker compose start postgres" -ForegroundColor Yellow
        [void](Compose @("start", "postgres"))
    }
    if (-not $SadeceOnKontrol -and (Test-Path -LiteralPath $logKlasoru) -and $script:sonuclar.Count -gt 0) {
        $script:cikti | Set-Content -LiteralPath (Join-Path $logKlasoru "sonuc.txt") -Encoding UTF8
    }
    Pop-Location
}
exit $cikisKodu
