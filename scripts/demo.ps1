<#
.SYNOPSIS
  Demo: sensör simülatörünü demo ayarlarıyla bir kez çalıştırır (mükerrer ve alarm birlikte görünür).

.DESCRIPTION
  Önce yığının açık olduğunu denetler; kapalıysa ne yapılacağını söyleyip çıkar (kendisi başlatmaz ve durdurmaz).
  Açıksa çalıştıracağı docker compose komutunu ekrana yazar ve aynen onu çalıştırır. MQTT kullanıcı adı ve
  parolasını yalnızca docker compose .env dosyasından okuyup simülatör kapsayıcısına verir; bu betik ve terminal
  onları görmez, ortam değişkeni tanımlanmaz.

.PARAMETER Olay
  Alarm olayı oluşturur: 50 okumanın HEPSİ eşik dışıdır (her cihaza art arda 5), bir kısmı mükerrer gönderilir.
  Panelde "Alarm olayları" bölümünde 10 AKTİF olay görünür.

.PARAMETER Temizle
  Her cihaza bir normal okuma gönderir (10 okuma): açık olaylar TEMİZLENDİ olur.

.PARAMETER Yardim
  Kısa açıklama yazar; hiçbir şey çalıştırmaz.

.PARAMETER Sunum
  Ana demonun adımlarını sırayla çalıştırır; her adımdan sonra Enter bekler. Ekranda yalnızca adım başlığı,
  çalıştırılan komut ve panelde bakılacak yer görünür. Veri silmez; veritabanına demo satırları ekler.

.PARAMETER Yetki
  İzleyici (viewer) ile eşik güncellemeyi dener ve dönen HTTP kodunu yazar (beklenen 403). Parolayı .env'den
  okur; parola ve belirteç ekrana yazılmaz. Mevcut değerleri gönderdiği için eşik değişmez.

.PARAMETER Kuru
  Hiçbir şey çalıştırmaz, .env okumaz; yalnızca yapılacakları ve komutları yazar.

.EXAMPLE
  .\scripts\demo.ps1
.EXAMPLE
  .\scripts\demo.ps1 -Olay
.EXAMPLE
  .\scripts\demo.ps1 -Temizle
.EXAMPLE
  .\scripts\demo.ps1 -Yardim
.EXAMPLE
  .\scripts\demo.ps1 -Sunum
.EXAMPLE
  .\scripts\demo.ps1 -Sunum -Kuru
.EXAMPLE
  .\scripts\demo.ps1 -Yetki
#>
param([switch]$Olay, [switch]$Temizle, [switch]$Yardim, [switch]$Sunum, [switch]$Yetki, [switch]$Kuru)

$kok = Split-Path $PSScriptRoot -Parent
# Demo ayarları yalnızca burada: ekrana yazılan komut ile çalıştırılan komut aynı listeden üretilir
$normalDemo = @("--count=600", "--rate=20", "--anomaly-rate=0.05", "--duplicate-rate=0.2")
$olayDemo = @("--count=50", "--rate=10", "--anomaly-rate=1", "--duplicate-rate=0.2")
$temizleDemo = @("--count=10", "--rate=10", "--anomaly-rate=0", "--duplicate-rate=0")
# Normal değerler, sabit seed: sıcaklık üst eşiği 30 iken her seferinde sensor-004 ve sensor-010 alarmda kalır
$esikDemo = @("--count=100", "--rate=20", "--anomaly-rate=0", "--duplicate-rate=0", "--seed=67")
if (@(@($Olay.IsPresent, $Temizle.IsPresent, $Sunum.IsPresent, $Yetki.IsPresent) | Where-Object { $_ }).Count -gt 1) {
    Write-Host "-Olay, -Temizle, -Sunum ve -Yetki'den yalnızca biri kullanılabilir." -ForegroundColor Yellow
    exit 1
}
$secilen = if ($Olay) { $olayDemo } elseif ($Temizle) { $temizleDemo } else { $normalDemo }
$komut = @("compose", "run", "--rm", "simulator") + $secilen

