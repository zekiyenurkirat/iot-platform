# Betiklerin ortak işlevleri (nokta ile yüklenir). Gizli değerler yalnızca ALT SÜRECİN ortamına verilir:
# bu terminalde hiçbir ortam değişkeni tanımlanmaz, değerler ekrana ve komut satırına yazılmaz.
# Dosya BOM'lu UTF-8'dir (Windows PowerShell 5.1 için).

# .env'den tek bir anahtar; yoksa ya da boşsa $null
function Oku-Ayar([string]$anahtar, [string]$dosya) {
    if (-not (Test-Path -LiteralPath $dosya)) { return $null }
    # -cmatch: Türkçe yerel ayarda -match 'I' harfini kaçırır (problem notları P5)
    $satir = Get-Content -LiteralPath $dosya -Encoding UTF8 | Where-Object { $_ -cmatch ("^" + $anahtar + "=") } | Select-Object -First 1
    if (-not $satir) { return $null }
    $deger = ($satir -split '=', 2)[1].Trim().Trim('"').Trim("'")
    if ($deger) { return $deger }
    return $null
}

# İstenen anahtarların hepsi; eksik varsa hepsinin adını söyleyip hata verir (değer yazılmaz)
function Zorunlu-Ayarlar([string[]]$anahtarlar, [string]$dosya) {
    $sonuc = @{}
    $eksik = @()
    foreach ($a in $anahtarlar) {
        $v = Oku-Ayar $a $dosya
        if ($null -eq $v) { $eksik += $a } else { $sonuc[$a] = $v }
    }
    if ($eksik.Count -gt 0) { throw (".env'de eksik ya da boş: " + ($eksik -join ", ")) }
    return $sonuc
}

function Tirnakli([string]$a) {
    if ($a -eq "" -or $a -match '[\s"]') { return '"' + $a.Replace('"', '\"') + '"' }
    return $a
}

# Alt süreci bu konsolda çalıştırır (Ctrl+C ona da gider); ortam değişkenleri yalnızca ona eklenir. Çıkış kodunu döndürür.
function Calistir([string]$program, [string[]]$argumanlar, [hashtable]$ortam = @{}, [switch]$Sessiz) {
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $program
    $psi.Arguments = ($argumanlar | ForEach-Object { Tirnakli $_ }) -join " "
    $psi.WorkingDirectory = (Get-Location).ProviderPath
    $psi.UseShellExecute = $false
    foreach ($ad in $ortam.Keys) { $psi.EnvironmentVariables[$ad] = [string]$ortam[$ad] }
    if ($Sessiz) { $psi.RedirectStandardOutput = $true; $psi.RedirectStandardError = $true }
    $surec = [System.Diagnostics.Process]::Start($psi)
    if ($Sessiz) { $cikti = $surec.StandardOutput.ReadToEndAsync(); $hata = $surec.StandardError.ReadToEndAsync() }
    try {
        while (-not $surec.WaitForExit(200)) { }
    }
    finally {
        # Ctrl+C: servis kapanışını (özet yazımı) bitirsin
        if (-not $surec.HasExited) { [void]$surec.WaitForExit(30000) }
    }
    if ($Sessiz -and $surec.ExitCode -ne 0) { Write-Host ($hata.Result + $cikti.Result) }
    return $surec.ExitCode
}

function OpenSsl-Yolu {
    $git = Join-Path $env:ProgramFiles "Git\mingw64\bin\openssl.exe"
    if (Test-Path -LiteralPath $git) { return $git }
    $c = Get-Command openssl.exe -ErrorAction SilentlyContinue
    if ($c) { return $c.Source }
    throw "openssl bulunamadı (Git for Windows ile gelir)"
}

# U11: servisler artık compose'da da çalışabiliyor. Bilgisayarda ikinci bir kopya başlatmak aynı tüketici grubunu
# bölüşür ya da aynı MQTT kimliğiyle ötekini düşürür.
$ALTYAPI_SERVISLERI = @("mosquitto", "kafka", "kafka-init", "postgres", "db-roles", "flyway")

# Verilen servislerin bu projenin compose kopyalarında (iot-platform, iot-temiz, iot-yuk ...) ÇALIŞAN kapsayıcı adları;
# başka projelerin aynı adlı servisleri sayılmaz
function Calisan-Compose-Servisi([string[]]$servisler) {
    foreach ($x in $servisler) {
        docker ps --filter "label=com.docker.compose.service=$x" --format "{{.Names}}|{{.Labels}}" 2>$null |
            Where-Object { $_ -match "com\.docker\.compose\.project=iot-" } | ForEach-Object { ($_ -split "\|")[0] }
    }
}

