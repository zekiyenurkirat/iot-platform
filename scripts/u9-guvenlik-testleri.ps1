<#
.SYNOPSIS
  U9 kanıtı: ağ, MQTT (TLS, kimlik, ACL), HTTPS, sertifika ad kısıtlaması, giriş deneme sınırı, veritabanı rolleri
  ve eksik ayar denetimi. Her kontrolde beklenen, gerçek ve GEÇTİ/KALDI yazar.

.DESCRIPTION
  Ön koşullar: yığın açık (docker compose up -d), API açık (.\scripts\run-query-api.ps1), CA Windows güven deposunda
  (README), JAVA_HOME gerekmez. Veri SİLMEZ ve veritabanına satır EKLEMEZ. MQTT ACL denemeleri "sensors/u9-deneme/..."
  konusuna geçersiz bir mesaj gönderir; veri alım servisi açıksa onu reddedip loglar (veritabanına yazılmaz).
  Deneme sınırı bölümü "viewer" hesabını yaklaşık 1 dakika engeller ve engelin kalkmasını bekler.

  Parolalar .env'den yalnızca bellekte okunur; ekrana ve dosyaya yazılmaz. Sonuç:
  docs\test-results\u9-loglar\sonuc.txt (var olanın üzerine yazılmaz).

.PARAMETER IlkKalandaDur
  Bir bölümde KALDI olursa sonraki bölümler çalıştırılmaz (gizlilik denetimi ve özet yine yazılır).

.EXAMPLE
  .\scripts\u9-guvenlik-testleri.ps1
#>
param([int]$ApiPortu = 8443, [switch]$IlkKalandaDur)

. (Join-Path $PSScriptRoot "kanit-ortak.ps1")
. (Join-Path $PSScriptRoot "ortak.ps1")
$logKlasoru = Join-Path $kok "docs\test-results\u9-loglar"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$Adres = "https://127.0.0.1:$ApiPortu"

# Programı çalıştırır; stdin kapatılır; çıkış kodu ve (stdout+stderr) çıktısını döndürür
function Yakala([string]$program, [string[]]$argumanlar, [hashtable]$ortam = @{}) {
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $program
    $psi.Arguments = ($argumanlar | ForEach-Object { Tirnakli $_ }) -join " "
    $psi.UseShellExecute = $false
    $psi.CreateNoWindow = $true
    $psi.RedirectStandardInput = $true
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8
    $psi.StandardErrorEncoding = [System.Text.Encoding]::UTF8
    foreach ($ad in $ortam.Keys) { $psi.EnvironmentVariables[$ad] = [string]$ortam[$ad] }
    $s = [System.Diagnostics.Process]::Start($psi)
    $s.StandardInput.Close()
    $o = $s.StandardOutput.ReadToEndAsync(); $h = $s.StandardError.ReadToEndAsync()
    if (-not $s.WaitForExit(60000)) { $s.Kill() }
    return [pscustomobject]@{ Kod = $s.ExitCode; Cikti = ($o.Result + $h.Result) }
}

function Mqtt([string]$komut) {
    return Yakala "docker" @("exec", "-e", "S", "-e", "I", "-e", "H", "iot-mosquitto", "sh", "-c", $komut) $script:mqttOrtam
}

function Http([string]$yontem, [string]$url, [string]$govde = "") {
    $r = [System.Net.HttpWebRequest]::Create($url)
    $r.Method = $yontem; $r.Timeout = 15000
    if ($govde) {
        $r.ContentType = "application/json"
        $b = [System.Text.Encoding]::UTF8.GetBytes($govde); $r.ContentLength = $b.Length
        $s = $r.GetRequestStream(); $s.Write($b, 0, $b.Length); $s.Close()
    }
    try { $y = $r.GetResponse() }
    catch [System.Net.WebException] {
        if ($null -eq $_.Exception.Response) { return [pscustomobject]@{ Kod = 0; Retry = $null; Hata = $_.Exception.Message } }
        $y = $_.Exception.Response
    }
    $sonuc = [pscustomobject]@{ Kod = [int]$y.StatusCode; Retry = $y.Headers["Retry-After"]; Hata = $null }
    $y.Close()
    return $sonuc
}

