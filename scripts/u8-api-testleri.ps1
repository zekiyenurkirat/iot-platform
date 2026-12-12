<#
.SYNOPSIS
  U8 kanıtı: ÇALIŞAN sorgulama API'sine gerçek istekler atar; her kontrolde beklenen, gerçek ve GEÇTİ/KALDI yazar.

.DESCRIPTION
  API'yi önce ayrı bir pencerede başlatın: .\scripts\run-query-api.ps1
  V5 göçü uygulanmış olmalı (docker compose up -d). V5 uç noktalarında "reddedilen" yalnızca İŞLEME SERVİSİNİN
  reddettikleridir; veri alım servisinin reddettiği geçersiz mesajlar veritabanında yoktur.
  Parolalar ve JWT anahtarı .env'den yalnızca bellekte okunur; parola, anahtar ve belirteç ekrana ya da dosyaya
  yazılmaz. Veri SİLMEZ, satır EKLEMEZ. Tek yazma işlemi: ADMIN ile TEMPERATURE eşiğine MEVCUT değerler geri yazılır
  (değerler değişmez, yalnızca updated_at güncellenir). Sayım karşılaştırmaları için simülatör kapalı olmalı.

  -Testler Entegrasyon: API ve yığın gerektirmez, yalnızca Docker; testler kendi tek kullanımlık PostgreSQL
  kapsayıcısını açar ve bitince silinir. Yığındaki veritabanına bağlanmaz.

  Sonuçlar docs\test-results\u8-loglar\sonuc.txt (entegrasyon: sonuc-entegrasyon.txt) dosyasına yazılır.
  Dosya BOM'lu UTF-8'dir (Windows PowerShell 5.1 için).

.PARAMETER IlkKalandaDur
  Bir bölümde KALDI olursa sonraki bölümler çalıştırılmaz (özet yine yazılır).

.EXAMPLE
  .\scripts\u8-api-testleri.ps1
.EXAMPLE
  .\scripts\u8-api-testleri.ps1 -Testler Entegrasyon
#>
param([ValidateSet("Api", "Entegrasyon")][string]$Testler = "Api", [string]$Adres = "https://127.0.0.1:8443",
    [string]$Veritabani = "",   # yalnızca deneme için: API başka bir veritabanına bağlıysa karşılaştırma da ondan yapılır
    [string]$Kapsayici = "",    # yalnızca deneme için: -Veritabani'nin bulunduğu PostgreSQL kapsayıcısı
    [switch]$IlkKalandaDur)

. (Join-Path $PSScriptRoot "kanit-ortak.ps1")
# U9 (HTTPS) sonrası sonuçlar ayrı klasöre; eski U8 kanıtlarının üzerine yazılmaz
$logKlasoru = Join-Path $kok "docs\test-results\u8-loglar\v9-sonrasi"
# U10: entegrasyon testleri artık Testcontainers ile; sonuçları ayrı klasöre
if ($Testler -eq "Entegrasyon") { $logKlasoru = Join-Path $kok "docs\test-results\u8-loglar\v10-sonrasi" }
# PowerShell 5.1 eski TLS sürümleriyle başlayabilir. Sertifika doğrulaması KAPATILMAZ: CA Windows güven deposunda olmalı.
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

# ------------------------------------------------------------------ HTTP
# Durum kodu hata olsa da yanıtı döndürür. Belirteç yalnızca istek başlığına konur.
function Istek([string]$yontem, [string]$yol, [string]$belirtec = "", [string]$govde = "", [hashtable]$basliklar = @{}) {
    $r = [System.Net.HttpWebRequest]::Create($Adres + $yol)
    $r.Method = $yontem
    $r.Timeout = 15000
    foreach ($ad in $basliklar.Keys) { $r.Headers.Add($ad, $basliklar[$ad]) }
    if ($belirtec) { $r.Headers.Add("Authorization", "Bearer $belirtec") }
    if ($govde) {
        $r.ContentType = "application/json"
        $bayt = [System.Text.Encoding]::UTF8.GetBytes($govde)
        $r.ContentLength = $bayt.Length
        $s = $r.GetRequestStream(); $s.Write($bayt, 0, $bayt.Length); $s.Close()
    }
    try { $y = $r.GetResponse() }
    catch [System.Net.WebException] {
        if ($null -eq $_.Exception.Response) { throw "API'ye ulaşılamadı ($Adres): $($_.Exception.Message) (güven hatasıysa: README, CA ekleme)" }
        $y = $_.Exception.Response
    }
    $okuyucu = New-Object System.IO.StreamReader($y.GetResponseStream(), [System.Text.Encoding]::UTF8)
    $metin = $okuyucu.ReadToEnd()
    $sonuc = [pscustomobject]@{ Kod = [int]$y.StatusCode; Govde = $metin; Basliklar = $y.Headers }
    $y.Close()
    return $sonuc
}