if ($Yardim) {
    Write-Host "Kullanım:  .\scripts\demo.ps1           demoyu çalıştırır (yaklaşık 40 saniye)"
    Write-Host "           .\scripts\demo.ps1 -Olay     her cihaza art arda 5 eşik dışı okuma (AKTİF alarm olayları)"
    Write-Host "           .\scripts\demo.ps1 -Temizle  her cihaza 1 normal okuma (olaylar TEMİZLENDİ olur)"
    Write-Host "           .\scripts\demo.ps1 -Yardim   bu açıklama"
    Write-Host "           .\scripts\demo.ps1 -Sunum    ana demo, adım adım (her adımda Enter)"
    Write-Host "           .\scripts\demo.ps1 -Yetki    izleyici ile eşik güncelleme denemesi (403)"
    Write-Host "           -Kuru eklenirse hiçbir şey çalıştırmadan yapılacakları yazar"
    Write-Host ""
    Write-Host "Önkoşul:   Docker Desktop açık ve yığın ayakta:  docker compose up -d"
    Write-Host ""
    Write-Host "  (anahtarsız) docker compose run --rm simulator $($normalDemo -join ' ')"
    Write-Host "  -Olay        docker compose run --rm simulator $($olayDemo -join ' ')"
    Write-Host "  -Temizle     docker compose run --rm simulator $($temizleDemo -join ' ')"
    Write-Host ""
    Write-Host "  --count           benzersiz mesaj sayısı          --rate  saniyede mesaj"
    Write-Host "  --anomaly-rate    eşik dışı değer olasılığı (0-1)"
    Write-Host "  --duplicate-rate  aynı eventId ile tekrar gönderilme olasılığı (0-1)"
    Write-Host ""
    Write-Host "Dikkat: veritabanına gerçek satır ekler. Anahtarsız: 600 okuma, yaklaşık 30 alarm, 120 mükerrer;"
    Write-Host "-Olay: 50 okuma, 50 alarm, yaklaşık 10 mükerrer; -Temizle: 10 okuma."
    Write-Host "Panel:  web arayüzünde sayılar 3 saniyede bir güncellenir."
    exit 0
}

# ------------------------------------------------------------------ -Yetki: izleyici eşik değiştiremez
# İzleyici olarak giriş yapar; @{ Adres; Baslik } ya da $null döner. Parola ve belirteç ekrana yazılmaz.
function Izleyici-Oturumu {
    . (Join-Path $kok "scripts\ortak.ps1")
    $ayar = Join-Path $kok ".env"
    $port = Oku-Ayar "API_HOST_PORT" $ayar
    if (-not $port) { Write-Host "HATA: .env'de API_HOST_PORT yok" -ForegroundColor Yellow; return $null }
    $adres = "https://127.0.0.1:$port"
    # Sertifika doğrulaması kapatılmaz: CA Windows güven deposunda olmalı (README)
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    # Parola göndermeden önce: bu adresteki gerçekten sorgulama API'si mi?
    $bizim = $false
    try { Invoke-WebRequest -Uri "$adres/api/devices" -UseBasicParsing -TimeoutSec 10 | Out-Null }
    catch {
        $y = $_.Exception.Response
        $bizim = $y -and [int]$y.StatusCode -eq 401 -and [string]$y.Headers["WWW-Authenticate"] -like "Bearer*" -and
            [string]$y.ContentType -like "application/problem+json*"
    }
    if (-not $bizim) {
        Write-Host "127.0.0.1, $port numaralı portta sorgulama API'si yok ya da CA güven deposunda değil. Parola GÖNDERİLMEDİ." -ForegroundColor Yellow
        return $null
    }
    $parola = Oku-Ayar "VIEWER_PASSWORD" $ayar
    if (-not $parola) { Write-Host "HATA: .env'de VIEWER_PASSWORD yok" -ForegroundColor Yellow; return $null }
    try {
        $govde = @{ username = "viewer"; password = $parola } | ConvertTo-Json -Compress
        $oturum = Invoke-RestMethod -Uri "$adres/api/auth/login" -Method Post -ContentType "application/json" -Body $govde
    }
    catch { Write-Host "İzleyici girişi başarısız." -ForegroundColor Yellow; return $null }
    finally { $parola = $null; $govde = $null }

    return @{ Adres = $adres; Baslik = @{ Authorization = "Bearer $($oturum.token)" } }
}