function Giris([string]$kullanici, [string]$parola) {
    return Http "POST" "$Adres/api/auth/login" (@{ username = $kullanici; password = $parola } | ConvertTo-Json -Compress)
}

# ------------------------------------------------------------------ N: ağ
function Test-N {
    Baslik "N: yayımlanan portlar yalnızca 127.0.0.1"
    foreach ($x in @(@("iot-mosquitto", "8883/tcp", $script:mqttPort), @("iot-postgres", "5432/tcp", $script:pgPort), @("iot-kafka", "9092/tcp", "9092"))) {
        $y = "$(docker port $x[0] $x[1] 2>$null)".Trim()
        Kontrol "N" "$($x[0]) $($x[1])" "127.0.0.1:$($x[2])" $y ($y -eq "127.0.0.1:$($x[2])")
    }
    # Yayımlanmamış portta komut hiç çıktı vermez; PowerShell 5.1'de [string] dönüşümü boş değer bırakabiliyor
    $eski = "$(docker port iot-mosquitto 1883/tcp 2>$null)".Trim()
    Kontrol "N" "şifresiz 1883 yayımlanmıyor" "yok" $(if ($eski) { $eski } else { "yok" }) (-not $eski)
    $r = Mqtt "mosquitto_pub -h localhost -p 1883 -t sensors/u9-deneme/TEMPERATURE -m x"
    Kontrol "N" "broker içinde 1883 dinlemiyor" "bağlantı reddi" ($r.Cikti.Trim() -replace '\s+', ' ') ($r.Kod -ne 0)
    $dinlenen = @(Get-NetTCPConnection -LocalPort $ApiPortu -State Listen -ErrorAction SilentlyContinue | ForEach-Object { $_.LocalAddress } | Sort-Object -Unique) -join ", "
    Kontrol "N" "API $ApiPortu yalnızca bu bilgisayarda" "127.0.0.1" $dinlenen ($dinlenen -eq "127.0.0.1" -or $dinlenen -eq "::ffff:127.0.0.1")
    Test-Sonucu "N"
}

