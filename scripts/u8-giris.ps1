<#
.SYNOPSIS
  API'ye .env'deki parolayla giris yapar ve belirteci PANOYA kopyalar (ekrana parola da belirtec de yazmaz).

.DESCRIPTION
  Swagger UI'de "Authorize" dugmesine basip Ctrl+V yapin. Belirtec 60 dakika gecerlidir. Panoda kaldigi icin
  isiniz bitince baska bir sey kopyalayin. Parola: admin icin ADMIN_PASSWORD, viewer icin VIEWER_PASSWORD (.env).

.EXAMPLE
  .\scripts\u8-giris.ps1 -Kullanici viewer
#>
param(
    [Parameter(Mandatory = $true)][ValidateSet("admin", "viewer")][string]$Kullanici,
    [string]$Adres = "https://127.0.0.1:8443"
)

$ErrorActionPreference = "Stop"
$kok = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$anahtar = $Kullanici.ToUpperInvariant() + "_PASSWORD"
$satir = Get-Content -LiteralPath (Join-Path $kok ".env") | Where-Object { $_ -cmatch ("^" + $anahtar + "=") } | Select-Object -First 1
if (-not $satir) { Write-Host "HATA: .env'de $anahtar yok"; exit 4 }
$parola = ($satir -split '=', 2)[1].Trim().Trim('"').Trim("'")

# Sertifika dogrulamasi kapatilmaz: CA Windows guven deposunda olmali (README)
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
# Parola gondermeden once: bu adresteki gercekten sorgulama API'si mi? (port baska bir programda olabilir)
$bizim = $false
try { Invoke-WebRequest -Uri "$Adres/api/devices" -UseBasicParsing -TimeoutSec 10 | Out-Null }
catch {
    $y = $_.Exception.Response
    $bizim = $y -and [int]$y.StatusCode -eq 401 -and [string]$y.Headers["WWW-Authenticate"] -like "Bearer*" -and
        [string]$y.ContentType -like "application/problem+json*"
}
if (-not $bizim) {
    Write-Host "$Adres adresinde sorgulama API'si yok: API kapali, portu baska bir program tutuyor ya da CA guven deposunda degil. Parola GONDERILMEDI."
    Write-Host "API'yi baslatin: .\scripts\run-query-api.ps1"
    exit 1
}

$govde = @{ username = $Kullanici; password = $parola } | ConvertTo-Json -Compress
try {
    $yanit = Invoke-RestMethod -Uri "$Adres/api/auth/login" -Method Post -ContentType "application/json" -Body $govde
}
catch {
    $kod = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { "baglanti yok" }
    Write-Host "Giris basarisiz ($kod)."
    if ($kod -eq 401) { Write-Host ".env'deki parola veritabanindakiyle ayni degil. Yeni parola: .\scripts\parola-ayarla.ps1 -Kullanici $Kullanici" }
    elseif ($kod -eq 503) { Write-Host "API calisiyor ama veritabanina ulasamiyor. Kapsayicilar acik mi? docker compose up -d" }
    else { Write-Host "API calisiyor mu? .\scripts\run-query-api.ps1" }
    exit 1
}
finally { $parola = $null; $govde = $null }

Set-Clipboard -Value $yanit.token
Write-Host ("Giris basarili: kullanici=$Kullanici rol=$($yanit.role) sure=$($yanit.expiresIn) sn")
Write-Host "Belirtec panoya kopyalandi (ekrana yazilmaz). Swagger UI > Authorize > Ctrl+V."
