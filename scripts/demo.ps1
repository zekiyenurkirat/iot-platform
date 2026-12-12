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
  Panelde "Alarm olayları" sekmesinde 10 AKTİF olay görünür.

.PARAMETER Temizle
  Her cihaza bir normal okuma gönderir (10 okuma): açık olaylar TEMİZLENDİ olur.

.PARAMETER Yardim
  Kısa açıklama yazar; hiçbir şey çalıştırmaz.

.EXAMPLE
  .\scripts\demo.ps1
.EXAMPLE
  .\scripts\demo.ps1 -Olay
.EXAMPLE
  .\scripts\demo.ps1 -Temizle
.EXAMPLE
  .\scripts\demo.ps1 -Yardim
#>
param([switch]$Olay, [switch]$Temizle, [switch]$Yardim)

$kok = Split-Path $PSScriptRoot -Parent
# Demo ayarları yalnızca burada: ekrana yazılan komut ile çalıştırılan komut aynı listeden üretilir
$normalDemo = @("--count=600", "--rate=20", "--anomaly-rate=0.05", "--duplicate-rate=0.2")
$olayDemo = @("--count=50", "--rate=10", "--anomaly-rate=1", "--duplicate-rate=0.2")
$temizleDemo = @("--count=10", "--rate=10", "--anomaly-rate=0", "--duplicate-rate=0")
if ($Olay -and $Temizle) {
    Write-Host "-Olay ve -Temizle birlikte kullanılamaz." -ForegroundColor Yellow
    exit 1
}
$secilen = if ($Olay) { $olayDemo } elseif ($Temizle) { $temizleDemo } else { $normalDemo }
$komut = @("compose", "run", "--rm", "simulator") + $secilen

if ($Yardim) {
    Write-Host "Kullanım:  .\scripts\demo.ps1           demoyu çalıştırır (yaklaşık 40 saniye)"
    Write-Host "           .\scripts\demo.ps1 -Olay     her cihaza art arda 5 eşik dışı okuma (AKTİF alarm olayları)"
    Write-Host "           .\scripts\demo.ps1 -Temizle  her cihaza 1 normal okuma (olaylar TEMİZLENDİ olur)"
    Write-Host "           .\scripts\demo.ps1 -Yardim   bu açıklama"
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

Push-Location $kok
try {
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

    Write-Host "Çalıştırılan komut:" -ForegroundColor Cyan
    Write-Host "  docker $($komut -join ' ')" -ForegroundColor Cyan
    Write-Host ""
    & docker @komut
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