# ------------------------------------------------------------------ M: MQTT
function Test-M {
    Baslik "M: MQTT TLS, kimlik ve konu yetkisi (2. rapor T5, T6)"
    $t = "--cafile /mosquitto/certs/ca.crt -h localhost -p 8883"
    $konu = "sensors/u9-deneme/TEMPERATURE"
    $r = Mqtt "mosquitto_pub $t -t $konu -m u9"
    Kontrol "M" "anonim yayın" "reddedilir" ($r.Cikti.Trim() -replace '\s+', ' ') ($r.Kod -ne 0 -and $r.Cikti -match "not authorised")
    $r = Mqtt "mosquitto_pub $t -u simulator -P yanlis-parola -t $konu -m u9"
    Kontrol "M" "yanlış parola" "reddedilir" ($r.Cikti.Trim() -replace '\s+', ' ') ($r.Kod -ne 0 -and $r.Cikti -match "not authorised")
    $r = Mqtt "mosquitto_pub -h localhost -p 8883 -u simulator -P `"`$S`" -t $konu -m u9"
    Kontrol "M" "TLS'siz bağlantı" "reddedilir" ($r.Cikti.Trim() -replace '\s+', ' ') ($r.Kod -ne 0)

    $openssl = OpenSsl-Yolu
    $hedef = "127.0.0.1:$($script:mqttPort)"
    $r = Yakala $openssl @("s_client", "-connect", $hedef, "-CAfile", $script:caDosyasi, "-verify_return_error", "-verify_ip", "127.0.0.1")
    $m = [regex]::Match($r.Cikti, "Verify return code: .*"); $protokol = [regex]::Match($r.Cikti, "TLSv1\.[0-9]")
    Kontrol "M" "doğru CA ile TLS (openssl s_client)" "Verify return code: 0" ($protokol.Value + " " + $m.Value.Trim()) ($r.Cikti -match "Verify return code: 0 ")
    $r = Yakala $openssl @("s_client", "-connect", $hedef, "-CAfile", (Join-Path $kok "common\src\test\resources\test-ca.pem"), "-verify_return_error")
    Kontrol "M" "yanlış CA ile TLS" "doğrulama başarısız" ([regex]::Match($r.Cikti, "verify error:.*").Value.Trim()) ($r.Kod -ne 0)
    $r = Yakala $openssl @("s_client", "-connect", $hedef, "-CAfile", $script:caDosyasi, "-verify_return_error", "-verify_hostname", "baska.ad")
    Kontrol "M" "yanlış sunucu adı (baska.ad)" "doğrulama başarısız" ([regex]::Match($r.Cikti, "verify error:.*").Value.Trim()) ($r.Kod -ne 0)

    $alim = "mosquitto_sub $t -u ingestion -P `"`$I`""
    $sim = "mosquitto_pub $t -u simulator -P `"`$S`" -q 1"
    $r = Mqtt "($alim -i u9a -t 'sensors/u9-deneme/#' -C 1 -W 5 -v) & sleep 1; $sim -t $konu -m izinli; wait"
    Kontrol "M" "ACL: simulator yayını alım servisine ulaşır" "ulaşır" ($r.Cikti.Trim() -replace '\s+', ' ') ($r.Cikti -match "izinli")
    $r = Mqtt "($alim -i u9b -t '#' -C 1 -W 4 -v) & sleep 1; $sim -t u9/baska -m yasak; wait"
    Kontrol "M" "ACL: simulator başka konuya yazamaz" "ulaşmaz" ($r.Cikti.Trim() -replace '\s+', ' ') (-not ($r.Cikti -match "yasak"))
    $r = Mqtt "($alim -i u9c -t 'sensors/u9-deneme/#' -C 1 -W 4 -v) & sleep 1; mosquitto_pub $t -u ingestion -P `"`$I`" -i u9d -q 1 -t $konu -m yasak; wait"
    Kontrol "M" "ACL: alım servisi yayın yapamaz" "ulaşmaz" ($r.Cikti.Trim() -replace '\s+', ' ') (-not ($r.Cikti -match "yasak"))
    $r = Mqtt "(mosquitto_sub $t -u simulator -P `"`$S`" -i u9e -t 'sensors/u9-deneme/#' -C 1 -W 4 -v) & sleep 1; $sim -i u9f -t $konu -m gizli; wait"
    Kontrol "M" "ACL: simulator okuyamaz" "mesaj almaz" ($r.Cikti.Trim() -replace '\s+', ' ') (-not ($r.Cikti -match "gizli"))
    Test-Sonucu "M"
}

# ------------------------------------------------------------------ T: HTTPS
function Test-T {
    Baslik "T: API yalnızca HTTPS (2. rapor T6)"
    $r = Http "GET" "$Adres/v3/api-docs"
    Kontrol "T" "HTTPS ile erişim (CA güven deposunda)" 200 $(if ($r.Kod) { $r.Kod } else { $r.Hata }) ($r.Kod -eq 200)
    $r = Http "GET" "http://127.0.0.1:$ApiPortu/v3/api-docs"
    Kontrol "T" "şifresiz HTTP isteği" "yanıt alamaz (200 değil)" $r.Kod ($r.Kod -ne 200)
    $eski = @(Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { (Get-CimInstance Win32_Process -Filter "ProcessId=$($_.OwningProcess)").CommandLine } | Where-Object { $_ -match "query-api" }).Count
    Kontrol "T" "API eski HTTP portunda (8080) dinlemiyor" 0 $eski ($eski -eq 0)
    Test-Sonucu "T"
}

