<#
.SYNOPSIS
  U11 kanıtı: "docker compose up -d" ile ayağa kalkan yığında servisler, portlar, bellek sınırları, imaj içeriği,
  uçtan uca akış, HTTPS API, MQTT TLS ve web arayüzü. Her kontrolde beklenen, gerçek ve GEÇTİ/KALDI yazar.

.DESCRIPTION
  Ön koşul: yığın açık (docker compose up -d). Veri SİLMEZ. Uçtan uca bölümü veritabanına 500 okuma EKLER
  (-SatirEklemeden ile atlanır). Ayrı bir compose projesi denetleniyorsa -Proje verilir (ör. iot-temiz).
  Parolalar yalnızca compose'un kendisi tarafından .env'den okunur; bu betik ekrana ve dosyaya yazmaz.
  Sonuç: docs\test-results\u11-loglar\sonuc.txt (var olanın üzerine yazılmaz). CA'nın Windows güven deposunda
  olması gerekmez: bağlantılar certs\ca.crt dosyasıyla doğrulanır.

.PARAMETER IlkKalandaDur
  Bir bölümde KALDI olursa sonraki bölümler çalıştırılmaz.

.EXAMPLE
  .\scripts\u11-compose-testleri.ps1
#>
param([string]$Proje = "", [switch]$SatirEklemeden, [switch]$IlkKalandaDur)

. (Join-Path $PSScriptRoot "kanit-ortak.ps1")
. (Join-Path $PSScriptRoot "ortak.ps1")
# docker compose ilerleme bilgisini stderr'e yazar; PowerShell 5.1 bunu hata saymasın (sonuçlar tek tek denetlenir)
$ErrorActionPreference = "Continue"
$logKlasoru = Join-Path $kok "docs\test-results\u11-loglar"
$JAVA_SERVISLERI = @("ingestion", "processing", "query-api")

function Dc([string[]]$argumanlar) {
    $on = @("compose")
    if ($Proje) { $on += @("-p", $Proje) }
    return @(& docker @($on + $argumanlar) 2>&1 | ForEach-Object { [string]$_ })
}

# Yalnızca BU compose projesinin kapsayıcıları: başka projelerin aynı adlı servisleri sayılmaz
function Kapsayicilar([string]$servis) {
    return @(docker ps -a --filter "label=com.docker.compose.service=$servis" --filter "label=com.docker.compose.project=$($script:projeAdi)" --format "{{.Names}}" 2>$null)
}

function Incele([string]$kapsayici, [string]$bicim) { return "$(docker inspect -f $bicim $kapsayici 2>$null)".Trim() }

# ------------------------------------------------------------------ S: servisler
function Test-S {
    Baslik "S: tek komutla ayağa kalkan servisler"
    foreach ($s in @("mosquitto", "kafka", "postgres", "ingestion", "processing", "query-api", "web-ui")) {
        $k = @(Kapsayicilar $s)
        $durum = @($k | ForEach-Object { Incele $_ "{{.State.Status}}{{if .State.Health}}/{{.State.Health.Status}}{{end}}" }) -join ", "
        $tamam = $k.Count -ge 1 -and @($durum -split ", " | Where-Object { $_ -notin @("running", "running/healthy") }).Count -eq 0
        Kontrol "S" "$s çalışıyor" "running" $(if ($durum) { $durum } else { "yok" }) $tamam
    }
    foreach ($s in @("kafka-init", "db-roles", "flyway")) {
        $k = @(Kapsayicilar $s)
        $durum = @($k | ForEach-Object { Incele $_ "{{.State.Status}} {{.State.ExitCode}}" }) -join ", "
        Kontrol "S" "$s bir kez çalışıp bitti" "exited 0" $durum ($durum -eq "exited 0")
    }
    Test-Sonucu "S"
}

# ------------------------------------------------------------------ P: portlar
function Test-P {
    Baslik "P: yayımlanan portlar .env'dekiler ve yalnızca 127.0.0.1"
    foreach ($x in @(@("mosquitto", "8883/tcp", "MQTT_HOST_PORT"), @("postgres", "5432/tcp", "POSTGRES_HOST_PORT"),
            @("query-api", "8443/tcp", "API_HOST_PORT"), @("web-ui", "8080/tcp", "WEB_HOST_PORT"))) {
        $y = "$(docker port (@(Kapsayicilar $x[0])[0]) $x[1] 2>$null)".Trim()
        $beklenen = "127.0.0.1:" + (Oku-Env $x[2])
        Kontrol "P" "$($x[0]) $($x[1])" $beklenen $y ($y -eq $beklenen)
    }
    $acik = @(foreach ($s in @("mosquitto", "kafka", "postgres", "query-api", "web-ui", "ingestion", "processing")) {
            foreach ($k in @(Kapsayicilar $s)) { docker port $k 2>$null | Where-Object { $_ -and $_ -notmatch "-> 127\.0\.0\.1:" } } })
    Kontrol "P" "127.0.0.1 dışında yayımlanan port" 0 $acik.Count ($acik.Count -eq 0)
    foreach ($s in @("ingestion", "processing")) {
        $n = @(docker port (@(Kapsayicilar $s)[0]) 2>$null).Count
        Kontrol "P" "$s port yayımlamıyor" 0 $n ($n -eq 0)
    }
    Test-Sonucu "P"
}

