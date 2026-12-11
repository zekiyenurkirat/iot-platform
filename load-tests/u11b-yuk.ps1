<#
.SYNOPSIS
  U11b: yük ve ölçeklenebilirlik ölçümü (yalnızca veri hattı), tek betikle ve başında beklemeden.

.DESCRIPTION
  Ayrı bir compose projesinde (iot-yuk; -Deneme ile iot-yukdeneme) çalışır; demo diskleri hiç bağlanmaz.
  Demo yığını -v OLMADAN durdurulur, sonunda (hata olsa da) geri açılır. Veri SİLMEZ; test diskleri kalır.
  Her koşunun sonucu bittiği anda ozet.csv'ye eklenir; yarıda kalırsa yeniden çalıştırılınca biten koşular atlanır.
  Ölçüm boyunca bilgisayarın uyuması engellenir (güç ayarı değiştirilmez). akilli-ev'e dokunulmaz; yalnızca
  kaynak kullanımı okunup akilli-ev.csv'ye yazılır. Parola gerekmez: compose .env'i kendisi okur.

  Önkoşul: uygulama imajları derlenmiş (docker compose --profile sim build), demo ya da yük projesi dışında
  aynı adlı kapsayıcı yok.

.PARAMETER Deneme
  Betiğin çalıştığını görmek için küçük sayılarla kısa tur. Sonuçları ölçüm DEĞİLDİR.

.EXAMPLE
  .\load-tests\u11b-yuk.ps1 -Deneme
.EXAMPLE
  .\load-tests\u11b-yuk.ps1
#>
param([switch]$Deneme)