# ------------------------------------------------------------------ S: sertifika ad kısıtlaması
function Test-S {
    Baslik "S: CA yalnızca localhost ve 127.0.0.1 için sertifika verebilir"
    $ca = New-Object System.Security.Cryptography.X509Certificates.X509Certificate2($script:caDosyasi)
    $depo = @(Get-ChildItem Cert:\CurrentUser\Root | Where-Object { $_.Thumbprint -eq $ca.Thumbprint }).Count
    Kontrol "S" "CA geçerli kullanıcının güven deposunda" 1 $depo ($depo -eq 1)

    $gecici = Join-Path $kok ".tmp\u9-sertifika"
    New-Item -ItemType Directory -Force -Path $gecici | Out-Null
    $openssl = OpenSsl-Yolu
    $ortam = @{ CA_PW = (Oku-Env "CA_KEY_PASSWORD") }
    [void](Yakala $openssl @("genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-out", "$gecici\k.key"))
    [void](Yakala $openssl @("req", "-new", "-key", "$gecici\k.key", "-subj", "/CN=localhost", "-out", "$gecici\k.csr"))
    foreach ($x in @(@("DNS:localhost,DNS:example.com", "başka bir ad"), @("DNS:localhost,IP:192.168.1.10", "başka bir IP"))) {
        Set-Content -LiteralPath "$gecici\k.ext" -Encoding ASCII -Value @("basicConstraints=critical,CA:FALSE", "extendedKeyUsage=serverAuth", "subjectAltName=$($x[0])")
        [void](Yakala $openssl @("x509", "-req", "-in", "$gecici\k.csr", "-CA", $script:caDosyasi, "-CAkey", (Join-Path $kok "certs\ca.key"),
                "-passin", "env:CA_PW", "-CAcreateserial", "-CAserial", "$gecici\seri", "-days", "7", "-extfile", "$gecici\k.ext", "-out", "$gecici\k.crt") $ortam)
        $r = Yakala $openssl @("verify", "-CAfile", $script:caDosyasi, "-purpose", "sslserver", "$gecici\k.crt")
        Kontrol "S" "openssl: $($x[1]) içeren sertifika" "reddedilir" ([regex]::Match($r.Cikti, "error \d+ at .*").Value.Trim()) ($r.Kod -ne 0 -and $r.Cikti -match "permitted subtree violation")
        $kotu = New-Object System.Security.Cryptography.X509Certificates.X509Certificate2("$gecici\k.crt")
        $zincir = New-Object System.Security.Cryptography.X509Certificates.X509Chain
        $zincir.ChainPolicy.RevocationMode = [System.Security.Cryptography.X509Certificates.X509RevocationMode]::NoCheck
        $tamam = $zincir.Build($kotu)
        $durum = @($zincir.ChainStatus | ForEach-Object { $_.Status }) -join ","
        Kontrol "S" "Windows (tarayıcının kullandığı depo): $($x[1])" "reddedilir (ad kısıtı)" $(if ($tamam) { "kabul" } else { $durum }) (-not $tamam -and $durum -match "NameConstraint")
    }
    $iyi = New-Object System.Security.Cryptography.X509Certificates.X509Certificate2((Join-Path $kok "certs\query-api.crt"))
    $zincir = New-Object System.Security.Cryptography.X509Certificates.X509Chain
    $zincir.ChainPolicy.RevocationMode = [System.Security.Cryptography.X509Certificates.X509RevocationMode]::NoCheck
    $tamam = $zincir.Build($iyi)
    Kontrol "S" "Windows: projenin API sertifikası" "geçerli" $(if ($tamam) { "geçerli" } else { @($zincir.ChainStatus | ForEach-Object { $_.Status }) -join "," }) $tamam
    # Bu testin ürettiği geçici anahtar ve sertifikalar kaldırılır
    Remove-Item -LiteralPath $gecici -Recurse -Force
    Test-Sonucu "S"
}