# ------------------------------------------------------------------ B: bellek (N6)
function Test-B {
    Baslik "B: bellek sınırları ve ölçülen kullanım (N6: yaklaşık 7,6 GiB)"
    $hepsi = @(foreach ($s in @("mosquitto", "kafka", "postgres", "ingestion", "processing", "query-api", "web-ui")) { Kapsayicilar $s })
    foreach ($k in $hepsi) {
        $mb = [long](Incele $k "{{.HostConfig.Memory}}") / 1MB
        Kontrol "B" "$k bellek sınırı" "> 0" "$mb MB" ($mb -gt 0)
    }
    foreach ($s in $JAVA_SERVISLERI) {
        $komut = Incele @(Kapsayicilar $s)[0] "{{json .Config.Entrypoint}}"
        Kontrol "B" "$s JVM sınırı" "-Xmx256m" $komut ($komut -match "-Xmx256m")
    }
    $toplam = 0.0
    foreach ($satir in @(docker stats --no-stream --format "{{.Name}}|{{.MemUsage}}" $hepsi)) {
        Yaz ("    " + $satir)
        $m = [regex]::Match($satir, "\|([\d.]+)(KiB|MiB|GiB)")
        if ($m.Success) {
            $v = [double]::Parse($m.Groups[1].Value, [Globalization.CultureInfo]::InvariantCulture)
            switch ($m.Groups[2].Value) { "KiB" { $toplam += $v / 1024 } "MiB" { $toplam += $v } "GiB" { $toplam += $v * 1024 } }
        }
    }
    Kontrol "B" "ölçülen toplam bellek" "< 7782 MiB (7,6 GiB)" ("{0:N0} MiB" -f $toplam) ($toplam -gt 0 -and $toplam -lt 7782)
    Test-Sonucu "B"
}

# ------------------------------------------------------------------ G: imajlarda gizli dosya yok
function Test-G {
    Baslik "G: imajlarda yalnızca uygulama (.env, sertifika ve anahtar yok)"
    foreach ($i in @("ingestion", "processing", "query-api", "simulator")) {
        $dosyalar = "$(docker run --rm --entrypoint sh "iot-platform/$($i):local" -c 'ls -A /app; find / -name .env -o -name ca.key -o -name \*.p12 2>/dev/null | head -5')".Trim()
        Kontrol "G" "$i imajı" "app.jar" $dosyalar ($dosyalar -eq "app.jar")
    }
    Test-Sonucu "G"
}

# ------------------------------------------------------------------ A: API (HTTPS) ve web arayüzü
function Test-A {
    Baslik "A: HTTPS API, MQTT TLS ve web arayüzü (bilgisayardan)"
    $api = Oku-Env "API_HOST_PORT"; $web = Oku-Env "WEB_HOST_PORT"
    $ca = Join-Path $kok "certs\ca.crt"
    $kod = "$(curl.exe -s -o NUL -w '%{http_code}' --ssl-no-revoke --cacert $ca "https://127.0.0.1:$api/api/devices")"
    Kontrol "A" "API HTTPS, belirteçsiz (proje CA'sıyla doğrulanır)" 401 $kod ($kod -eq "401")
    $kod = "$(curl.exe -s -o NUL -w '%{http_code}' "http://127.0.0.1:$api/api/devices")"
    Kontrol "A" "API şifresiz HTTP" "200 değil" $kod ($kod -ne "200")
    $hedef = "127.0.0.1:" + (Oku-Env "MQTT_HOST_PORT")
    $r = @("" | & (OpenSsl-Yolu) s_client -connect $hedef -CAfile $ca -verify_return_error -verify_hostname localhost 2>$null) -join " "
    $m = [regex]::Match($r, "Verify return code: \d+ \([^)]*\)").Value
    Kontrol "A" "broker TLS (CA ve ad doğrulaması)" "Verify return code: 0" $m ($m -match "code: 0 ")
    $y = Invoke-WebRequest -Uri "http://localhost:$web/" -UseBasicParsing -TimeoutSec 15
    Kontrol "A" "web arayüzü http://localhost:$web" 200 $y.StatusCode ($y.StatusCode -eq 200)
    $csp = [string]$y.Headers["Content-Security-Policy"]
    Kontrol "A" "CSP: bağlantı yalnızca bu bilgisayardaki API'ye" "connect-src 'self' https://127.0.0.1:*" $csp ($csp -match "connect-src 'self' https://127\.0\.0\.1:\*;")
    $js = [regex]::Match($y.Content, 'src="(/assets/[^"]+\.js)"').Groups[1].Value
    $icerik = (Invoke-WebRequest -Uri "http://localhost:$web$js" -UseBasicParsing -TimeoutSec 15).Content
    Kontrol "A" "arayüz API adresi" "https://127.0.0.1:$api" $(if ($icerik.Contains("https://127.0.0.1:$api")) { "https://127.0.0.1:$api" } else { "yok" }) $icerik.Contains("https://127.0.0.1:$api")
    $cors = "$(curl.exe -s -D - -o NUL --ssl-no-revoke --cacert $ca -X OPTIONS -H "Origin: http://localhost:$web" -H 'Access-Control-Request-Method: GET' "https://127.0.0.1:$api/api/devices")"
    $izin = [regex]::Match($cors, "(?i)access-control-allow-origin:\s*(\S+)").Groups[1].Value
    Kontrol "A" "CORS: izinli kaynak" "http://localhost:$web" $izin ($izin -eq "http://localhost:$web")
    Test-Sonucu "A"
}

