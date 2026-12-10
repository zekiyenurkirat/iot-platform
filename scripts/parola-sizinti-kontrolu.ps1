# U4 kaniti (N4: parolalar kodda ve depoda degil): duz parola nerelerde gorunuyor?
# Calistirma (PowerShell, proje klasorunde; docker compose up -d ile yigin acik olmali):
#   .\scripts\parola-sizinti-kontrolu.ps1
# Betik .env'deki butun parola ve anahtarlari okur, asagidaki yerlerde arar ve YALNIZCA SAYILARI yazar; parolalarin kendisi
# ekrana yazilmaz. Her satir "eslesen / taranan" seklindedir. Beklenen: eslesen 0, taranan 0'dan buyuk
# (taranan 0 olsaydi bos kaynak yuzunden bos bir "0" olurdu).
# (Cikti ASCII: Windows PowerShell 5.1'de Turkce harfler bozulabilir, bkz. docs/karsilasilan-problemler-notlari.md P1.)

$ErrorActionPreference = "Stop"
Set-Location (Split-Path -Parent $PSScriptRoot)

if (-not (Test-Path .env)) { Write-Host "HATA: .env yok"; exit 4 }
$degerler = @{}
# -cmatch (buyuk/kucuk harfe duyarli): Turkce yerel ayarda -match, [A-Z] icinde 'I' harfini kacirir (P5)
Get-Content .env | Where-Object { $_ -cmatch '^[A-Z_]+=' } | ForEach-Object {
    $k, $v = $_ -split '=', 2
    $degerler[$k] = $v.Trim()
}
$parolalar = @($degerler.Keys | Where-Object { $_ -cmatch 'PASSWORD$|SECRET$' } | ForEach-Object { $degerler[$_] } | Where-Object { $_ })
if (@($parolalar).Count -lt 3) { Write-Host "HATA: .env icinde parolalar tanimli olmali"; exit 4 }

function Satirlar($metin) { if ($null -eq $metin) { @() } else { @(($metin | Out-String) -split "`r?`n" | Where-Object { $_ -ne "" }) } }

function Sonuc([string]$etiket, [string[]]$satirlar) {
    $eslesen = 0
    foreach ($s in $satirlar) {
        foreach ($p in $parolalar) { if ($s.Contains($p)) { $eslesen++; break } }
    }
    Write-Host ("  {0,-38}: {1} / {2}" -f $etiket, $eslesen, @($satirlar).Count)
}

$kullanici = $degerler["POSTGRES_USER"]; $veritabani = $degerler["POSTGRES_DB"]
$psql = @("exec", "iot-postgres", "psql", "-U", $kullanici, "-d", $veritabani, "-tAc")

Write-Host "Duz parola nerelerde? (eslesen satir / taranan satir; eslesen 0 beklenir)"
Sonuc "docker compose logs flyway"           (Satirlar (docker compose logs flyway --no-log-prefix 2>&1))
Sonuc "flyway_schema_history (tum sutunlar)" (Satirlar (& docker @psql "select row_to_json(h) from flyway_schema_history h"))
Sonuc "postgres konteyner gunlugu"           (Satirlar (docker compose logs postgres --no-log-prefix 2>&1))
Sonuc "users tablosu"                        (Satirlar (& docker @psql "select username, password_hash from users"))

# Depo: proje klasorundeki tum METIN dosyalari (.git, target, .idea, tools haric; .env aranmaz).
# Not: dosya listesi git ls-files'tan alinmaz; Turkce karakterli dosya adlarini tirnak ve kacisla verdigi icin yol okunamaz.
$uzantilar = "*.md", "*.sql", "*.yml", "*.yaml", "*.xml", "*.java", "*.ps1", "*.py", "*.puml", "*.conf", "*.txt",
             "*.json", "*.properties", "*.cmd", "*.example", "*.ts", "*.conf"
$dosyalar = Get-ChildItem -Recurse -File -Include $uzantilar |
    Where-Object { $_.FullName -notmatch '\\(\.git|target|\.idea|tools)\\' }
$tum = New-Object System.Collections.Generic.List[string]
foreach ($d in $dosyalar) {
    $icerik = Get-Content -LiteralPath $d.FullName -ErrorAction SilentlyContinue
    if ($icerik) { foreach ($satir in $icerik) { $tum.Add([string]$satir) } }
}
Sonuc ("depo metin dosyalari (" + @($dosyalar).Count + " dosya)") $tum.ToArray()

Write-Host ""
Write-Host "Hash dogru mu? (kullanici | kendi parolasiyla eslesti mi: t = evet)"
foreach ($ad in @(@("admin", "ADMIN_PASSWORD"), @("viewer", "VIEWER_PASSWORD"))) {
    $p = $degerler[$ad[1]]
    $sql = "select username, password_hash = crypt('$p', password_hash) from users where username = '" + $ad[0] + "';"
    $sonuc = $sql | docker exec -i iot-postgres psql -U $kullanici -d $veritabani -tA
    Write-Host ("  " + (($sonuc | Out-String).Trim()))
}
