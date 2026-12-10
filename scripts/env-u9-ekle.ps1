<#
.SYNOPSIS
  U9 için .env'e eksik parola anahtarlarını rastgele değerlerle ekler ve MQTT_HOST_PORT'u TLS portu yapar.

.DESCRIPTION
  Değerler kriptografik rastgele üreteçle (32 harf/rakam) üretilir; ekrana YAZILMAZ, yalnızca anahtar adları yazılır.
  Var olan değerler DEĞİŞTİRİLMEZ (yalnızca MQTT_HOST_PORT güncellenir). Önce .env'in kopyası .env.u9-yedek olarak
  alınır (depoya girmez).

.EXAMPLE
  .\scripts\env-u9-ekle.ps1
#>
param([string]$EnvDosyasi = "", [string]$MqttPortu = "8883")

$ErrorActionPreference = "Stop"
$kok = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
if (-not $EnvDosyasi) { $EnvDosyasi = Join-Path $kok ".env" }
if (-not (Test-Path -LiteralPath $EnvDosyasi)) { Write-Host "HATA: $EnvDosyasi yok"; exit 4 }

$yedek = "$EnvDosyasi.u9-yedek"
if (-not (Test-Path -LiteralPath $yedek)) { Copy-Item -LiteralPath $EnvDosyasi -Destination $yedek }

function Rastgele([int]$uzunluk = 32) {
    $harfler = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    $uretec = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $bayt = New-Object byte[] 1
    $sonuc = New-Object System.Text.StringBuilder
    while ($sonuc.Length -lt $uzunluk) {
        $uretec.GetBytes($bayt)
        if ($bayt[0] -lt 248) { [void]$sonuc.Append($harfler[$bayt[0] % 62]) }   # 248 = 4*62: yanlılık yok
    }
    return $sonuc.ToString()
}

$satirlar = New-Object System.Collections.Generic.List[string]
foreach ($s in [System.IO.File]::ReadAllLines($EnvDosyasi)) { $satirlar.Add($s) }
$eklenen = @()
foreach ($anahtar in @("CA_KEY_PASSWORD", "API_KEYSTORE_PASSWORD", "MQTT_SIMULATOR_PASSWORD", "MQTT_INGESTION_PASSWORD",
        "MQTT_HEALTH_PASSWORD", "DB_FLYWAY_PASSWORD", "DB_PROCESSING_PASSWORD", "DB_API_PASSWORD")) {
    if (-not ($satirlar | Where-Object { $_ -cmatch "^$anahtar=.+" })) {
        $bos = $satirlar.FindIndex([Predicate[string]] { param($x) $x -cmatch "^$anahtar=\s*$" })
        if ($bos -ge 0) { $satirlar[$bos] = "$anahtar=$(Rastgele)" } else { $satirlar.Add("$anahtar=$(Rastgele)") }
        $eklenen += $anahtar
    }
}
$port = $satirlar.FindIndex([Predicate[string]] { param($x) $x -cmatch "^MQTT_HOST_PORT=" })
if ($port -ge 0) { $satirlar[$port] = "MQTT_HOST_PORT=$MqttPortu" } else { $satirlar.Add("MQTT_HOST_PORT=$MqttPortu") }

# BOM'suz UTF-8 (docker compose için)
[System.IO.File]::WriteAllLines($EnvDosyasi, $satirlar.ToArray(), (New-Object System.Text.UTF8Encoding($false)))
Write-Host ("Eklenen anahtarlar (degerler yazilmaz): " + $(if ($eklenen) { $eklenen -join ", " } else { "yok (hepsi vardi)" }))
Write-Host "MQTT_HOST_PORT=$MqttPortu yapildi. Onceki hali: $(Split-Path $yedek -Leaf)"