# ------------------------------------------------------------------ U: uçtan uca
function Say-Okuma {
    return [long]("$(docker exec (@(Kapsayicilar 'postgres')[0]) psql -U (Oku-Env 'POSTGRES_USER') -d (Oku-Env 'POSTGRES_DB') -tAc 'select count(*) from readings')".Trim())
}

function Test-U {
    Baslik "U: simülatör (compose servisi) -> MQTT -> alım -> Kafka -> işleme -> PostgreSQL"
    $once = Say-Okuma
    $cikti = Dc @("--profile", "sim", "run", "--rm", "-T", "simulator", "--count=500", "--rate=50", "--duplicate-rate=0.1")
    $ozet = @($cikti | Where-Object { $_ -match "benzersiz|mükerrer|onay|sonuç" })
    $ozet | ForEach-Object { Yaz ("    " + $_) }
    $son = (Get-Date).AddSeconds(60)
    do { Start-Sleep -Seconds 2; $simdi = Say-Okuma } while ($simdi - $once -lt 500 -and (Get-Date) -lt $son)
    Start-Sleep -Seconds 5
    $simdi = Say-Okuma
    Kontrol "U" "veritabanına eklenen okuma = gönderilen benzersiz" 500 ($simdi - $once) (($simdi - $once) -eq 500)
    Test-Sonucu "U"
}

New-Item -ItemType Directory -Force -Path $logKlasoru | Out-Null
$rapor = Yeni-Sonuc-Yolu $logKlasoru
$cikisKodu = 0
Push-Location $kok
try {
    # -Proje verilmediyse compose'un bu klasör için kullandığı ad
    $script:projeAdi = if ($Proje) { $Proje } else { ("$(docker compose config --format json 2>$null)" | ConvertFrom-Json).name }
    if (-not $script:projeAdi) { throw "compose proje adı okunamadı" }
    Yaz "  compose projesi: $($script:projeAdi)"
    $bolumler = @("S", "P", "B", "G", "A")
    if (-not $SatirEklemeden) { $bolumler += "U" }
    foreach ($ad in $bolumler) {
        if ($IlkKalandaDur -and @($script:sonuclar | Where-Object { -not $_.Gecti }).Count -gt 0) {
            Yaz "$ad ÇALIŞTIRILMADI: önceki bir bölüm KALDI (-IlkKalandaDur)" "Yellow"
            continue
        }
        try { & "Test-$ad" }
        catch { Kontrol $ad "test beklenmeyen hatayla kesildi" "hatasız" $_.Exception.Message $false; Test-Sonucu $ad }
    }
}
finally {
    $kalan = @($script:sonuclar | Where-Object { -not $_.Gecti }).Count
    Baslik "ÖZET"
    Yaz ("  kontrol: {0}, geçen: {1}, kalan: {2}" -f $script:sonuclar.Count, ($script:sonuclar.Count - $kalan), $kalan)
    foreach ($k in @($script:sonuclar | Where-Object { -not $_.Gecti })) { Yaz "  kaldı: $($k.Test) - $($k.Ad)" "Red" }
    if ($kalan -gt 0) { $cikisKodu = 1 }
    Set-Content -LiteralPath $rapor -Value $script:cikti -Encoding UTF8
    Yaz ("  yazıldı: " + $rapor.Substring($kok.Length + 1))
    Pop-Location
}
exit $cikisKodu