function Kod-Kontrol([string]$test, [string]$ad, [int]$beklenen, $yanit) {
    Kontrol $test $ad $beklenen $yanit.Kod ($yanit.Kod -eq $beklenen)
}

function Giris-Govdesi([string]$kullanici, [string]$parola) {
    return (@{ username = $kullanici; password = $parola } | ConvertTo-Json -Compress)
}

function Base64Url([byte[]]$b) { return [Convert]::ToBase64String($b).TrimEnd('=').Replace('+', '-').Replace('/', '_') }

# Süresi dolmuş ama imzası geçerli belirteç (yalnızca yerel test; .env'deki anahtarla bellekte üretilir, yazdırılmaz)
function Suresi-Dolmus-Belirtec([string]$anahtar) {
    $an = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    $basl = Base64Url ([System.Text.Encoding]::ASCII.GetBytes('{"alg":"HS256"}'))
    $icerik = '{"iss":"iot-query-api","sub":"viewer","role":"VIEWER","iat":' + ($an - 7200) + ',"exp":' + ($an - 3600) + '}'
    $metin = $basl + "." + (Base64Url ([System.Text.Encoding]::ASCII.GetBytes($icerik)))
    $hmac = New-Object System.Security.Cryptography.HMACSHA256
    $hmac.Key = [System.Text.Encoding]::UTF8.GetBytes($anahtar)
    return $metin + "." + (Base64Url ($hmac.ComputeHash([System.Text.Encoding]::ASCII.GetBytes($metin))))
}

# Deneme sınırı (5 yanlış) ölçümü bozmasın: $sifirla verilirse her 3 ölçümden önce doğru parolayla girilir;
# olmayan kullanıcı için her ölçümde yeni ad kullanılır.
function Medyan-Ms([scriptblock]$govdeUret, [string]$sifirla = "") {
    $sureler = @()
    for ($i = 0; $i -lt 7; $i++) {
        if ($sifirla -and $i % 3 -eq 0) { [void](Istek "POST" "/api/auth/login" "" $sifirla) }
        $govde = & $govdeUret $i
        $saat = [System.Diagnostics.Stopwatch]::StartNew()
        [void](Istek "POST" "/api/auth/login" "" $govde)
        $sureler += $saat.Elapsed.TotalMilliseconds
    }
    return [Math]::Round((@($sureler | Sort-Object)[3]), 0)
}

# Bölüm sonu: sonucu yazar; -IlkKalandaDur verildiyse ve bir kontrol kaldıysa sonraki bölümlere geçilmez
$ILK_KALDI = "ILK_KALDI"
function Bolum-Bitti([string]$test) {
    Test-Sonucu $test
    if ($IlkKalandaDur -and @($script:sonuclar | Where-Object { -not $_.Gecti }).Count -gt 0) { throw $ILK_KALDI }
}