# ------------------------------------------------------------------ L: deneme sınırı
function Test-L {
    Baslik "L: girişte deneme sınırı (5 yanlış, 60 sn)"
    $yok = "u9-yok-" + [guid]::NewGuid().ToString("N").Substring(0, 8)
    $kodlar = 1..5 | ForEach-Object { (Giris $yok "yanlis-parola-1").Kod }
    Kontrol "L" "olmayan ad: 5 yanlış" "401 x5" ($kodlar -join " ") (@($kodlar | Where-Object { $_ -eq 401 }).Count -eq 5)
    $altinci = Giris $yok "yanlis-parola-1"
    Kontrol "L" "olmayan ad: 6. deneme" 429 "$($altinci.Kod) (Retry-After=$($altinci.Retry))" ($altinci.Kod -eq 429 -and [int]$altinci.Retry -ge 1 -and [int]$altinci.Retry -le 60)
    $parola = Oku-Env "VIEWER_PASSWORD"
    1..5 | ForEach-Object { [void](Giris "viewer" "yanlis-parola-1") }
    $kilitli = Giris "viewer" $parola
    Kontrol "L" "viewer: 5 yanlıştan sonra DOĞRU parola" 429 "$($kilitli.Kod) (Retry-After=$($kilitli.Retry))" ($kilitli.Kod -eq 429)
    $bekle = [int]$kilitli.Retry + 1
    Yaz "  engelin kalkması bekleniyor: $bekle sn"
    Start-Sleep -Seconds $bekle
    $sonra = Giris "viewer" $parola
    Kontrol "L" "süre dolunca doğru parolayla giriş" 200 $sonra.Kod ($sonra.Kod -eq 200)
    Test-Sonucu "L"
}

# ------------------------------------------------------------------ D: veritabanı rolleri
function Psql([string]$rol, [string]$sql) {
    return Yakala "docker" @("exec", "iot-postgres", "psql", "-U", $rol, "-d", $script:pgAdi, "-v", "ON_ERROR_STOP=1", "-tAc", $sql)
}

function Test-D {
    Baslik "D: veritabanı rolleri (en az yetki)"
    $r = Psql "iot_api" "SELECT count(*) FROM readings"
    Kontrol "D" "iot_api okuma yapabilir" "sayı" $r.Cikti.Trim() ($r.Kod -eq 0)
    foreach ($x in @(
            @("iot_api", "BEGIN; DELETE FROM readings; ROLLBACK", "iot_api okuma silemez"),
            @("iot_api", "BEGIN; INSERT INTO readings (event_id, device_id, value, measured_at) VALUES (gen_random_uuid(), 'x', 1, now()); ROLLBACK", "iot_api okuma ekleyemez"),
            @("iot_api", "BEGIN; UPDATE users SET role = 'ADMIN'; ROLLBACK", "iot_api kullanıcı değiştiremez"),
            @("iot_processing", "SELECT username FROM users", "iot_processing kullanıcıları göremez"),
            @("iot_processing", "BEGIN; DELETE FROM readings; ROLLBACK", "iot_processing silemez"))) {
        $r = Psql $x[0] $x[1]
        $ileti = [regex]::Match($r.Cikti, "permission denied[^\r\n]*").Value
        Kontrol "D" $x[2] "permission denied" $(if ($ileti) { $ileti } else { $r.Cikti.Trim() }) ($r.Kod -ne 0 -and [bool]$ileti)
    }
    $super = ([string](Psql $script:pgKullanici "SELECT count(*) FROM pg_stat_activity WHERE usename = '$($script:pgKullanici)' AND client_addr IS NOT NULL AND datname = '$($script:pgAdi)'").Cikti).Trim()
    Kontrol "D" "ağ üzerinden süper kullanıcıyla bağlı servis yok" 0 $super ($super -eq "0")
    Test-Sonucu "D"
}

# ------------------------------------------------------------------ K: eksik ayar
function Test-K {
    Baslik "K: eksik ayarla başlamaz"
    $gecici = Join-Path $kok ".tmp\u9-eksik.env"
    New-Item -ItemType Directory -Force -Path (Split-Path $gecici) | Out-Null
    $tam = @("POSTGRES_PASSWORD=x", "ADMIN_PASSWORD=x", "VIEWER_PASSWORD=x", "MQTT_HEALTH_PASSWORD=x", "DB_FLYWAY_PASSWORD=x",
        "DB_PROCESSING_PASSWORD=x", "DB_API_PASSWORD=x", "MQTT_HOST_PORT=1", "POSTGRES_HOST_PORT=2",
        "MQTT_INGESTION_PASSWORD=x", "MQTT_SIMULATOR_PASSWORD=x", "JWT_SECRET=x", "API_KEYSTORE_PASSWORD=x",
        "API_HOST_PORT=3", "WEB_HOST_PORT=4")
    foreach ($anahtar in @("MQTT_HOST_PORT", "POSTGRES_HOST_PORT", "API_HOST_PORT", "WEB_HOST_PORT")) {
        Set-Content -LiteralPath $gecici -Encoding ASCII -Value ($tam | Where-Object { $_ -notlike "$anahtar=*" })
        $r = Yakala "docker" @("compose", "--env-file", $gecici, "config", "--quiet")
        Kontrol "K" "compose: $anahtar eksik" "hata, adı yazılır" ([regex]::Match($r.Cikti, "required variable[^\r\n]*").Value) ($r.Kod -ne 0 -and $r.Cikti -match $anahtar)
    }
    Set-Content -LiteralPath $gecici -Encoding ASCII -Value $tam
    $r = Yakala "docker" @("compose", "--env-file", $gecici, "config", "--quiet")
    Kontrol "K" "compose: bütün ayarlar verilince geçerli" 0 $r.Kod ($r.Kod -eq 0)
    Test-Sonucu "K"
}

