<#
.SYNOPSIS
  U11c: OWASP ZAP ile yalnızca kendi sorgulama API'mizin taranması (anonim, viewer, admin).

.DESCRIPTION
  Tarama ayrı, boş disklerli bir compose projesinde (iot-zap) ve Docker "iç ağ"ında yapılır: internete ve bu
  bilgisayara yol yoktur. ZAP, API kapsayıcısının ağ alanında https://localhost:8443'ü tarar.
  Demo yığını -v OLMADAN durdurulur ve sonunda geri açılır. Veri SİLMEZ; iot-zap diskleri kalır.
  Parolalar .env'den yalnızca bellekte okunur; belirteç ekrana ve dosyaya yazılmaz, ZAP'e ortam değişkeniyle verilir.
  ZAP imajı önceden indirilmiş olmalı: zaproxy/zap-stable.

.PARAMETER Ornekli
  viewer ve admin koşularını, geçerli örnek değerlerle zenginleştirilmiş API tanımıyla yapar. ZAP'in kendi ürettiği
  değerler girdi denetiminde (400/404) kaldığı için sorgu parametreleri aksi halde sorguya ulaşmaz. Servis değişmez.

.PARAMETER Sonra
  Düzeltme sonrası yineleme: anonim (yayımlanan tanım) + viewer ve admin (örnek değerli tanım). Dosya adlarına
  "-sonra" eklenir; önceki sonuçların üzerine yazılmaz.

.PARAMETER SadeceHazirlik
  Projeyi açar, ağın iç ağ olduğunu ve girişin çalıştığını denetler; tarama yapmaz.

.PARAMETER Klasor
  Sonuçların yazılacağı docs\test-results altındaki klasör. Yeni bir uç eklendikten sonraki yineleme eski
  kanıtların üzerine yazmasın diye ayrı klasör verilir (ör. -Sonra -Klasor u12c-zap).

.EXAMPLE
  .\scripts\u11c-zap-taramasi.ps1
#>
param([switch]$SadeceHazirlik, [switch]$Ornekli, [switch]$Sonra,
    [ValidatePattern('^[a-z0-9-]+$')][string]$Klasor = "u11c-zap")

. (Join-Path $PSScriptRoot "ortak.ps1")
$ErrorActionPreference = "Continue"
$kok = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$envDosyasi = Join-Path $kok ".env"
$sonucKlasoru = Join-Path $kok "docs\test-results\$Klasor"
$calisma = Join-Path $kok ".tmp\zap-wrk"          # ZAP'in yazdığı ham dosyalar (git dışında)
$PROJE = "iot-zap"
$IMAJ = "zaproxy/zap-stable:latest"
$satirlar = New-Object System.Collections.Generic.List[string]
$ozetAdi = if ($Sonra) { "ozet-sonra.txt" } elseif ($Ornekli) { "ozet-ornekli.txt" } else { "ozet.txt" }

function Yaz([string]$m) { $satirlar.Add($m); Write-Host $m }
function Dc([string[]]$argumanlar) {
    return @(& docker @(@("compose", "-f", "docker-compose.yml", "-f", "docker-compose.zap.yml", "-p", $PROJE) + $argumanlar) 2>&1 |
            ForEach-Object { [string]$_ })
}
function Api-Hazir {
    $son = (Get-Date).AddSeconds(120)
    while ("$(docker inspect -f '{{.State.Health.Status}}' iot-query-api 2>$null)" -ne "healthy") {
        if ((Get-Date) -gt $son) { throw "API sağlıklı olmadı" }
        Start-Sleep 3
    }
}
function Gizli-Degerler {
    return @(Get-Content -LiteralPath $envDosyasi -Encoding UTF8 | Where-Object { $_ -cmatch '^[A-Z0-9_]*(PASSWORD|SECRET)=' } |
            ForEach-Object { ($_ -split '=', 2)[1].Trim().Trim('"').Trim("'") } | Where-Object { $_.Length -ge 8 })
}
# Giriş API kapsayıcısının İÇİNDEN yapılır; parola komut satırında görünmesin diye stdin ile verilir
function Belirtec-Al([string]$kullanici, [string]$parolaAnahtari) {
    $govde = '{"username":"' + $kullanici + '","password":"' + (Oku-Ayar $parolaAnahtari $envDosyasi) + '"}'
    $yanit = $govde | docker exec -i iot-query-api curl -s --cacert /app/certs/ca.crt -H "Content-Type: application/json" --data-binary '@-' https://localhost:8443/api/auth/login
    $t = ("$yanit" | ConvertFrom-Json).token
    if (-not $t) { throw "$kullanici için giriş yapılamadı" }
    return $t
}