# Sıcaklık eşiği satırı; okunamazsa $null
function Sicaklik-Esigi($oturum) {
    try { return (Invoke-RestMethod -Uri "$($oturum.Adres)/api/thresholds" -Headers $oturum.Baslik) | Where-Object { $_.sensorType -eq "TEMPERATURE" } }
    catch { return $null }
}

# Sıcaklık üst eşiği beklenen değerde mi? Değilse uyarır, düzeltilmesini bekleyip bir kez daha bakar. Eşiği değiştirmez.
function Esik-Dogrula([double]$beklenen) {
    if ($Kuru) { Komut-Yaz "eşik denetimi (kuru çalışma: yapılmadı); beklenen sıcaklık üst eşiği $beklenen"; return }
    foreach ($deneme in 1, 2) {
        $oturum = Izleyici-Oturumu
        $esik = if ($oturum) { Sicaklik-Esigi $oturum }
        $oturum = $null
        if ($esik -and [double]$esik.maxValue -eq $beklenen) {
            Write-Host "  doğrulandı: sıcaklık üst eşiği $beklenen" -ForegroundColor Green
            return
        }
        $bulunan = if ($esik) { $esik.maxValue } else { "okunamadı" }
        Write-Host "  DİKKAT: sıcaklık üst eşiği $bulunan, beklenen $beklenen. Yönetici sekmesinde $beklenen yazıp Kaydet." -ForegroundColor Red
        if ($deneme -eq 1) { $null = Read-Host "  [Enter] yeniden denetle" }
    }
}

