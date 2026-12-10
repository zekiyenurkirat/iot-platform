# Kanıt betiklerinin ortak işlevleri (u6-kanit-testleri.ps1 ve u7-on-testler.ps1 bunu nokta ile yükler).
# Tek başına çalıştırılmaz. Yükleyen betik, yüklemeden sonra $logKlasoru ayarlar ve gerekirse
# $script:composeDenemesi (E5/E7 gibi testler için docker compose kuru çalıştırması) ve $script:alimGerekli değerlerini verir.
# Dosya BOM'lu UTF-8'dir (Windows PowerShell 5.1 için).

# Yerel programlar (docker, java) stderr'e bilgi yazar; 5.1'de "Stop" bunu hataya çevirir. Hatalar $LASTEXITCODE ile denetlenir.
$ErrorActionPreference = "Continue"
$ProgressPreference = "SilentlyContinue"

$kok = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$ANA_KONU = "sensor.readings"
$ANA_GRUP = "iot-processing"

$script:cikti = New-Object System.Collections.Generic.List[string]
$script:sonuclar = New-Object System.Collections.Generic.List[object]
$script:cocuklar = New-Object System.Collections.Generic.List[object]
$script:anaServis = $null
$script:composeKapali = $false
$script:postgresDurduruldu = $false

$script:composeDenemesi = $false
$script:alimGerekli = $true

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
    $kapsayici = if ($script:pgKapsayici) { $script:pgKapsayici } else { "iot-postgres" }
    $sonuc = docker exec $kapsayici psql -U $script:pgKullanici -d $script:pgAdi -tAc $sql 2>$null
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

function Mukerrer-Sayisi([string]$neden) {
    return DbSayi "select count(*) from duplicate_events where cause='$neden'"
}

# Var olan bir sonuç dosyasının üzerine yazılmaz: sonuc.txt, sonuc-2.txt, ...
function Yeni-Sonuc-Yolu([string]$klasor) {
    $yol = Join-Path $klasor "sonuc.txt"
    $sira = 2
    while (Test-Path -LiteralPath $yol) { $yol = Join-Path $klasor "sonuc-$sira.txt"; $sira++ }
    return $yol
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
        DupTekrar = Mukerrer-Sayisi "TEKRAR_GONDERIM"
        DupYeniden = Mukerrer-Sayisi "YENIDEN_OKUMA"
        DupBilinmiyor = Mukerrer-Sayisi "BILINMIYOR"
        Idler = $k.Idler
    }
}