# ------------------------------------------------------------------ entegrasyon testi
function Test-Entegrasyon {
    Baslik "Entegrasyon: sorgulama API'si ve mükerrer kaydı testleri (Testcontainers)"
    Yaz "  veritabanı: testlerin açtığı tek kullanımlık PostgreSQL kapsayıcısı (yığındaki veritabanına bağlanmaz)"
    $siniflar = "QueryApiPostgresTest,MukerrerKaydiPostgresTest,DatabaseRolesPostgresTest,AuthorizationPostgresTest"
    Yaz "  > mvnw -B -pl processing-service,query-api -am test -Dtest=$siniflar"
    Push-Location $kok
    try {
        $satirlar = @(& .\mvnw.cmd -B -pl processing-service,query-api -am test "-Dtest=$siniflar" "-Dsurefire.failIfNoSpecifiedTests=false" 2>&1 | ForEach-Object { [string]$_ })
        $kod = $LASTEXITCODE
    }
    finally { Pop-Location }
    $satirlar | Where-Object { $_ -cmatch "Tests run:.*PostgresTest|^U8-DB|^V5-DB|BUILD|<<< (FAIL|ERR)|AssertionFailedError" } |
        Select-Object -First 16 | ForEach-Object { Yaz ("    " + $_.Substring(0, [Math]::Min(200, $_.Length))) }
    Yaz "    çıkış kodu: $kod"
    foreach ($x in @(@("QueryApiPostgresTest", 1), @("MukerrerKaydiPostgresTest", 4), @("DatabaseRolesPostgresTest", 2), @("AuthorizationPostgresTest", 3))) {
        $m = [regex]::Match(($satirlar -join "`n"), "Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+), Time elapsed[^\n]*" + $x[0])
        if (-not $m.Success) { Kontrol "DB" "$($x[0]) çalıştı" "Tests run satırı" "yok" $false; continue }
        $calisan = [int]$m.Groups[1].Value - [int]$m.Groups[4].Value
        $hatali = [int]$m.Groups[2].Value + [int]$m.Groups[3].Value
        Kontrol "DB" "$($x[0]): gerçekten çalışan test (Skipped sayılmaz)" $x[1] $calisan ($calisan -eq $x[1])
        Kontrol "DB" "$($x[0]): hata/başarısızlık" 0 $hatali ($hatali -eq 0)
    }
    Kontrol "DB" "Maven çıkış kodu" 0 $kod ($kod -eq 0)
    Test-Sonucu "DB"
    return $true
}