# API tanımının geçici kopyası: her parametreye ve gövdeye geçerli bir örnek (parola örneği bilerek YANLIŞTIR)
function Ornekli-Tanim([string]$hedef) {
    $metin = (docker exec iot-query-api curl -s --cacert /app/certs/ca.crt https://localhost:8443/v3/api-docs) -join "`n"
    $tanim = $metin | ConvertFrom-Json
    $ornek = @{ deviceId = "sensor-001"; id = "sensor-001"; from = "2020-01-01T00:00:00Z"; to = "2030-01-01T00:00:00Z"
        page = 0; size = 10; limit = 10; cause = "HEPSI"; sensorType = "TEMPERATURE"; status = "AKTIF" }
    foreach ($yol in $tanim.paths.PSObject.Properties) {
        foreach ($islem in $yol.Value.PSObject.Properties) {
            foreach ($prm in @($islem.Value.parameters | Where-Object { $_ })) {
                if ($ornek.ContainsKey($prm.name)) { $prm | Add-Member -NotePropertyName example -NotePropertyValue $ornek[$prm.name] -Force }
            }
            $govde = $islem.Value.requestBody.content."application/json"
            if ($govde) {
                $deger = if ($yol.Name -like "*/auth/login") { @{ username = "viewer"; password = "yanlis-parola-1" } } else { @{ minValue = 10; maxValue = 50 } }
                $govde | Add-Member -NotePropertyName example -NotePropertyValue $deger -Force
            }
        }
    }
    [IO.File]::WriteAllText($hedef, ($tanim | ConvertTo-Json -Depth 40), (New-Object System.Text.UTF8Encoding($false)))
}

function Tara([string]$ad, [string]$belirtec, [bool]$ornekliTanim) {
    New-Item -ItemType Directory -Force -Path $calisma | Out-Null
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = "docker"
    $argumanlar = @("run", "--rm", "--network", "container:iot-query-api", "-v", "${calisma}:/zap/wrk:rw")
    if ($belirtec) { $argumanlar += @("-e", "ZAP_AUTH_HEADER_VALUE") }
    $tanim = @("-t", "https://localhost:8443/v3/api-docs")
    if ($ornekliTanim) {
        Ornekli-Tanim (Join-Path $calisma "tanim-ornekli.json")
        $tanim = @("-t", "tanim-ornekli.json", "-O", "https://localhost:8443")
    }
    $argumanlar += @($IMAJ, "zap-api-scan.py") + $tanim + @("-f", "openapi",
        "-z", "-silent", "-J", "$ad.json", "-r", "$ad.html", "-I")
    $psi.Arguments = ($argumanlar | ForEach-Object { Tirnakli $_ }) -join " "
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8
    if ($belirtec) { $psi.EnvironmentVariables["ZAP_AUTH_HEADER_VALUE"] = "Bearer $belirtec" }
    $saat = [System.Diagnostics.Stopwatch]::StartNew()
    $s = [System.Diagnostics.Process]::Start($psi)
    $o = $s.StandardOutput.ReadToEndAsync(); $h = $s.StandardError.ReadToEndAsync()
    if (-not $s.WaitForExit(5400000)) { $s.Kill(); throw "$ad taraması 90 dakikada bitmedi" }
    $sure = $saat.Elapsed.TotalSeconds
    $cikti = $o.Result + $h.Result
    $ozet = [regex]::Match($cikti, "FAIL-NEW:.*").Value.Trim()
    Yaz ("  {0}: çıkış={1} süre={2:N0} sn | {3}" -f $ad, $s.ExitCode, $sure, $ozet)

    # Erişim logu: ZAP'in istekleri (sağlık denetimi ve giriş curl'dür, sayılmaz)
    $log = @(docker exec iot-query-api sh -c 'cat /tmp/erisim.log 2>/dev/null' | Where-Object { $_ -match "^ZAPLOG " -and $_ -notmatch " curl/" })
    $istekler = @($log | ForEach-Object { $p = $_ -split " "; [pscustomobject]@{ Yontem = $p[1]; Yol = $p[2]; Durum = $p[3] } })
    Yaz ("    erişim logunda {0} istek: {1}" -f $istekler.Count,
        (($istekler | Group-Object Durum | Sort-Object Name | ForEach-Object { "$($_.Name)=$($_.Count)" }) -join ", "))
    foreach ($yol in @("/api/devices", "/api/devices/sensor-001/readings", "/api/devices/sensor-001/latest", "/api/readings",
            "/api/alarms", "/api/alarm-events", "/api/duplicates", "/api/stats", "/api/thresholds", "/api/rejected-messages")) {
        $k = @($istekler | Where-Object { $_.Yontem -eq "GET" -and $_.Yol -eq $yol })
        Yaz ("      GET {0,-34} {1}" -f $yol, (($k | Group-Object Durum | Sort-Object Name | ForEach-Object { "$($_.Name)=$($_.Count)" }) -join " "))
    }
    $bes = @($istekler | Where-Object { $_.Durum -match "^5" } | ForEach-Object { "$($_.Yontem) $($_.Yol) $($_.Durum)" } | Group-Object | ForEach-Object { "$($_.Name) x$($_.Count)" })
    Yaz ("    5xx yanıtlar: " + $(if ($bes.Count) { $bes -join "; " } else { "yok" }))
    Set-Content -LiteralPath (Join-Path $calisma "$ad.erisim.log") -Value $log -Encoding UTF8
    Set-Content -LiteralPath (Join-Path $calisma "$ad.cikti.txt") -Value $cikti -Encoding UTF8

    # Belirteç, parola ya da anahtar içeren dosya depoya kopyalanmaz
    $aranan = @(Gizli-Degerler); if ($belirtec) { $aranan += @($belirtec, ($belirtec -split "\.")[2]) }
    foreach ($dosya in @("$ad.html", "$ad.json", "$ad.erisim.log", "$ad.cikti.txt")) {
        $yol = Join-Path $calisma $dosya
        if (-not (Test-Path -LiteralPath $yol)) { Yaz "    $dosya oluşmadı"; continue }
        $metin = [IO.File]::ReadAllText($yol)
        $isabet = @($aranan | Where-Object { $metin.Contains($_) }).Count + [regex]::Matches($metin, "eyJ[A-Za-z0-9_-]{10,}\.eyJ").Count
        if ($isabet -gt 0) { Yaz "    GİZLİ DEĞER BULUNDU: $dosya kopyalanmadı ($isabet isabet)"; continue }
        if ($dosya -like "*.html" -or $dosya -like "*.json") {
            Copy-Item -LiteralPath $yol -Destination (Join-Path $sonucKlasoru $dosya)
            Yaz "    $dosya -> docs\test-results\$Klasor\ (gizli değer taraması temiz)"
        }
    }
}

New-Item -ItemType Directory -Force -Path $sonucKlasoru | Out-Null
Push-Location $kok
$cikisKodu = 0
try {
    if (-not "$(docker images -q $IMAJ)") { throw "$IMAJ imajı yok" }
    if (Test-Path -LiteralPath (Join-Path $sonucKlasoru $ozetAdi)) { throw "$Klasor klasöründe $ozetAdi var; üzerine yazılmaz" }
    Yaz "demo yığını durduruluyor (docker compose down, -v yok)"
    docker compose down 2>&1 | Out-Null
    Dc @("up", "-d", "query-api", "ingestion", "processing") | Where-Object { $_ -match "rror" } | ForEach-Object { Yaz $_ }
    Api-Hazir
    $ic = "$(docker network inspect -f '{{.Internal}}' ${PROJE}_default)"
    $yonlendirme = @(docker exec iot-query-api cat /proc/net/route | Select-Object -Skip 1 | Where-Object { ($_ -split "\s+")[1] -eq "00000000" }).Count
    $yayim = @(docker ps --filter "label=com.docker.compose.project=$PROJE" --format "{{.Ports}}" | Where-Object { $_ -match "->" }).Count
    Yaz "proje $PROJE | iç ağ: $ic | API kapsayıcısında varsayılan yol sayısı: $yonlendirme | bilgisayara yayımlanan port: $yayim"
    if ($ic -ne "true" -or $yonlendirme -ne 0) { throw "ağ yalıtımı sağlanmadı; tarama yapılmadı" }
    $null = Dc @("run", "--rm", "-T", "simulator", "--count=300", "--rate=50", "--anomaly-rate=0.05", "--duplicate-rate=0.1")
    Start-Sleep 5
    Yaz ("deneme verisi: " + (docker exec iot-postgres psql -U (Oku-Ayar "POSTGRES_USER" $envDosyasi) -d (Oku-Ayar "POSTGRES_DB" $envDosyasi) -tAc "select 'okuma='||(select count(*) from readings)||' alarm='||(select count(*) from alarms)"))
    $null = Belirtec-Al "viewer" "VIEWER_PASSWORD"
    Yaz "giriş denemesi başarılı (belirteç yazılmaz)"

    if (-not $SadeceHazirlik) {
        # 1) anonim: giriş deneme sınırı yalnızca bu koşuda yükseltilir
        if ($Sonra -or -not $Ornekli) {
        $env:ZAP_LOGIN_MAX_FAILURES = "1000000"
        $null = Dc @("up", "-d", "--force-recreate", "--no-deps", "query-api"); Remove-Item Env:ZAP_LOGIN_MAX_FAILURES
        Api-Hazir
        Yaz "anonim koşu: LOGIN_MAX_FAILURES=$(docker exec iot-query-api printenv LOGIN_MAX_FAILURES)"
        Tara $(if ($Sonra) { "anonim-sonra" } else { "anonim" }) "" $false
        }
        # 2-3) belirteçli koşular gerçek sınırla; her koşu temiz bir API kapsayıcısıyla (boş erişim logu)
        foreach ($x in @(@("viewer", "VIEWER_PASSWORD"), @("admin", "ADMIN_PASSWORD"))) {
            $null = Dc @("up", "-d", "--force-recreate", "--no-deps", "query-api")
            Api-Hazir
            Yaz "$($x[0]) koşusu: LOGIN_MAX_FAILURES=$(docker exec iot-query-api printenv LOGIN_MAX_FAILURES)"
            $ad = if ($Sonra) { "$($x[0])-ornekli-sonra" } elseif ($Ornekli) { "$($x[0])-ornekli" } else { $x[0] }
            Tara $ad (Belirtec-Al $x[0] $x[1]) ($Ornekli -or $Sonra)
        }
    }
}
catch { Yaz "DURDU: $($_.Exception.Message)"; $cikisKodu = 2 }
finally {
    Remove-Item Env:ZAP_LOGIN_MAX_FAILURES -ErrorAction SilentlyContinue
    $null = Dc @("down")
    Yaz "iot-zap durduruldu (-v yok). Kalan diskleri: $((docker volume ls -q | Where-Object { $_ -like "${PROJE}_*" }) -join ', ')"
    docker compose up -d 2>&1 | Out-Null
    Api-Hazir
    Yaz "demo yığını geri açıldı"
    if (-not $SadeceHazirlik) { Set-Content -LiteralPath (Join-Path $sonucKlasoru $ozetAdi) -Value $satirlar -Encoding UTF8 }
    Pop-Location
}
exit $cikisKodu