# ------------------------------------------------------------------ çalıştır
New-Item -ItemType Directory -Force -Path $logKlasoru | Out-Null
$rapor = Yeni-Sonuc-Yolu $logKlasoru
$cikisKodu = 0
Push-Location $kok
try {
    $script:pgKullanici = Oku-Env "POSTGRES_USER"; $script:pgAdi = Oku-Env "POSTGRES_DB"
    $script:mqttPort = Oku-Env "MQTT_HOST_PORT"; $script:pgPort = Oku-Env "POSTGRES_HOST_PORT"
    $script:caDosyasi = Join-Path $kok "certs\ca.crt"
    $script:mqttOrtam = @{ S = (Oku-Env "MQTT_SIMULATOR_PASSWORD"); I = (Oku-Env "MQTT_INGESTION_PASSWORD"); H = (Oku-Env "MQTT_HEALTH_PASSWORD") }
    foreach ($ad in @("N", "M", "T", "S", "L", "D", "K")) {
        if ($IlkKalandaDur -and @($script:sonuclar | Where-Object { -not $_.Gecti }).Count -gt 0) {
            Yaz "$ad ÇALIŞTIRILMADI: önceki bir bölüm KALDI (-IlkKalandaDur)" "Yellow"
            continue
        }
        try { & "Test-$ad" }
        catch { Kontrol $ad "test beklenmeyen hatayla kesildi" "hatasız" $_.Exception.Message $false; Test-Sonucu $ad }
    }
    Baslik "Gizlilik: parola ve anahtarlar çıktıda geçiyor mu"
    $gizliler = @(Get-Content -LiteralPath (Join-Path $kok ".env") -Encoding UTF8 | Where-Object { $_ -cmatch '^[A-Z0-9_]*(PASSWORD|SECRET)=' } |
            ForEach-Object { ($_ -split '=', 2)[1].Trim().Trim('"').Trim("'") } | Where-Object { $_.Length -ge 8 })
    $sizinti = @($script:cikti | Where-Object { $satir = $_; @($gizliler | Where-Object { $satir.Contains($_) }).Count -gt 0 }).Count
    Kontrol "Gizlilik" "gizli değer geçen satır" 0 $sizinti ($sizinti -eq 0)
}
catch {
    Yaz ("HATA: " + $_.Exception.Message) "Red"
    $cikisKodu = 2
}
finally {
    $kalan = @($script:sonuclar | Where-Object { -not $_.Gecti }).Count
    Baslik "ÖZET"
    Yaz ("  kontrol: {0}, geçen: {1}, kalan: {2}" -f $script:sonuclar.Count, ($script:sonuclar.Count - $kalan), $kalan)
    foreach ($k in @($script:sonuclar | Where-Object { -not $_.Gecti })) { Yaz "  kaldı: $($k.Test) - $($k.Ad)" "Red" }
    if ($cikisKodu -eq 0 -and $kalan -gt 0) { $cikisKodu = 1 }
    Set-Content -LiteralPath $rapor -Value $script:cikti -Encoding UTF8
    Yaz ("  yazıldı: " + $rapor.Substring($kok.Length + 1))
    Pop-Location
}
exit $cikisKodu
