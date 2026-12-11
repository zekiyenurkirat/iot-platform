<#
.SYNOPSIS
  admin ya da viewer icin yeni parola belirler: veritabanindaki BCrypt ozetini ve .env'deki satiri gunceller.
  Parola ekrana yazilmaz (gizli giris), komut satirina ve loga girmez.

.DESCRIPTION
  Parolalar ilk kurulumda .env'den Flyway'in V3 gocune verilir ve veritabaninda yalnizca ozeti saklanir; V3 bir kez
  calistigi icin .env'yi sonradan degistirmek tek basina yetmez (ADR-0004). Bu betik ikisini birlikte degistirir.
  Parola: 12-72 karakter, yalnizca harf ve rakam. Calismasi icin iot-postgres acik olmali.

.EXAMPLE
  .\scripts\parola-ayarla.ps1 -Kullanici viewer
#>
param(
    [Parameter(Mandatory = $true)][ValidateSet("admin", "viewer")][string]$Kullanici,
    [string]$Veritabani = "iotdb"
)

$ErrorActionPreference = "Stop"

function Parola-Metni([securestring]$s) {
    $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
}

# Veritabani ozetini gunceller, dogrular, sonra .env satirini degistirir. Parola yalnizca bellekte ve ortam degiskeninde.
function Parola-Uygula([string]$kullanici, [securestring]$yeni, [string]$db, [string]$envDosyasi) {
    $parola = Parola-Metni $yeni
    # Üst sınır BCrypt'in 72 baytıdır; yalnızca harf ve rakam olduğu için karakter sayısı bayt sayısına eşittir
    if ($parola -cnotmatch '^[A-Za-z0-9]{12,72}$') { throw "Parola 12-72 karakter, yalnizca harf ve rakam olmali" }
    $satirlar = [System.IO.File]::ReadAllLines($envDosyasi)
    $dbKullanici = ($satirlar | Where-Object { $_ -cmatch '^POSTGRES_USER=' } | Select-Object -First 1) -replace '^POSTGRES_USER=', ''
    if (-not $dbKullanici) { $dbKullanici = "iot" }

    # SQL base64 ile tasinir (tirnak/BOM sorunu olmaz); parola -e ile ortam degiskeninden okunur, komut satirina girmez
    $sql = "\getenv p YENI_PAROLA`n" +
        "UPDATE users SET password_hash = crypt(:'p', gen_salt('bf', 10)) WHERE username = '$kullanici';`n" +
        "SELECT count(*) FROM users WHERE username = '$kullanici' AND password_hash = crypt(:'p', password_hash);`n"
    $b64 = [Convert]::ToBase64String([System.Text.Encoding]::ASCII.GetBytes($sql))
    $env:YENI_PAROLA = $parola
    try {
        $cikti = docker exec -e YENI_PAROLA iot-postgres sh -c "echo $b64 | base64 -d | psql -U $dbKullanici -d $db -tAq -v ON_ERROR_STOP=1"
        if ($LASTEXITCODE -ne 0) { throw "psql basarisiz (cikis $LASTEXITCODE)" }
    }
    finally { Remove-Item Env:YENI_PAROLA -ErrorAction SilentlyContinue }
    if (([string]($cikti | Select-Object -Last 1)).Trim() -ne "1") { throw "Dogrulama basarisiz: kullanici bulunamadi ya da ozet uyusmuyor" }

    $anahtar = $kullanici.ToUpperInvariant() + "_PASSWORD"
    $bulundu = $false
    $yeniSatirlar = foreach ($s in $satirlar) {
        if ($s -cmatch ("^" + $anahtar + "=")) { $bulundu = $true; "$anahtar=$parola" } else { $s }
    }
    if (-not $bulundu) { $yeniSatirlar = @($yeniSatirlar) + "$anahtar=$parola" }
    # .env BOM'suz UTF-8 kalir (docker compose icin)
    [System.IO.File]::WriteAllLines($envDosyasi, [string[]]$yeniSatirlar, (New-Object System.Text.UTF8Encoding($false)))
    $parola = $null
}

$kok = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$ilk = Read-Host -AsSecureString "Yeni parola ($Kullanici, gorunmez)"
$ikinci = Read-Host -AsSecureString "Yeni parola tekrar"
if ((Parola-Metni $ilk) -cne (Parola-Metni $ikinci)) { Write-Host "HATA: iki giris ayni degil"; exit 1 }
try { Parola-Uygula $Kullanici $ilk $Veritabani (Join-Path $kok ".env") }
catch { Write-Host ("HATA: " + $_.Exception.Message); exit 1 }
Write-Host "$Kullanici parolasi veritabaninda ($Veritabani) ve .env'de guncellendi. Parola ekrana yazilmadi."