# ------------------------------------------------------------------ -Yetki: izleyici eşik değiştiremez
function Yetki-Denemesi {
    if ($Kuru) {
        Write-Host "PUT /api/thresholds/TEMPERATURE (izleyici)" -ForegroundColor Cyan
        Write-Host "  (kuru çalışma: .env okunmadı, istek gönderilmedi; beklenen yanıt 403)"
        return 0
    }
    $oturum = Izleyici-Oturumu
    if (-not $oturum) { return 1 }
    $adres = $oturum.Adres
    $baslik = $oturum.Baslik
    # Mevcut değerler gönderilir: yetki denetimi çalışmasa bile eşik değerleri değişmez
    $esik = Sicaklik-Esigi $oturum
    if (-not $esik) { Write-Host "Eşikler okunamadı." -ForegroundColor Yellow; return 1 }
    $ayni = @{ minValue = $esik.minValue; maxValue = $esik.maxValue } | ConvertTo-Json -Compress
    Write-Host "PUT /api/thresholds/TEMPERATURE (izleyici)" -ForegroundColor Cyan
    try {
        $kod = [int](Invoke-WebRequest -Uri "$adres/api/thresholds/TEMPERATURE" -Method Put -Headers $baslik `
                -ContentType "application/json" -Body $ayni -UseBasicParsing).StatusCode
    }
    catch { $kod = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 0 } }
    finally { $oturum = $null; $baslik = $null }
    if ($kod -eq 403) { Write-Host "403" -ForegroundColor Green; return 0 }
    Write-Host "BEKLENMEYEN yanıt: $kod" -ForegroundColor Red
    return 1
}

# ------------------------------------------------------------------ -Sunum: ana demo, adım adım
function Adim-Basligi([int]$no, [string]$metin) { Write-Host ""; Write-Host "=== $no/9  $metin ===" -ForegroundColor Green }
function Hatirlatma([string]$metin) { Write-Host "  >> $metin" -ForegroundColor Yellow }
function Komut-Yaz([string]$metin) { Write-Host "  komut: $metin" -ForegroundColor Cyan }
function Bekle { if (-not $Kuru) { $null = Read-Host "`n  [Enter] sonraki adım" } }

function Dosya-Ac([string]$goreli) {
    Komut-Yaz "Invoke-Item $goreli"
    if (-not $Kuru) { Invoke-Item -LiteralPath (Join-Path $kok $goreli) }
}

# Simülatörü çalıştırır; ekrana yalnızca komutu ve gönderilen sayıları yazar
function Simulator-Adimi([string[]]$ayarlar) {
    $arg = @("compose", "run", "--rm", "-T", "simulator") + $ayarlar
    Komut-Yaz "docker $($arg -join ' ')"
    if ($Kuru) { return }
    $eski = [Console]::OutputEncoding
    try {
        [Console]::OutputEncoding = [Text.Encoding]::UTF8   # kapsayıcı UTF-8 yazar (Türkçe özet satırları)
        $cikti = @(& docker @arg 2>&1 | ForEach-Object { "$_" })
        $kod = $LASTEXITCODE
    }
    finally { [Console]::OutputEncoding = $eski }
    $sayi = Ozet-Oku $cikti
    if ($kod -ne 0 -or $null -eq $sayi) {
        Write-Host "  HATA (çıkış kodu $kod). Son satırlar:" -ForegroundColor Red
        $cikti | Select-Object -Last 8 | ForEach-Object { Write-Host "    $_" }
        Write-Host "  Plan B: kopya kâğıdındaki ekran görüntüsüne geçin." -ForegroundColor Yellow
        return
    }
    Write-Host "  gönderildi: $($sayi.Yeni) yeni, $($sayi.Kopya) kopya  ->  panelde okuma +$($sayi.Yeni), engellenen mükerrer +$($sayi.Kopya)"
}

# Simülatör özetinden "benzersiz" ve "mükerrer" sayıları; özet yoksa $null
function Ozet-Oku([string[]]$satirlar) {
    $yeni = $null
    $kopya = $null
    foreach ($satir in $satirlar) {
        if ($satir -cmatch 'benzersiz gönderilen\s*:\s*(\d+)') { $yeni = $matches[1] }
        if ($satir -cmatch 'mükerrer gönderilen\s*:\s*(\d+)') { $kopya = $matches[1] }
    }
    if ($null -eq $yeni -or $null -eq $kopya) { return $null }
    return @{ Yeni = $yeni; Kopya = $kopya }
}

function Sunum-Calistir {
    Adim-Basligi 1 "Mimari (Şekil 2.1)"
    Dosya-Ac "docs\diyagramlar\07-mimari-guncel.png"
    Bekle

    Adim-Basligi 2 "Sistem ayakta (anlık kontrol)"
    Komut-Yaz 'docker compose ps --format "table {{.Service}}\t{{.Status}}"'
    if (-not $Kuru) { & docker compose ps --format "table {{.Service}}\t{{.Status}}" | Out-Host }
    Bekle

    Adim-Basligi 3 "Veri akışı"
    Hatirlatma "Panelde (izleyici) sol menüden 'Son kaydedilen okumalar' bölümünü aç"
    Simulator-Adimi @("--count=100", "--rate=20", "--anomaly-rate=0", "--duplicate-rate=0")
    Bekle

    Adim-Basligi 4 "Mükerrer gönderim"
    Hatirlatma "Panelde 'Engellenen mükerrer' kartı ve sol menüde 'Engellenen mükerrerler'"
    Simulator-Adimi @("--count=100", "--rate=20", "--anomaly-rate=0", "--duplicate-rate=0.3")
    Bekle

    Adim-Basligi 5 "Eşik dışı okumalar: alarm olayları"
    Hatirlatma "Panelde sol menüde 'Alarm olayları', Durum = AKTİF; sonra 'Sensörler': alarmlı sensörün grafiği"
    Simulator-Adimi $olayDemo
    Bekle

    Adim-Basligi 6 "Değerler normale döner: olaylar kapanır"
    Hatirlatma "'Alarm olayları'nda Durum = TEMİZLENDİ; 'Sensörler'de hepsi Normal"
    Simulator-Adimi $temizleDemo
    Bekle

    Adim-Basligi 7 "Eşik değişikliğinin etkisi"
    Hatirlatma "Yönetici sekmesi: 'Eşikler' > Sıcaklık üst eşiği 30 > Kaydet"
    Hatirlatma "Söyle: yeni eşik yalnız bundan sonra işlenen ölçümlere uygulanır; geçmiş alarmlar değişmez."
    if (-not $Kuru) { $null = Read-Host "`n  [Enter] eşiği kaydettikten sonra" }
    Esik-Dogrula 30
    Simulator-Adimi $esikDemo
    Hatirlatma "İzleyici sekmesi: zil 2; 'Sensörler'de sensor-004 ve sensor-010 Alarm; sensor-004'e tıkla: üst eşik çizgisi 30"
    Bekle
    Hatirlatma "Yönetici sekmesi: Sıcaklık üst eşiği 50 > Kaydet"
    if (-not $Kuru) { $null = Read-Host "`n  [Enter] eşiği kaydettikten sonra" }
    Esik-Dogrula 50
    Simulator-Adimi $temizleDemo
    Hatirlatma "İzleyici sekmesi: zil 0, 'Sensörler'de hepsi Normal"
    Esik-Dogrula 50
    Bekle

    Adim-Basligi 8 "Rol farkı"
    Hatirlatma "Yönetici sekmesine geç: 'Eşikler'. İzleyicide Kaydet düğmesi yok."
    $null = Yetki-Denemesi   # izleyici API'ye doğrudan istek atar: 403 (eşik değişmez)
    Bekle

    Adim-Basligi 9 "Yük testi sonucu"
    Dosya-Ac "docs\test-results\u11b-yuk\hiz.png"
    Write-Host ""
    Write-Host "Sunum adımları bitti." -ForegroundColor Green
}

Push-Location $kok
try {
    if ($Yetki) { exit (Yetki-Denemesi) }
    if ($Sunum -and $Kuru) { Sunum-Calistir; exit 0 }
    if ($Kuru) {
        Write-Host "Çalıştırılacak komut (kuru çalışma, çalıştırılmadı):" -ForegroundColor Cyan
        Write-Host "  docker $($komut -join ' ')" -ForegroundColor Cyan
        exit 0
    }

    docker info *> $null
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Docker'a ulaşılamıyor. Docker Desktop'ı açıp hazır olmasını bekleyin, sonra:" -ForegroundColor Yellow
        Write-Host "  docker compose up -d"
        Write-Host "  .\scripts\demo.ps1"
        exit 1
    }

    $calisan = @(docker compose ps --status running --services 2>$null)
    $eksik = @(@("mosquitto", "kafka", "postgres", "ingestion", "processing", "query-api", "web-ui") |
        Where-Object { $calisan -notcontains $_ })
    if ($eksik.Count -gt 0) {
        Write-Host "Yığın açık değil; çalışmayan servisler: $($eksik -join ', ')" -ForegroundColor Yellow
        Write-Host "Önce şunu çalıştırın (proje klasöründe), sonra bu betiği yeniden deneyin:"
        Write-Host "  docker compose up -d"
        exit 1
    }

    if ($Sunum) { Sunum-Calistir; exit 0 }

    Write-Host "Çalıştırılan komut:" -ForegroundColor Cyan
    Write-Host "  docker $($komut -join ' ')" -ForegroundColor Cyan
    Write-Host ""
    & docker @komut
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