. (Join-Path $PSScriptRoot "..\scripts\ortak.ps1")
$ErrorActionPreference = "Continue"
$ci = [Globalization.CultureInfo]::InvariantCulture
$kok = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$envDosyasi = Join-Path $kok ".env"
$PROJE = if ($Deneme) { "iot-yukdeneme" } else { "iot-yuk" }
$klasor = Join-Path $kok ("docs\test-results\" + $(if ($Deneme) { "u11b-yuk-deneme" } else { "u11b-yuk" }))
$pgUser = Oku-Ayar "POSTGRES_USER" $envDosyasi; if (-not $pgUser) { $pgUser = "iot" }
$pgDb = Oku-Ayar "POSTGRES_DB" $envDosyasi; if (-not $pgDb) { $pgDb = "iotdb" }

if ($Deneme) {
    $A = @{ Basamaklar = @(50, 200); Adim = 0; EnCok = 0; Isinma = 10; Olcum = 20; Tekrar = 1; CanliHedef = 200
        BirikimMesaj = 5000; MukerrerSn = 20; CokmeSn = 60; CokmeAni = 20; DayanikSn = 90; DayanikPencere = 30 }
}
else {
    $A = @{ Basamaklar = @(50, 200, 500, 1000); Adim = 500; EnCok = 3000; Isinma = 30; Olcum = 180; Tekrar = 3; CanliHedef = 1000
        BirikimMesaj = 200000; MukerrerSn = 60; CokmeSn = 150; CokmeAni = 60; DayanikSn = 2700; DayanikPencere = 300 }
}

# ------------------------------------------------------------------ küçük yardımcılar
function Log([string]$m) {
    $satir = "{0}  {1}" -f (Get-Date -Format "HH:mm:ss"), $m
    Write-Host $satir
    Add-Content -LiteralPath (Join-Path $klasor "kosu.log") -Value $satir -Encoding UTF8
}
function Sayi($x) {
    if ($null -eq $x -or "$x" -eq "") { return "" }
    return ([double]::Parse([string]$x, $ci)).ToString("0.###", $ci)
}
function D($x) { if ("$x" -eq "") { return 0.0 }; return [double]::Parse([string]$x, $ci) }
function Dc([string[]]$argumanlar) {
    return @(& docker @(@("compose", "-f", "docker-compose.yml", "-f", "docker-compose.yuk.yml", "-p", $PROJE) + $argumanlar) 2>&1 |
            ForEach-Object { [string]$_ })
}
function Sql([string]$sorgu) {
    $cikti = @($sorgu | docker exec -i iot-postgres psql -v ON_ERROR_STOP=1 -U $pgUser -d $pgDb -tA -F ";" 2>&1 |
            ForEach-Object { [string]$_ } | Where-Object { $_ -ne "" })
    if ($LASTEXITCODE -ne 0) { throw "SQL hatası: $($cikti -join ' ')" }
    return $cikti
}
function Kuyruga-Ekle([string]$dosya, $nesne) {
    $nesne | Export-Csv -LiteralPath (Join-Path $klasor $dosya) -Append -NoTypeInformation -Encoding UTF8
}

# ------------------------------------------------------------------ Kafka, işleme örnekleri, kaynaklar
# Araç broker kapsayıcısında çalışır; brokerın bellek ayarını devralmasın diye küçük yığınla başlatılır
function Lag-Oku {
    $lag = [int64]0; $son = [int64]0; $uyeler = @{}; $atanan = 0
    $satirlar = docker exec -e KAFKA_HEAP_OPTS=-Xmx64m iot-kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --group iot-processing 2>$null
    foreach ($s in $satirlar) {
        $f = ([string]$s).Trim() -split '\s+'
        if ($f.Count -lt 7 -or $f[0] -ne "iot-processing") { continue }
        if ($f[4] -ne "-") { $son += [int64]$f[4] }
        if ($f[5] -ne "-") { $lag += [int64]$f[5] }
        if ($f[6] -ne "-") { $uyeler[$f[6]] = 1; $atanan++ }
    }
    return @{ Lag = $lag; Son = $son; Uye = $uyeler.Count; Atanan = $atanan }
}
function Ornekler {
    return @(docker ps --filter "label=com.docker.compose.project=$PROJE" --filter "label=com.docker.compose.service=processing" --format "{{.Names}}" | Sort-Object)
}
function Ornek-Ayarla([int]$n) {
    @(docker ps -aq --filter "label=com.docker.compose.project=$PROJE" --filter "label=com.docker.compose.service=processing" --filter "status=exited") |
        ForEach-Object { $null = docker rm $_ }
    if (@(Ornekler).Count -ne $n) { $null = Dc @("up", "-d", "--no-recreate", "--scale", "processing=$n", "processing") }
    $son = (Get-Date).AddSeconds(120)
    while ($true) {
        $calisan = @(Ornekler).Count
        if ($calisan -eq $n -and ($n -eq 0 -or (Lag-Oku).Uye -eq $n)) { break }
        if ((Get-Date) -gt $son) { throw "$n işleme örneği hazır olmadı (çalışan $calisan)" }
        Start-Sleep -Seconds 2
    }
}
function Mib([string]$metin) {
    if ($metin -notmatch '^\s*([0-9.]+)\s*([KMG]i?B|B)') { return 0.0 }
    $d = [double]::Parse($matches[1], $ci)
    switch -Regex ($matches[2]) { '^G' { return $d * 1024 } '^M' { return $d } '^[Kk]' { return $d / 1024 } default { return $d / 1048576 } }
}
# docker stats yalnızca okur. Proje kapsayıcıları bellek.csv'ye, akilli-ev akilli-ev.csv'ye yazılır
function Kaynak-Ornekle([string]$anahtar) {
    $zaman = [DateTime]::UtcNow.ToString("yyyy-MM-ddTHH:mm:ssZ")
    $toplam = 0.0
    foreach ($s in @(docker stats --no-stream --format "{{.Name}};{{.CPUPerc}};{{.MemUsage}}")) {
        $f = ([string]$s) -split ";"
        if ($f.Count -ne 3) { continue }
        $mib = Mib $f[2]
        $satir = [pscustomobject]@{ zaman = $zaman; anahtar = $anahtar; ad = $f[0]; cpu_yuzde = $f[1].TrimEnd('%'); bellek_mib = (Sayi $mib) }
        if ($f[0] -like "akilli*") { Kuyruga-Ekle "akilli-ev.csv" $satir }
        elseif ($f[0] -like "iot-*") { Kuyruga-Ekle "bellek.csv" $satir; $toplam += $mib }
    }
    return $toplam
}

# ------------------------------------------------------------------ veritabanı sayaçları ve durulma
function Konum {
    $f = (Sql "select coalesce((select max(id) from readings),0), coalesce((select max(id) from duplicate_events),0), coalesce((select max(id) from rejected_messages),0)") -split ";"
    return @{ Okuma = [int64]$f[0]; Mukerrer = [int64]$f[1]; Ret = [int64]$f[2] }
}
# Hat durdu: yeni satır gelmiyor ve LAG 0 (art arda iki kez)
function Durul([int]$enCok = 900) {
    $bas = Get-Date; $onceki = -1; $sabit = 0
    while ($true) {
        $n = (Konum).Okuma; $l = (Lag-Oku).Lag
        if ($n -eq $onceki -and $l -eq 0) { $sabit++ } else { $sabit = 0 }
        if ($sabit -ge 2) { return }
        if (((Get-Date) - $bas).TotalSeconds -gt $enCok) { throw "hat $enCok sn içinde durulmadı (LAG=$l)" }
        $onceki = $n; Start-Sleep -Seconds 3
    }
}

# Proje hazır: API sağlıklı (göçler bitmiş) ve alım servisi MQTT'ye abone (öncesinde gönderilen mesaj kaybolurdu)
function Bekle-Hazir {
    $son = (Get-Date).AddSeconds(240)
    while ($true) {
        $api = "$(docker inspect -f '{{.State.Health.Status}}' iot-query-api 2>$null)"
        $abone = [bool](Dc @("logs", "--no-color", "ingestion") | Where-Object { $_ -cmatch "abone olundu" })
        if ($api -eq "healthy" -and $abone) { return }
        if ((Get-Date) -gt $son) { throw "yük projesi hazır olmadı (api=$api, abone=$abone)" }
        Start-Sleep -Seconds 3
    }
}

function Demo-Bekle {
    $son = (Get-Date).AddSeconds(180)
    while ("$(docker inspect -f '{{.State.Health.Status}}' iot-query-api 2>$null)" -ne "healthy" -and (Get-Date) -lt $son) { Start-Sleep -Seconds 3 }
    return "$(docker inspect -f '{{.State.Health.Status}}' iot-query-api 2>$null)" -eq "healthy"
}

# ------------------------------------------------------------------ simülatör (aynı compose projesinde: tek saat)
$SIM = "$PROJE-sim"
function Sim-Sil {
    @(docker ps -aq --filter "label=com.docker.compose.project=$PROJE" --filter "label=com.docker.compose.service=simulator") |
        ForEach-Object { $null = docker rm -f $_ }
}
function Sim-Baslat([int64]$adet, [double]$hiz, [double]$mukerrer) {
    Sim-Sil
    $null = Dc @("run", "-d", "--name", $SIM, "simulator", "--devices=300", "--rate=$hiz", "--count=$adet",
        "--duplicate-rate=$mukerrer", "--anomaly-rate=0.01", "--drain-timeout=120", "--summary-file=/tmp/ozet.json")
    if (-not (docker ps -aq --filter "name=$SIM")) { throw "simülatör başlatılamadı" }
}
function Sim-Calisiyor { return "$(docker inspect -f '{{.State.Running}}' $SIM 2>$null)" -eq "true" }
function Sim-Ozeti {
    $gecici = Join-Path $env:TEMP "u11b-sim.json"
    Remove-Item -LiteralPath $gecici -ErrorAction SilentlyContinue
    $null = docker cp "$($SIM):/tmp/ozet.json" $gecici 2>&1
    if (-not (Test-Path -LiteralPath $gecici)) { throw "simülatör özeti okunamadı: $((docker logs --tail 5 $SIM 2>&1) -join ' ')" }
    $o = Get-Content -LiteralPath $gecici -Raw -Encoding UTF8 | ConvertFrom-Json
    Sim-Sil
    return $o
}

# ------------------------------------------------------------------ sonuç satırı
$ALANLAR = @("anahtar", "faz", "hedef_hiz", "ornek", "tekrar", "gonderilen_hiz", "yazilan_hiz", "p50_islenme_ms", "p95_islenme_ms",
    "p50_commit_ms", "p95_commit_ms", "p50_mqtt_alim_ms", "p50_kafka_isleme_ms", "lag_orta", "lag_gonderim_sonu", "lag_enbuyuk",
    "benzersiz_gonderilen", "yeni_satir", "kayip", "mukerrer_gonderilen", "tekrar_gonderim_kaydi", "yeniden_okuma_kaydi", "cift_satir",
    "negatif_gecikme", "reddedilen", "hata_satiri", "uyari_satiri", "durulma_sn", "doyum", "birikim", "bosaltma_sn", "bosaltma_hizi",
    "oldurulen", "kalan_ornek", "oldurulen_durumu", "yeniden_dagitim_sn", "p95_ilk_pencere_ms", "p95_son_pencere_ms",
    "bellek_ilk_mib", "bellek_son_mib", "bellek_enbuyuk_mib")
function Yeni-Satir {
    $h = [ordered]@{}
    foreach ($a in $ALANLAR) { $h[$a] = "" }
    return $h
}
function Sonuclar {
    $yol = Join-Path $klasor "ozet.csv"
    if (Test-Path -LiteralPath $yol) { return @(Import-Csv -LiteralPath $yol -Encoding UTF8) }
    return @()
}
function Bitti-Mi([string]$anahtar) { return [bool](Sonuclar | Where-Object { $_.anahtar -eq $anahtar }) }

function Gecikme-Olc($satir, [int64]$sonrasi, [int]$isinma, [int]$olcum) {
    $f = (Sql @"
WITH k AS (SELECT received_at r, measured_at m, kafka_timestamp kt, pg_xact_commit_timestamp(xmin) c FROM readings WHERE id > $sonrasi),
w AS (SELECT min(m) + interval '$isinma seconds' bas FROM k),
p AS (SELECT k.* FROM k, w WHERE k.m >= w.bas AND k.m < w.bas + interval '$olcum seconds')
SELECT round((SELECT count(*) FROM k, w WHERE k.r >= w.bas AND k.r < w.bas + interval '$olcum seconds')::numeric / $olcum, 1),
 percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM r - m)::float8) * 1000,
 percentile_cont(0.95) WITHIN GROUP (ORDER BY extract(epoch FROM r - m)::float8) * 1000,
 percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM c - m)::float8) * 1000,
 percentile_cont(0.95) WITHIN GROUP (ORDER BY extract(epoch FROM c - m)::float8) * 1000,
 percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM kt - m)::float8) * 1000,
 percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM r - kt)::float8) * 1000,
 (SELECT count(*) FROM k WHERE r < m OR c < m)
