<#
.SYNOPSIS
  Isleme servisini %JAVA_HOME%\bin\java.exe ile calistirir (-Xmx256m, saat dilimi UTC).

.DESCRIPTION
  Neden var: PATH'teki "C:\Program Files\Common Files\Oracle\Java\javapath\java.exe" gercek JVM degil, bir
  yonlendiricidir; Ctrl+C'de kabuk yonlendiriciyi bekler, servisin kapanis ozeti yazilmadan istem doner
  (docs/karsilasilan-problemler-notlari.md, P3). Bu betik gercek java.exe'yi dogrudan cagirir.

  Veritabani ayarlari: DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD ortam degiskenleridir. Verilmemis olanlari
  betik proje kokundeki .env dosyasindan tamamlar:
      POSTGRES_HOST_PORT -> DB_PORT   (docker-compose'un yayimladigi host portu; baska bir proje 5433'u tutarken
                                       yanlis veritabanina gidilmesin, problem notlari P10)
      POSTGRES_DB        -> DB_NAME
      POSTGRES_USER      -> DB_USER
      POSTGRES_PASSWORD  -> DB_PASSWORD
  Parola YALNIZCA bu betigin calistirdigi java surecine ortam degiskeni olarak verilir: ekrana yazilmaz, komut
  satirina konmaz ve betik bitince terminalinizden silinir. Acikca verdiginiz DB_* degiskeni .env'e gore onceliklidir.

  Kafka ve diger ayarlar da ortam degiskenidir (KAFKA_BOOTSTRAP_SERVERS, KAFKA_TOPIC, PROCESSING_GROUP_ID ...).
  Hepsi istege baglidir; varsayilanlar yerel Docker yigina uyar. Tum liste:  .\scripts\run-processing.ps1 --help

  Durdurmak icin Ctrl+C: servis o an islenen grubu bitirir, ozeti yazar ve cikar (kod 0).
  Betigin kendi hata kodu 4'tur (JAVA_HOME tanimsiz/hatali, jar yok ya da .env'de gereken anahtar yok).

.EXAMPLE
  .\scripts\run-processing.ps1
#>

$ErrorActionPreference = "Stop"

function Stop-WithError([string]$message) {
    [Console]::Error.WriteLine("HATA: $message")
    exit 4
}

if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    Stop-WithError ("JAVA_HOME tanimli degil. Bir kez ayarlayin (JDK 21 klasorunuzu yazin), sonra YENI bir terminal acin:`n" +
        '  setx JAVA_HOME "C:\Program Files\Java\jdk-21.0.10"')
}

$java = Join-Path $env:JAVA_HOME "bin\java.exe"
if (-not (Test-Path -LiteralPath $java -PathType Leaf)) {
    Stop-WithError "JAVA_HOME altinda bin\java.exe bulunamadi: $java"
}

$target = Join-Path $PSScriptRoot "..\processing-service\target"
$jar = Get-ChildItem -LiteralPath $target -Filter "processing-service-*.jar" -ErrorAction SilentlyContinue |
    Select-Object -First 1
if (-not $jar) {
    Stop-WithError "Isleme servisi jar'i bulunamadi ($target). Once proje kokunde: .\mvnw.cmd -B verify"
}

# Kafka istemcisi Java NIO Selector kullanir; Windows'ta JDK 21 bunun icin TEMP klasorunde bir Unix domain socket
# acar. Bu makinede TEMP (AppData\Local\Temp) altinda bu baglanti "Invalid argument: connect" hatasiyla basarisiz
# oldu; proje icindeki .tmp klasoruyle calisiyor (problem notlari P8; tuketicide de ayni sorun olustugu olculdu).
$socketDir = Join-Path $PSScriptRoot "..\.tmp"
New-Item -ItemType Directory -Force -Path $socketDir | Out-Null
$socketDir = (Resolve-Path -LiteralPath $socketDir).Path

# .env'den yalnizca asagidaki dort anahtar okunur; degerler ekrana yazilmaz. Betik bitince eklenenler silinir.
$eklenenler = @()
$esleme = [ordered]@{
    "DB_PORT"     = "POSTGRES_HOST_PORT"
    "DB_NAME"     = "POSTGRES_DB"
    "DB_USER"     = "POSTGRES_USER"
    "DB_PASSWORD" = "POSTGRES_PASSWORD"
}
$eksikler = @($esleme.Keys | Where-Object { [string]::IsNullOrWhiteSpace((Get-Item -LiteralPath "Env:$_" -ErrorAction SilentlyContinue).Value) })

if ($eksikler.Count -gt 0) {
    $envDosyasi = Join-Path $PSScriptRoot "..\.env"
    if (-not (Test-Path -LiteralPath $envDosyasi)) {
        Stop-WithError ("Su ortam degiskenleri verilmemis ve .env dosyasi yok: " + ($eksikler -join ", ") +
            "`n  .env.example dosyasini .env olarak kopyalayip doldurun.")
    }
    $satirlar = Get-Content -LiteralPath $envDosyasi
    foreach ($dbAnahtari in $eksikler) {
        $envAnahtari = $esleme[$dbAnahtari]
        # -cmatch: Turkce yerel ayarda -match, [A-Z] icinde 'I' harfini kacirir (problem notlari P5)
        $satir = $satirlar | Where-Object { $_ -cmatch ("^" + $envAnahtari + "=") } | Select-Object -First 1
        if ($satir) {
            $deger = ($satir -split '=', 2)[1].Trim().Trim('"').Trim("'")
            if (-not [string]::IsNullOrEmpty($deger)) {
                Set-Item -LiteralPath "Env:$dbAnahtari" -Value $deger
                $eklenenler += $dbAnahtari
            }
        }
    }
    $hala = @($esleme.Keys | Where-Object { [string]::IsNullOrWhiteSpace((Get-Item -LiteralPath "Env:$_" -ErrorAction SilentlyContinue).Value) })
    if ($hala.Count -gt 0) {
        foreach ($k in $eklenenler) { Remove-Item -LiteralPath "Env:$k" -ErrorAction SilentlyContinue }
        Stop-WithError (".env dosyasinda gereken anahtar(lar) yok ya da bos: " + (($hala | ForEach-Object { $esleme[$_] }) -join ", "))
    }
    Write-Host ("Veritabani ayarlari .env'den okundu (degerler gosterilmez): " + ($eklenenler -join ", "))
}
Write-Host ("Veritabani hedefi: " + $(if ($env:DB_HOST) { $env:DB_HOST } else { "localhost" }) + ":" + $env:DB_PORT + "/" + $env:DB_NAME)

# Ctrl+C servisi durdurur ama ozet yazilip java bitene kadar beklenir; cikis kodu finally icinde iletilir
try {
    # "-Duser.timezone=UTC" TIRNAK ICINDE olmali: Windows PowerShell 5.1 tirnaksiz -Dx.y=z argumanini noktadan bolup
    # Java'ya iki parca verir ("main class .timezone=UTC bulunamadi" hatasi, problem notlari P7)
    & $java -Xmx256m "-Duser.timezone=UTC" "-Djdk.net.unixdomain.tmpdir=$socketDir" -jar $jar.FullName @args
}
finally {
    $kod = $LASTEXITCODE
    foreach ($k in $eklenenler) { Remove-Item -LiteralPath "Env:$k" -ErrorAction SilentlyContinue }
    exit $kod
}