function Tablo($once, $sonra) {
    Yaz ("  {0,-28} {1,10} {2,10} {3,8}" -f "sayı", "önce", "sonra", "fark")
    foreach ($satir in @(
            @("readings", "Readings"), @("benzersiz event_id (db)", "Benzersiz"), @("devices", "Devices"),
            @("alarms", "Alarms"), @("rejected_messages", "Rejected"), @("Kafka mesaj (sensor.readings)", "KafkaMesaj"),
            @("Kafka benzersiz eventId", "KafkaBenzersiz"), @("iot-processing LAG", "Lag"),
            @("mükerrer: TEKRAR_GONDERIM", "DupTekrar"), @("mükerrer: YENIDEN_OKUMA", "DupYeniden"),
            @("mükerrer: BILINMIYOR", "DupBilinmiyor"))) {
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

# duplicate_events artışı nedene göre beklenenle aynı mı (V5)
function Mukerrer-Kaydi-Kontrol([string]$test, $once, $sonra, [int64]$tekrar, [int64]$yeniden) {
    $t = $sonra.DupTekrar - $once.DupTekrar
    $y = $sonra.DupYeniden - $once.DupYeniden
    Kontrol $test "duplicate_events: TEKRAR_GONDERIM artışı" $tekrar $t ($t -eq $tekrar)
    Kontrol $test "duplicate_events: YENIDEN_OKUMA artışı" $yeniden $y ($y -eq $yeniden)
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
        DB_HOST = "localhost"; DB_PORT = $script:pgPort; DB_NAME = $script:pgAdi; DB_USER = "iot_processing"
        DB_PASSWORD = $script:islemeParola; KAFKA_BOOTSTRAP_SERVERS = "localhost:9092"; KAFKA_TOPIC = $konu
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
    $tum = @("--host=localhost", "--port=$($script:mqttPort)", "--username=simulator", "--cafile=$($script:caDosyasi)",
        "--devices=10", "--summary-file=$ozet") + $argumanlar
    Yaz ("  simülatör: " + ($argumanlar -join " "))
    $jvm = @("-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
    # Tanı: Paho'nun kendi günlüğü stderr'e açılır; bağlantı hatasının ALTINDAKİ Java istisnası görünür (yalnızca az mesajlı çalıştırmada)
    if ($Tani) { $jvm += "-Djava.util.logging.config.file=$($script:soketKlasoru)\paho-gunluk.properties" }
    $baslama = (Get-Date).ToUniversalTime()
    $c = Baslat-Java $jvm $script:simulatorJar $tum @{ MQTT_PASSWORD = $script:simParola }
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
# Alım servisi çalışırken jar'ı yeniden paketlenemediği için yalnızca işleme ve simülatör jar'ları denetlenir.
function Jar-Guncel-Mi([string]$modul, $jar) {
    $kaynaklar = @("$modul\src\main", "common\src\main") | ForEach-Object { Get-ChildItem -LiteralPath (Join-Path $kok $_) -Recurse -File }
    $enYeni = ($kaynaklar | Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1)
    if ($enYeni.LastWriteTimeUtc -gt $jar.LastWriteTimeUtc) {
        throw "$modul jar'ı kaynaktan eski ($($enYeni.Name) daha yeni). Önce: .\mvnw.cmd -B -pl simulator,processing-service -am package -DskipTests"
    }
}

function On-Kontrol {
    Baslik "Ön kontrol"
    if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) { throw "JAVA_HOME tanımlı değil." }
    $script:java = Join-Path $env:JAVA_HOME "bin\java.exe"
    if (-not (Test-Path -LiteralPath $script:java)) { throw "java.exe bulunamadı: $($script:java)" }
    foreach ($x in @(@("processing-service", "islemeJar"), @("simulator", "simulatorJar"), @("ingestion-service", "alimJar"))) {
        $jar = Get-ChildItem -LiteralPath (Join-Path $kok "$($x[0])\target") -Filter "$($x[0])-*.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
        if (-not $jar) { throw "$($x[0]) jar'ı yok. Önce: .\mvnw.cmd -B verify" }
        Set-Variable -Scope Script -Name $x[1] -Value $jar.FullName
        if ($x[0] -ne "ingestion-service") { Jar-Guncel-Mi $x[0] $jar }
    }
    if (-not (Test-Path -LiteralPath (Join-Path $kok ".env"))) { throw ".env dosyası yok." }
    $script:mqttPort = Oku-Env "MQTT_HOST_PORT"
    $script:pgPort = Oku-Env "POSTGRES_HOST_PORT"
    $script:pgAdi = Oku-Env "POSTGRES_DB"
    $script:pgKullanici = Oku-Env "POSTGRES_USER"
    $script:pgParola = Oku-Env "POSTGRES_PASSWORD"
    $script:simParola = Oku-Env "MQTT_SIMULATOR_PASSWORD"
    $script:islemeParola = Oku-Env "DB_PROCESSING_PASSWORD"
    $script:caDosyasi = Join-Path $kok "certs\ca.crt"
    if (-not (Test-Path -LiteralPath $script:caDosyasi)) { throw "certs\ca.crt yok. Önce: .\scripts\generate-certs.ps1" }
    # Sızıntı denetimi: .env'deki bütün parola ve anahtarlar
    $script:gizliler = @(Get-Content -LiteralPath (Join-Path $kok ".env") -Encoding UTF8 | Where-Object { $_ -cmatch '^[A-Z0-9_]*(PASSWORD|SECRET)=' } |
            ForEach-Object { ($_ -split '=', 2)[1].Trim().Trim('"').Trim("'") } | Where-Object { $_ })
    foreach ($x in @(@("MQTT_HOST_PORT", $script:mqttPort), @("POSTGRES_HOST_PORT", $script:pgPort), @("POSTGRES_DB", $script:pgAdi),
            @("POSTGRES_USER", $script:pgKullanici), @("POSTGRES_PASSWORD", $script:pgParola),
            @("MQTT_SIMULATOR_PASSWORD", $script:simParola), @("DB_PROCESSING_PASSWORD", $script:islemeParola))) {
        if ([string]::IsNullOrWhiteSpace($x[1])) { throw ".env içinde $($x[0]) yok ya da boş." }
    }
    Yaz "  .env okundu (parola gösterilmez). MQTT portu $($script:mqttPort), PostgreSQL portu $($script:pgPort)"

    . (Join-Path $PSScriptRoot "ortak.ps1")
    $calisan = @(Calisan-Compose-Servisi @("ingestion", "processing"))
    if ($calisan.Count -gt 0) {
        throw ("compose'daki uygulama servisleri çalışıyor ($($calisan -join ', ')). Bu betik kendi süreçlerini yönetir. " +
            "Önce: docker compose stop ingestion processing")
    }
    foreach ($k in @("iot-mosquitto", "iot-kafka", "iot-postgres")) {
        if (-not (Saglikli $k)) { throw "$k çalışmıyor ya da sağlıklı değil. Önce: docker compose up -d" }
    }
    if (-not ((docker port iot-mosquitto 8883/tcp 2>$null) -match ":$($script:mqttPort)$")) { throw "iot-mosquitto $($script:mqttPort) portunda yayımlanmamış." }
    if (-not ((docker port iot-postgres 5432/tcp 2>$null) -match ":$($script:pgPort)$")) { throw "iot-postgres $($script:pgPort) portunda yayımlanmamış." }
    Yaz "  iot-mosquitto, iot-kafka, iot-postgres sağlıklı; portlar .env ile aynı"

    $surum = DbSayi "select coalesce(max(version::int),0) from flyway_schema_history where success"
    if ($surum -lt 6) { throw "V6 göçü uygulanmamış (şema sürümü $surum). İşleme servisi V6 ister: docker compose up -d" }
    Yaz "  veritabanı şeması sürüm $surum (V6 uygulanmış)"

    if ($script:alimGerekli) {
        $alim = @(Surecler 'ingestion-service-[^\\/" ]*\.jar')
        if ($alim.Count -eq 0) {
            throw "ALIM SERVİSİ KAPALI. Kendi terminalinizde başlatın (.\scripts\run-ingestion.ps1) ve açık bırakın, sonra bu betiği yeniden çalıştırın."
        }
        $bagli = Get-NetTCPConnection -OwningProcess $alim[0].ProcessId -RemotePort ([int]$script:mqttPort) -State Established -ErrorAction SilentlyContinue
        if (-not $bagli) { throw "Alım servisi (PID $($alim[0].ProcessId)) $($script:mqttPort) portundaki broker'a bağlı değil; logunu kontrol edin." }
        Yaz "  alım servisi açık (PID $($alim[0].ProcessId)) ve $($script:mqttPort) portuna bağlı"
    }
    if (@(Surecler 'processing-service-[^\\/" ]*\.jar').Count -gt 0) { throw "Bir işleme servisi zaten çalışıyor. Önce onu durdurun (Ctrl+C)." }
    if (@(Surecler 'simulator-[^\\/" ]*\.jar').Count -gt 0) { throw "Bir simülatör zaten çalışıyor. Önce bitmesini bekleyin." }

    New-Item -ItemType Directory -Force -Path $logKlasoru | Out-Null
    $soket = Join-Path $kok ".tmp"
    New-Item -ItemType Directory -Force -Path $soket | Out-Null
    $script:soketKlasoru = $soket
    Set-Content -LiteralPath (Join-Path $soket "paho-gunluk.properties") -Encoding ASCII -Value @(
        "handlers=java.util.logging.ConsoleHandler", "java.util.logging.ConsoleHandler.level=ALL",
        ".level=INFO", "org.eclipse.paho.client.mqttv3.level=ALL")

    if ($script:composeDenemesi) {
        # Kuru çalıştırma hiçbir şeyi değiştirmez; E5/E7'nin kullanacağı komut yolunu önceden dener
        foreach ($a in @(@("--dry-run", "stop", "postgres"), @("--dry-run", "down"))) {
            $kod = Compose $a
            if ($kod -ne 0) { throw "docker compose kuru çalıştırması başarısız (çıkış kodu $kod); E5/E7 yapılamaz." }
        }
    }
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
