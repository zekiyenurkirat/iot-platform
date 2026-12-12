<#
.SYNOPSIS
  Demo: sensör simülatörünü demo ayarlarıyla bir kez çalıştırır (mükerrer ve alarm birlikte görünür).

.DESCRIPTION
  Önce yığının açık olduğunu denetler; kapalıysa ne yapılacağını söyleyip çıkar (kendisi başlatmaz ve durdurmaz).
  Açıksa çalıştıracağı docker compose komutunu ekrana yazar ve aynen onu çalıştırır. MQTT kullanıcı adı ve
  parolasını yalnızca docker compose .env dosyasından okuyup simülatör kapsayıcısına verir; bu betik ve terminal
  onları görmez, ortam değişkeni tanımlanmaz.

.PARAMETER Yardim
  Kısa açıklama yazar; hiçbir şey çalıştırmaz.

.EXAMPLE
  .\scripts\demo.ps1
.EXAMPLE
  .\scripts\demo.ps1 -Yardim
#>
param([switch]$Yardim)

$kok = Split-Path $PSScriptRoot -Parent
# Demo ayarları yalnızca burada: ekrana yazılan komut ile çalıştırılan komut aynı listeden üretilir
$komut = @("compose", "run", "--rm", "simulator",
    "--count=600", "--rate=20", "--anomaly-rate=0.05", "--duplicate-rate=0.2")

if ($Yardim) {
    Write-Host "Kullanım:  .\scripts\demo.ps1          demoyu çalıştırır (yaklaşık 40 saniye)"
    Write-Host "           .\scripts\demo.ps1 -Yardim  bu açıklama"
    Write-Host ""
    Write-Host "Önkoşul:   Docker Desktop açık ve yığın ayakta:  docker compose up -d"
    Write-Host "Komut:     docker $($komut -join ' ')"
    Write-Host ""
    Write-Host "  --count=600           600 benzersiz mesaj"
    Write-Host "  --rate=20             saniyede 20 mesaj"
    Write-Host "  --anomaly-rate=0.05   mesajların yaklaşık %5'i eşik dışı (alarm üretir)"
    Write-Host "  --duplicate-rate=0.2  yaklaşık %20'si aynı eventId ile tekrar gönderilir"
    Write-Host ""
    Write-Host "Dikkat: veritabanına gerçek satır ekler (600 okuma, yaklaşık 120 mükerrer kaydı, yaklaşık 30 alarm)."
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