# ------------------------------------------------------------------ API testleri
function Test-Api {
    Baslik "API: $Adres"
    # Parola göndermeden önce: bu adresteki gerçekten sorgulama API'si mi? (port başka bir programda olabilir)
    $k = Istek "GET" "/api/devices"
    if ($k.Kod -ne 401 -or $k.Basliklar["WWW-Authenticate"] -notlike "Bearer*") {
        throw "$Adres adresinde sorgulama API'si yok (yanıt $($k.Kod)); port başka bir programda olabilir. Parola gönderilmedi."
    }
    $port = ([Uri]$Adres).Port
    $dinlenen = @(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | ForEach-Object { $_.LocalAddress } |
            Sort-Object -Unique) -join ", "
    Kontrol "A" "dinlenen adres yalnızca bu bilgisayar" "127.0.0.1" $dinlenen ($dinlenen -eq "127.0.0.1" -or $dinlenen -eq "::ffff:127.0.0.1")
    # Bilgisayarın ağ adresinden bağlanılamamalı (adres ekrana yazılmaz)
    $agAdresleri = @(Get-NetIPAddress -AddressFamily IPv4 -AddressState Preferred -ErrorAction SilentlyContinue |
            Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" })
    if ($agAdresleri.Count -eq 0) { Yaz "  not: ağ adresi yok, ağdan erişim sınanmadı." "Yellow" }
    else {
        $kabul = @($agAdresleri | Where-Object { (Port-Dene $_.IPAddress $port) -eq "kabul edildi" }).Count
        Kontrol "A" "ağ adresinden bağlantı kabul eden adres sayısı" 0 $kabul ($kabul -eq 0)
    }
    Bolum-Bitti "A"

    $r = Istek "GET" "/v3/api-docs"
    Kod-Kontrol "S" "API tanımı belirteçsiz açık" 200 $r
    Kontrol "S" "API tanımında bearer şeması (Swagger Authorize)" "var" "bearerAuth" ($r.Govde.Contains("bearerAuth"))
    Kod-Kontrol "S" "Swagger UI sayfası" 200 (Istek "GET" "/swagger-ui/index.html")
    Bolum-Bitti "S"

    Baslik "T1: belirteçsiz istek"
    foreach ($yol in @("/api/devices", "/api/readings", "/api/alarms", "/api/thresholds", "/api/duplicates", "/api/stats",
            "/api/rejected-messages", "/api/alarm-events")) { Kod-Kontrol "T1" "GET $yol" 401 (Istek "GET" $yol) }
    Bolum-Bitti "T1"

    Baslik "Giriş"
    $adminParola = Oku-Env "ADMIN_PASSWORD"
    $viewerParola = Oku-Env "VIEWER_PASSWORD"
    $a = Istek "POST" "/api/auth/login" "" (Giris-Govdesi "admin" $adminParola)
    $v = Istek "POST" "/api/auth/login" "" (Giris-Govdesi "viewer" $viewerParola)
    Kod-Kontrol "G" "admin doğru parola" 200 $a
    Kod-Kontrol "G" "viewer doğru parola" 200 $v
    if ($a.Kod -ne 200 -or $v.Kod -ne 200) { throw ".env'deki parola veritabanındakiyle uyuşmuyor. Bkz. .\scripts\parola-ayarla.ps1" }
    $adminJson = $a.Govde | ConvertFrom-Json
    $viewerJson = $v.Govde | ConvertFrom-Json
    $admin = $adminJson.token
    $viewer = $viewerJson.token
    Kontrol "G" "roller" "ADMIN / VIEWER" ($adminJson.role + " / " + $viewerJson.role) ($adminJson.role -eq "ADMIN" -and $viewerJson.role -eq "VIEWER")
    Kontrol "G" "belirteç süresi (sn)" 3600 $viewerJson.expiresIn ($viewerJson.expiresIn -eq 3600)
    $yanlisGovde = Giris-Govdesi "viewer" "yanlis-parola-123"
    $yokGovde = Giris-Govdesi "boyle-biri-yok" "yanlis-parola-123"
    $yanlis = Istek "POST" "/api/auth/login" "" $yanlisGovde
    $yok = Istek "POST" "/api/auth/login" "" $yokGovde
    Kod-Kontrol "G" "yanlış parola" 401 $yanlis
    Kod-Kontrol "G" "olmayan kullanıcı" 401 $yok
    Kontrol "G" "iki 401 gövdesi aynı" "aynı" ($(if ($yanlis.Govde -ceq $yok.Govde) { "aynı" } else { "farklı" })) ($yanlis.Govde -ceq $yok.Govde)
    $mYanlis = Medyan-Ms { param($i) $yanlisGovde } (Giris-Govdesi "viewer" $viewerParola)
    $mYok = Medyan-Ms { param($i) Giris-Govdesi "boyle-biri-yok-$i-$([guid]::NewGuid().ToString('N').Substring(0,6))" "yanlis-parola-123" }
    Yaz "  7 istek medyanı: yanlış parola $mYanlis ms, olmayan kullanıcı $mYok ms"
    Kontrol "G" "yanıt süreleri birbirine yakın (hiçbiri diğerinin yarısından kısa değil)" "yakın" "$mYanlis / $mYok ms" ($mYok * 2 -gt $mYanlis -and $mYanlis * 2 -gt $mYok)
    Bolum-Bitti "G"

    Baslik "T2: süresi dolmuş / değiştirilmiş belirteç"
    $i = $viewer.LastIndexOf('.') + 5
    $harf = "A"; if ($viewer[$i] -ceq 'A') { $harf = "B" }
    Kod-Kontrol "T2" "imzası değiştirilmiş belirteç" 401 (Istek "GET" "/api/devices" ($viewer.Substring(0, $i) + $harf + $viewer.Substring($i + 1)))
    $anahtar = Oku-Env "JWT_SECRET"
    Kod-Kontrol "T2" "süresi 1 saat önce dolmuş belirteç" 401 (Istek "GET" "/api/devices" (Suresi-Dolmus-Belirtec $anahtar))
    $anahtar = $null
    Bolum-Bitti "T2"

    Baslik "Okuma (VIEWER) — veritabanıyla karşılaştırma"
    $once = DbSayi "select coalesce(max(id),0) from readings"
    $d = Istek "GET" "/api/devices" $viewer
    Kod-Kontrol "O" "GET /api/devices" 200 $d
    $cihazlar = $d.Govde | ConvertFrom-Json
    $sayi = DbSayi "select count(*) from devices"
    Kontrol "O" "cihaz sayısı = veritabanı" $sayi @($cihazlar).Count (@($cihazlar).Count -eq $sayi)
    $cihaz = @($cihazlar)[0].deviceId
    $y = Istek "GET" "/api/readings?limit=5" $viewer
    Kod-Kontrol "O" "GET /api/readings?limit=5 (son kaydedilen okumalar)" 200 $y
    $liste = $y.Govde | ConvertFrom-Json
    $apiIds = (@($liste) | ForEach-Object { $_.eventId }) -join ","
    $dbIds = (@(Db "select event_id from readings order by id desc limit 5") | ForEach-Object { $_.Trim() }) -join ","
    Kontrol "O" "son 5 kayıt, id sırasıyla veritabanıyla aynı" "aynı" ($(if ($apiIds -eq $dbIds) { "aynı" } else { "farklı" })) ($apiIds -eq $dbIds)
    $p = Istek "GET" "/api/devices/$cihaz/readings?page=0&size=3" $viewer
    Kod-Kontrol "O" "GET /api/devices/$cihaz/readings?size=3" 200 $p
    $sayfa = $p.Govde | ConvertFrom-Json
    $sayi = DbSayi "select count(*) from readings where device_id='$cihaz'"
    Kontrol "O" "totalItems = veritabanı" $sayi $sayfa.totalItems ($sayfa.totalItems -eq $sayi)
    $apiIds = (@($sayfa.items) | ForEach-Object { $_.eventId }) -join ","
    $dbIds = (@(Db "select event_id from readings where device_id='$cihaz' order by measured_at desc, id desc limit 3") | ForEach-Object { $_.Trim() }) -join ","
    Kontrol "O" "ilk sayfa ölçüm zamanına göre veritabanıyla aynı" "aynı" ($(if ($apiIds -eq $dbIds) { "aynı" } else { "farklı" })) ($apiIds -eq $dbIds)
    $s = Istek "GET" "/api/devices/$cihaz/latest" $viewer
    Kod-Kontrol "O" "GET /api/devices/$cihaz/latest" 200 $s
    $son = ($s.Govde | ConvertFrom-Json).eventId
    $dbSon = @(Db "select event_id from readings where device_id='$cihaz' order by measured_at desc, id desc limit 1")[0].Trim()
    Kontrol "O" "son değer = veritabanı" $dbSon $son ($son -eq $dbSon)
    $al = Istek "GET" "/api/alarms?size=5" $viewer
    Kod-Kontrol "O" "GET /api/alarms?size=5" 200 $al
    $alarmlar = $al.Govde | ConvertFrom-Json
    $sayi = DbSayi "select count(*) from alarms"
    Kontrol "O" "alarm sayısı = veritabanı" $sayi $alarmlar.totalItems ($alarmlar.totalItems -eq $sayi)
    $al = Istek "GET" "/api/alarms?deviceId=$cihaz" $viewer
    $sayi = DbSayi "select count(*) from alarms a join readings r on r.id=a.reading_id where r.device_id='$cihaz'"
    Kontrol "O" "cihaz filtreli alarm sayısı = veritabanı" $sayi ($al.Govde | ConvertFrom-Json).totalItems (($al.Govde | ConvertFrom-Json).totalItems -eq $sayi)
    $sonra = DbSayi "select coalesce(max(id),0) from readings"
    if ($sonra -ne $once) { Yaz "  UYARI: test sırasında yeni okuma yazıldı (simülatör açık mı?); sayım farkları bundan olabilir." "Yellow" }
    Bolum-Bitti "O"

    Baslik "T4 ve girdi denetimi (VIEWER): sınır aşımı 400, olmayan kayıt 404"
    foreach ($yol in @("/api/devices/$cihaz/readings?size=101", "/api/readings?limit=201", "/api/alarms?size=101",
            "/api/devices/$cihaz/readings?page=-1", "/api/alarms?from=dun")) { Kod-Kontrol "T4" "GET $yol" 400 (Istek "GET" $yol $viewer) }
    foreach ($yol in @("/api/devices/boyle-cihaz-yok/latest", "/api/readings?deviceId=boyle-cihaz-yok", "/api/yok")) {
        Kod-Kontrol "T4" "GET $yol" 404 (Istek "GET" $yol $viewer)
    }
    Bolum-Bitti "T4"

    Baslik "T3: eşik güncelleme yetkisi"
    $t = (Istek "GET" "/api/thresholds" $viewer).Govde | ConvertFrom-Json
    $sicaklik = @($t) | Where-Object { $_.sensorType -eq "TEMPERATURE" }
    $kultur = [Globalization.CultureInfo]::InvariantCulture
    $govde = '{"minValue":' + ([double]$sicaklik.minValue).ToString($kultur) + ',"maxValue":' + ([double]$sicaklik.maxValue).ToString($kultur) + '}'
    $dbOnce = @(Db "select min_value||'/'||max_value from thresholds where sensor_type='TEMPERATURE'")[0].Trim()
    Kod-Kontrol "T3" "VIEWER ile PUT /api/thresholds/TEMPERATURE" 403 (Istek "PUT" "/api/thresholds/TEMPERATURE" $viewer $govde)
    Kod-Kontrol "T3" "ADMIN ile PUT (mevcut değerler geri yazılır)" 200 (Istek "PUT" "/api/thresholds/TEMPERATURE" $admin $govde)
    Kod-Kontrol "T3" "ADMIN ile min >= max" 400 (Istek "PUT" "/api/thresholds/TEMPERATURE" $admin '{"minValue":5,"maxValue":5}')
    $dbSonra = @(Db "select min_value||'/'||max_value from thresholds where sensor_type='TEMPERATURE'")[0].Trim()
    Kontrol "T3" "eşik değerleri değişmedi" $dbOnce $dbSonra ($dbOnce -eq $dbSonra)
    Bolum-Bitti "T3"

    Baslik "V5: engellenen mükerrerler, sayılar, reddedilenler — veritabanıyla karşılaştırma"
    $surum = DbSayi "select coalesce(max(version::int),0) from flyway_schema_history where success"
    Kontrol "V5" "şema sürümü" ">= 5" $surum ($surum -ge 5)
    $tekrar = DbSayi "select count(*) from duplicate_events where cause='TEKRAR_GONDERIM'"
    $hepsi = DbSayi "select count(*) from duplicate_events"
    $red = DbSayi "select count(*) from rejected_messages"
    $m = Istek "GET" "/api/duplicates?size=5" $viewer
    Kod-Kontrol "V5" "GET /api/duplicates (varsayılan)" 200 $m
    $mj = $m.Govde | ConvertFrom-Json
    Kontrol "V5" "varsayılan liste yalnızca TEKRAR_GONDERIM sayısı kadar" $tekrar $mj.totalItems ($mj.totalItems -eq $tekrar)
    $baska = @(@($mj.items) | Where-Object { $_ -and $_.cause -ne "TEKRAR_GONDERIM" }).Count
    Kontrol "V5" "varsayılan listede başka neden yok" 0 $baska ($baska -eq 0)
    $mh = (Istek "GET" "/api/duplicates?cause=HEPSI&size=1" $viewer).Govde | ConvertFrom-Json
    Kontrol "V5" "cause=HEPSI = bütün mükerrer kayıtları" $hepsi $mh.totalItems ($mh.totalItems -eq $hepsi)
    $st = Istek "GET" "/api/stats" $viewer
    Kod-Kontrol "V5" "GET /api/stats" 200 $st
    $sj = $st.Govde | ConvertFrom-Json
    Kontrol "V5" "stats.readings = veritabanı" (DbSayi "select count(*) from readings") $sj.readings ($sj.readings -eq (DbSayi "select count(*) from readings"))
    Kontrol "V5" "stats.blockedDuplicates = yalnızca TEKRAR_GONDERIM" $tekrar $sj.blockedDuplicates ($sj.blockedDuplicates -eq $tekrar)
    $toplam = $sj.duplicatesByCause.TEKRAR_GONDERIM + $sj.duplicatesByCause.YENIDEN_OKUMA + $sj.duplicatesByCause.BILINMIYOR
    Kontrol "V5" "nedene göre sayıların toplamı = bütün kayıtlar" $hepsi $toplam ($toplam -eq $hepsi)
    Kontrol "V5" "stats.rejectedByProcessingService = rejected_messages (yalnızca işleme servisi)" $red $sj.rejectedByProcessingService ($sj.rejectedByProcessingService -eq $red)
    Kod-Kontrol "V5" "VIEWER ile GET /api/rejected-messages" 403 (Istek "GET" "/api/rejected-messages" $viewer)
    $rm = Istek "GET" "/api/rejected-messages?size=1" $admin
    Kod-Kontrol "V5" "ADMIN ile GET /api/rejected-messages" 200 $rm
    Kontrol "V5" "reddedilen listesi toplamı = veritabanı" $red ($rm.Govde | ConvertFrom-Json).totalItems (($rm.Govde | ConvertFrom-Json).totalItems -eq $red)
    Kod-Kontrol "V5" "GET /api/duplicates?cause=HATA" 400 (Istek "GET" "/api/duplicates?cause=HATA" $viewer)
    Bolum-Bitti "V5"

    Baslik "AE: alarm olayları — bağımsız bir sorguyla karşılaştırma"
    # Karşılaştırma sorgusu API'ninkinden FARKLI yöntem kullanır: bütün okumalar üzerinde pencere fonksiyonu
    $beklenenOlay = DbSayi ("with s as (select r.device_id, (a.id is not null) as disi, " +
        "row_number() over (partition by r.device_id order by r.measured_at, r.id) - " +
        "row_number() over (partition by r.device_id, (a.id is not null) order by r.measured_at, r.id) as grp " +
        "from readings r left join alarms a on a.reading_id = r.id) " +
        "select count(*) from (select 1 from s where disi group by device_id, grp) x")
    $beklenenAktif = DbSayi ("select count(*) from (select distinct on (device_id) id from readings " +
        "order by device_id, measured_at desc, id desc) s join alarms a on a.reading_id = s.id")
    $e = Istek "GET" "/api/alarm-events?size=100" $viewer
    Kod-Kontrol "AE" "VIEWER ile GET /api/alarm-events" 200 $e
    Kod-Kontrol "AE" "ADMIN ile GET /api/alarm-events" 200 (Istek "GET" "/api/alarm-events?size=1" $admin)
    $ej = $e.Govde | ConvertFrom-Json
    Kontrol "AE" "olay sayısı = bağımsız sorgu" $beklenenOlay $ej.totalItems ($ej.totalItems -eq $beklenenOlay)
    $toplam = 0
    for ($s = 0; $s -lt [math]::Ceiling($ej.totalItems / 100); $s++) {
        $sj2 = (Istek "GET" "/api/alarm-events?size=100&page=$s" $viewer).Govde | ConvertFrom-Json
        foreach ($olay in @($sj2.items)) { $toplam += $olay.readingCount }
    }
    $alarmSayisi = DbSayi "select count(*) from alarms"
    Kontrol "AE" "alarm sayısı sınırın (5000) altında: karşılaştırmalar geçerli" "<= 5000" $alarmSayisi ($alarmSayisi -le 5000)
    Kontrol "AE" "olaylardaki ölçüm sayılarının toplamı = alarm sayısı (mükerrer sayılmaz)" $alarmSayisi $toplam ($toplam -eq $alarmSayisi)
    $ak = (Istek "GET" "/api/alarm-events?status=AKTIF&size=1" $viewer).Govde | ConvertFrom-Json
    Kontrol "AE" "status=AKTIF sayısı = son okuması alarmlı cihaz sayısı" $beklenenAktif $ak.totalItems ($ak.totalItems -eq $beklenenAktif)
    $te = (Istek "GET" "/api/alarm-events?status=TEMIZLENDI&size=1" $viewer).Govde | ConvertFrom-Json
    $kalanOlay = $beklenenOlay - $beklenenAktif
    Kontrol "AE" "status=TEMIZLENDI = toplam - aktif" $kalanOlay $te.totalItems ($te.totalItems -eq $kalanOlay)
    $ck = (Istek "GET" "/api/alarm-events?deviceId=$cihaz&size=100" $viewer).Govde | ConvertFrom-Json
    $baskaCihaz = @(@($ck.items) | Where-Object { $_ -and $_.deviceId -ne $cihaz }).Count
    Kontrol "AE" "cihaz süzgecinde başka cihaz yok" 0 $baskaCihaz ($baskaCihaz -eq 0)
    $sinirDisi = @(@($ej.items) | Where-Object { $_ -and ($_.minValue -gt $_.maxValue -or $_.readingCount -lt 1) }).Count
    Kontrol "AE" "her olayda en düşük <= en yüksek ve en az 1 ölçüm" 0 $sinirDisi ($sinirDisi -eq 0)
    foreach ($yol in @("/api/alarm-events?status=HATA", "/api/alarm-events?size=101", "/api/alarm-events?page=-1",
            "/api/alarm-events?deviceId=iki%20kelime")) { Kod-Kontrol "AE" "GET $yol" 400 (Istek "GET" $yol $viewer) }
    Bolum-Bitti "AE"

    Baslik "CORS (tarayıcı arayüzü için)"
    $onDenetim = @{ "Origin" = "http://localhost:5173"; "Access-Control-Request-Method" = "GET"; "Access-Control-Request-Headers" = "authorization" }
    $c = Istek "OPTIONS" "/api/readings" "" "" $onDenetim
    Kod-Kontrol "C" "izinli kaynak (localhost:5173) ön denetim" 200 $c
    Kontrol "C" "Access-Control-Allow-Origin" "http://localhost:5173" $c.Basliklar["Access-Control-Allow-Origin"] ($c.Basliklar["Access-Control-Allow-Origin"] -eq "http://localhost:5173")
    $onDenetim["Origin"] = "http://kotu.example"
    $c = Istek "OPTIONS" "/api/readings" "" "" $onDenetim
    Kod-Kontrol "C" "başka kaynak (kotu.example) reddedilir" 403 $c
    Bolum-Bitti "C"
}

# ------------------------------------------------------------------ çalıştır
$script:pgKullanici = Oku-Env "POSTGRES_USER"
$script:pgAdi = Oku-Env "POSTGRES_DB"
New-Item -ItemType Directory -Force -Path $logKlasoru | Out-Null
$rapor = Yeni-Sonuc-Yolu $logKlasoru   # var olan sonuç dosyasının üzerine yazılmaz
if ($Testler -eq "Entegrasyon") {   # kendi adıyla da var olanın üzerine yazılmaz (problem notları P24)
    $rapor = Join-Path $logKlasoru "entegrasyon-sonuc.txt"
    $sira = 2
    while (Test-Path -LiteralPath $rapor) { $rapor = Join-Path $logKlasoru "entegrasyon-sonuc-$sira.txt"; $sira++ }
}
if ($Kapsayici) { $script:pgKapsayici = $Kapsayici }
if ($Veritabani) {
    $script:pgAdi = $Veritabani
    $rapor = Join-Path $logKlasoru "sonuc-deneme.txt"   # deneme çıktısı kanıt sayılmaz, depoya girmez
}
$cikisKodu = 0
$calisti = $true
try {
    if ($Testler -eq "Entegrasyon") {
        if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) { throw "JAVA_HOME tanımlı değil." }
        $calisti = Test-Entegrasyon
    }
    else { Test-Api }
}
catch {
    if ($_.Exception.Message -eq $ILK_KALDI) {
        Yaz "Sonraki bölümler ÇALIŞTIRILMADI: bir kontrol KALDI (-IlkKalandaDur)" "Yellow"
    }
    else {
        Yaz ("HATA: " + $_.Exception.Message) "Red"
        $cikisKodu = 2
    }
}
finally {
    $kalan = @($script:sonuclar | Where-Object { -not $_.Gecti }).Count
    Baslik "ÖZET"
    Yaz ("  kontrol: {0}, geçen: {1}, kalan: {2}" -f $script:sonuclar.Count, ($script:sonuclar.Count - $kalan), $kalan)
    if (-not $calisti) { Yaz "  test ÇALIŞTIRILMADI (geçmiş sayılmaz)" "Yellow"; $cikisKodu = 3 }
    elseif ($cikisKodu -ne 0) { Yaz "  çalışma yarıda kaldı: sonuç GEÇMİŞ SAYILMAZ" "Red" }
    elseif ($kalan -gt 0) { $cikisKodu = 1 }
    Set-Content -LiteralPath $rapor -Value $script:cikti -Encoding UTF8
    Yaz ("  yazıldı: " + $rapor.Substring($kok.Length + 1))
}
exit $cikisKodu