FROM p;
"@) -split ";"
    $satir.yazilan_hiz = Sayi $f[0]; $satir.p50_islenme_ms = Sayi $f[1]; $satir.p95_islenme_ms = Sayi $f[2]
    $satir.p50_commit_ms = Sayi $f[3]; $satir.p95_commit_ms = Sayi $f[4]; $satir.p50_mqtt_alim_ms = Sayi $f[5]
    $satir.p50_kafka_isleme_ms = Sayi $f[6]; $satir.negatif_gecikme = $f[7]
}
function Kayip-Olc($satir, $once, $ozet) {
    $f = (Sql @"
SELECT (SELECT count(*) FROM readings WHERE id > $($once.Okuma)),
 (SELECT count(*) - count(DISTINCT event_id) FROM readings WHERE id > $($once.Okuma)),
 (SELECT count(*) FROM duplicate_events WHERE id > $($once.Mukerrer) AND cause = 'TEKRAR_GONDERIM'),
 (SELECT count(*) FROM duplicate_events WHERE id > $($once.Mukerrer) AND cause = 'YENIDEN_OKUMA'),
 (SELECT count(*) FROM rejected_messages WHERE id > $($once.Ret));
"@) -split ";"
    $satir.benzersiz_gonderilen = $ozet.uniqueSent; $satir.mukerrer_gonderilen = $ozet.duplicateSent
    $satir.yeni_satir = $f[0]; $satir.cift_satir = $f[1]; $satir.tekrar_gonderim_kaydi = $f[2]
    $satir.yeniden_okuma_kaydi = $f[3]; $satir.reddedilen = $f[4]
    $satir.kayip = [int64]$ozet.uniqueSent - [int64]$f[0]
}
function Log-Say($satir, [string]$baslangic) {
    $log = Dc @("logs", "--no-color", "--since", $baslangic, "processing", "ingestion")
    $satir.hata_satiri = @($log | Where-Object { $_ -cmatch " ERROR " }).Count
    $satir.uyari_satiri = @($log | Where-Object { $_ -cmatch " WARN " }).Count
}

# ------------------------------------------------------------------ tek koşu (sabit hız)
function Kosu([string]$anahtar, [string]$faz, [int]$hiz, [int]$ornek, [int]$tekrar, [int]$isinma, [int]$olcum,
    [double]$mukerrer = 0, [int]$oldurAni = 0) {
    if (Bitti-Mi $anahtar) { Log "atlandı (ozet.csv'de var): $anahtar"; return }
    Log "koşu $anahtar  hedef=$hiz/sn  örnek=$ornek"
    Ornek-Ayarla $ornek
    Durul
    $once = Konum
    $basi = [DateTime]::UtcNow.ToString("yyyy-MM-ddTHH:mm:ssZ")
    $satir = Yeni-Satir
    $satir.anahtar = $anahtar; $satir.faz = $faz; $satir.hedef_hiz = $hiz; $satir.ornek = $ornek; $satir.tekrar = $tekrar
    Sim-Baslat ([int64]$hiz * ($isinma + $olcum)) $hiz $mukerrer
    $saat = [Diagnostics.Stopwatch]::StartNew()
    $lagler = New-Object System.Collections.Generic.List[double]
    $bellekler = New-Object System.Collections.Generic.List[double]
    $sonKaynak = -1000.0; $oldurme = -1.0
    while ((Sim-Calisiyor) -or ($oldurme -ge 0 -and $satir.yeniden_dagitim_sn -eq "" -and $saat.Elapsed.TotalSeconds - $oldurme -lt 150)) {
        $t = $saat.Elapsed.TotalSeconds
        $l = Lag-Oku
        if (Sim-Calisiyor) { $lagler.Add($l.Lag) }
        Kuyruga-Ekle "lag.csv" ([pscustomobject]@{ anahtar = $anahtar; saniye = (Sayi $t); lag = $l.Lag; uye = $l.Uye })
        if ($t - $sonKaynak -ge 30) { $bellekler.Add((Kaynak-Ornekle $anahtar)); $sonKaynak = $t }
        if ($oldurAni -gt 0 -and $oldurme -lt 0 -and $t -ge $oldurAni) {
            $kurban = (Ornekler)[1]
            $null = docker kill $kurban
            $oldurme = $saat.Elapsed.TotalSeconds
            $satir.oldurulen = $kurban; $satir.kalan_ornek = @(Ornekler).Count
            Log "  docker kill $kurban -> çalışan örnek: $($satir.kalan_ornek) ($((Ornekler) -join ', '))"
        }
        elseif ($oldurme -ge 0 -and $satir.yeniden_dagitim_sn -eq "" -and $l.Uye -eq ($ornek - 1) -and $l.Atanan -eq 3) {
            $satir.yeniden_dagitim_sn = Sayi ($t - $oldurme)
            Log "  bölümler kalan $($l.Uye) örneğe dağıtıldı: $($satir.yeniden_dagitim_sn) sn sonra"
        }
        if ($t -gt 3 * ($isinma + $olcum) + 900) { throw "simülatör bitmedi" }
        Start-Sleep -Seconds 5
    }
    $ozet = Sim-Ozeti
    $bekleme = [Diagnostics.Stopwatch]::StartNew()
    Durul
    $satir.durulma_sn = Sayi $bekleme.Elapsed.TotalSeconds
    if ($oldurme -ge 0) {
        $satir.oldurulen_durumu = "$(docker inspect -f '{{.State.Status}} yeniden_baslama={{.RestartCount}}' $satir.oldurulen 2>$null)"
    }
    $satir.gonderilen_hiz = Sayi (([double]$ozet.uniqueSent + [double]$ozet.duplicateSent) / [double]$ozet.durationSeconds)
    if ($lagler.Count) {
        $satir.lag_orta = Sayi ($lagler | Measure-Object -Average).Average
        $satir.lag_enbuyuk = Sayi ($lagler | Measure-Object -Maximum).Maximum
        $satir.lag_gonderim_sonu = Sayi $lagler[$lagler.Count - 1]
    }
    if ($bellekler.Count) {
        $satir.bellek_ilk_mib = Sayi $bellekler[0]; $satir.bellek_son_mib = Sayi $bellekler[$bellekler.Count - 1]
        $satir.bellek_enbuyuk_mib = Sayi ($bellekler | Measure-Object -Maximum).Maximum
    }
    Gecikme-Olc $satir $once.Okuma $isinma $olcum
    Kayip-Olc $satir $once $ozet
    Log-Say $satir $basi
    # Doyum: gönderim hedefin %95'inin ya da yazma gönderimin %95'inin altında, veya birikim büyüyor (2 sn'lik yükten fazla)
    $orta = if ($lagler.Count) { $lagler[[int][math]::Floor($lagler.Count / 2)] } else { 0 }
    $sonLag = D $satir.lag_gonderim_sonu
    $doydu = (D $satir.gonderilen_hiz) -lt 0.95 * $hiz -or (D $satir.yazilan_hiz) -lt 0.95 * (D $satir.gonderilen_hiz) -or ($sonLag -gt 2 * $hiz -and $sonLag -gt $orta)
    # Mükerrerli koşuda gönderilen hız kopyaları da sayar, çökmeli koşuda bölüm bilerek bekler: ölçüt uygulanmaz
    $satir.doyum = if ($faz -eq "mukerrer" -or $faz -eq "cokme") { "-" } elseif ($doydu) { "evet" } else { "hayir" }
    if ($faz -eq "dayaniklilik") {
        foreach ($x in @(@("p95_ilk_pencere_ms", "(SELECT min(measured_at) FROM readings WHERE id > $($once.Okuma))"),
                @("p95_son_pencere_ms", "(SELECT max(measured_at) - interval '$($A.DayanikPencere) seconds' FROM readings WHERE id > $($once.Okuma))"))) {
            $satir[$x[0]] = Sayi (Sql "SELECT percentile_cont(0.95) WITHIN GROUP (ORDER BY extract(epoch FROM received_at - measured_at)::float8) * 1000 FROM readings WHERE id > $($once.Okuma) AND measured_at >= $($x[1]) AND measured_at < $($x[1]) + interval '$($A.DayanikPencere) seconds'")
        }
    }
    Kuyruga-Ekle "ozet.csv" ([pscustomobject]$satir)
    Log ("  yazılan/sn={0} p95={1} ms commit_p95={2} ms LAG_sonu={3} kayıp={4} çift={5} doyum={6}" -f $satir.yazilan_hiz,
        $satir.p95_islenme_ms, $satir.p95_commit_ms, $satir.lag_gonderim_sonu, $satir.kayip, $satir.cift_satir, $satir.doyum)
}

# ------------------------------------------------------------------ birikim boşaltma: yalnızca işleme kapasitesi
function Birikim([string]$anahtar, [int]$ornek, [int]$sira, [int]$doldurmaHizi) {
    if (Bitti-Mi $anahtar) { Log "atlandı (ozet.csv'de var): $anahtar"; return }
    Log "koşu $anahtar  $($A.BirikimMesaj) mesaj biriktirilip $ornek örnekle boşaltılacak"
    Ornek-Ayarla 0
    $once = Konum
    $basi = [DateTime]::UtcNow.ToString("yyyy-MM-ddTHH:mm:ssZ")
    Sim-Baslat $A.BirikimMesaj $doldurmaHizi 0
    while (Sim-Calisiyor) { $null = Kaynak-Ornekle $anahtar; Start-Sleep -Seconds 20 }
    $ozet = Sim-Ozeti
    # Alım servisi MQTT'de bekleyenleri Kafka'ya aktarmayı bitirsin: konu sonu art arda üç kez aynı
    $onceki = -1; $sabit = 0; $son = (Get-Date).AddSeconds(900)
    while ($sabit -lt 3) {
        $l = Lag-Oku
        if ($l.Son -eq $onceki) { $sabit++ } else { $sabit = 0 }
        $onceki = $l.Son
        if ((Get-Date) -gt $son) { throw "Kafka'ya aktarım bitmedi" }
        Start-Sleep -Seconds 3
    }
    $birikim = (Lag-Oku).Lag
    Log "  biriken (LAG): $birikim"
    $saat = [Diagnostics.Stopwatch]::StartNew()
    Ornek-Ayarla $ornek
    Durul 1800
    $satir = Yeni-Satir
    $satir.anahtar = $anahtar; $satir.faz = "birikim"; $satir.ornek = $ornek; $satir.tekrar = $sira
    $satir.birikim = $birikim; $satir.durulma_sn = Sayi $saat.Elapsed.TotalSeconds
    $sure = Sql "SELECT extract(epoch FROM max(received_at) - min(received_at)) FROM readings WHERE id > $($once.Okuma)"
    $satir.bosaltma_sn = Sayi $sure
    Kayip-Olc $satir $once $ozet
    if ((D $satir.bosaltma_sn) -gt 0) { $satir.bosaltma_hizi = Sayi ((D $satir.yeni_satir) / (D $satir.bosaltma_sn)) }
    Log-Say $satir $basi
    Kuyruga-Ekle "ozet.csv" ([pscustomobject]$satir)
    Log "  boşaltma: $($satir.bosaltma_sn) sn, $($satir.bosaltma_hizi) satır/sn, kayıp=$($satir.kayip)"
}

# ------------------------------------------------------------------ akış
New-Item -ItemType Directory -Force -Path $klasor | Out-Null
Push-Location $kok
$cikis = 0
$uyku = Add-Type -Name Guc -Namespace Yuk -PassThru -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint esFlags);'
$demoSayim = "select (select count(*) from readings)||' '||(select count(*) from alarms)||' '||(select count(*) from duplicate_events)||' '||(select count(*) from rejected_messages)"
$demoOnce = Join-Path $klasor "demo-once.txt"
try {
    Log "=== U11b $(if ($Deneme) { 'DENEME (ölçüm değil)' } else { 'ölçüm' }) başlıyor; proje $PROJE ==="
    Add-Type -AssemblyName System.Windows.Forms
    $fis = "$([System.Windows.Forms.SystemInformation]::PowerStatus.PowerLineStatus)"
    if ($fis -ne "Online") {
        if (-not $Deneme) { throw "bilgisayar fişe takılı değil (güç durumu: $fis)" }
        Log "uyarı: fişe takılı görünmüyor ($fis)"
    }
    # ES_CONTINUOUS | ES_SYSTEM_REQUIRED | ES_DISPLAY_REQUIRED. Modern Standby'da ekran kapanınca bekleme moduna
    # geçilebildiği için ekran da açık tutulur. İkinci çağrı önceki durumu döndürür: etkin olduğu böyle görülür
    $null = $uyku::SetThreadExecutionState([uint32]2147483651)
    $etkin = $uyku::SetThreadExecutionState([uint32]2147483651)
    Log "uyku engeli (sistem ve ekran): $(if ($etkin -eq [uint32]2147483651) { 'etkin' } else { 'DOĞRULANAMADI' })"

    # Demo açık, durdurulmuş ya da hiç yok olabilir. İlk çalıştırmada açılır (sayım ve yedek için); sonra kapsayıcıları
    # kaldırılır: durdurulmuş kapsayıcı da adını tutar ve yük projesi aynı adlarla açılamaz
    if (-not (Test-Path -LiteralPath $demoOnce)) {
        $null = docker compose up -d 2>&1
        if (-not (Demo-Bekle)) { throw "demo yığını açılamadı; ölçüm başlamadı" }
        Set-Content -LiteralPath $demoOnce -Value (Sql $demoSayim) -Encoding ASCII
        $yedek = Join-Path $env:USERPROFILE "iot-yedek"
        New-Item -ItemType Directory -Force -Path $yedek | Out-Null
        $ad = "iotdb-u11b-oncesi-{0}.dump" -f (Get-Date -Format "yyyyMMdd-HHmmss")
        $null = docker exec iot-postgres pg_dump -U $pgUser -Fc -f /tmp/u11b.dump $pgDb
        if ($LASTEXITCODE -ne 0) { throw "demo yedeği alınamadı" }
        $null = docker cp "iot-postgres:/tmp/u11b.dump" (Join-Path $yedek $ad)
        Log "demo yedeği: iot-yedek\$ad ($((Get-Item (Join-Path $yedek $ad)).Length) bayt); satır sayıları: $(Get-Content $demoOnce)"
    }
    if (docker ps -aq --filter "label=com.docker.compose.project=iot-platform") {
        $null = docker compose down 2>&1
        Log "demo yığını durduruldu ve kapsayıcıları kaldırıldı (docker compose down; -v yok)"
    }

    Sim-Sil
    $null = Dc @("up", "-d")
    Bekle-Hazir
    Log "$PROJE ayakta; track_commit_timestamp=$(Sql 'show track_commit_timestamp')"
    if ((Sql "show track_commit_timestamp") -ne "on") { throw "track_commit_timestamp açık değil" }

    # 1) Hız basamakları, 1 örnek
    $hizlar = @($A.Basamaklar)
    if ($A.Adim -gt 0) { for ($h = $hizlar[-1] + $A.Adim; $h -le $A.EnCok; $h += $A.Adim) { $hizlar += $h } }
    foreach ($h in $hizlar) {
        foreach ($i in 1..$A.Tekrar) { Kosu "basamak-$h-t$i" "basamak" $h 1 $i $A.Isinma $A.Olcum }
        $bu = @(Sonuclar | Where-Object { $_.faz -eq "basamak" -and [int]$_.hedef_hiz -eq $h })
        if (@($bu | Where-Object { $_.doyum -eq "evet" }).Count -gt $bu.Count / 2) { Log "doyum: $h/sn; daha yüksek basamak denenmiyor"; break }
    }
    $tamam = @(Sonuclar | Where-Object { $_.faz -eq "basamak" } | Group-Object hedef_hiz |
            Where-Object { @($_.Group | Where-Object { $_.doyum -eq "evet" }).Count -le $_.Count / 2 } | ForEach-Object { [int]$_.Name } | Sort-Object)
    $S = if ($tamam.Count) { $tamam[-1] } else { $hizlar[0] }
    Log "sürdürülebilen en yüksek basamak: $S/sn"

    # 2A) Canlı: aynı hızda 1 ve 3 örnek
    foreach ($h in @(@($A.CanliHedef, $S) | Sort-Object -Unique)) {
        foreach ($n in 1, 3) { foreach ($i in 1..$A.Tekrar) { Kosu "canli-$h-o$n-t$i" "canli" $h $n $i $A.Isinma $A.Olcum } }
    }
    # 2B) Birikim boşaltma: 1-3-1 (tablo büyüdükçe oluşan sapma görülsün)
    $doldur = [math]::Min([math]::Max($S, 500), 2000)
    $sira = 0
    foreach ($n in 1, 3, 1) { $sira++; Birikim "birikim-$sira-o$n" $n $sira $doldur }
    # Mükerrerli ve ani çökmeli koşular, 3 örnek
    $orta = [math]::Min(500, $S)
    Kosu "mukerrer-o3" "mukerrer" $orta 3 1 5 ($A.MukerrerSn - 5) 0.1
    Kosu "cokme-o3" "cokme" $orta 3 1 5 ($A.CokmeSn - 5) 0 $A.CokmeAni
    # 3) Kısa dayanıklılık koşusu: en yüksek hızın yarısı, 1 örnek
    Kosu "dayaniklilik" "dayaniklilik" ([math]::Max(1, [int][math]::Floor($S / 2))) 1 1 $A.Isinma ($A.DayanikSn - $A.Isinma)
    Log "bütün koşular tamam"
}
catch { Log "DURDU: $($_.Exception.Message)  (satır $($_.InvocationInfo.ScriptLineNumber)); yeniden çalıştırınca kaldığı yerden sürer"; $cikis = 2 }
finally {
    Sim-Sil
    $null = Dc @("down")
    Log "$PROJE durduruldu (-v yok); diskleri: $((docker volume ls -q | Where-Object { $_ -like "$($PROJE)_*" }) -join ', ')"
    $null = docker compose up -d 2>&1
    $null = Demo-Bekle
    $simdi = Sql $demoSayim
    $onceki = if (Test-Path -LiteralPath $demoOnce) { "$(Get-Content -LiteralPath $demoOnce)" } else { "" }
    Log "demo yığını geri açıldı; satır sayıları önce=[$onceki] şimdi=[$simdi] aynı=$($onceki -eq "$simdi")"
    $null = $uyku::SetThreadExecutionState([uint32]2147483648)
    $py = Join-Path $env:LOCALAPPDATA "Python\bin\python.exe"
    if (Test-Path -LiteralPath $py) { & $py -X utf8 (Join-Path $PSScriptRoot "u11b-grafik.py") $klasor 2>&1 | ForEach-Object { Log ([string]$_) } }
    Pop-Location
}
exit $cikis
