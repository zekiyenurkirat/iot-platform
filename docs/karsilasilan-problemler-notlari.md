# Karşılaşılan Problemler (3. ara rapor için notlar)

Bu dosya raporun "Karşılaşılan Sorunlar ve Çözümleri" bölümünün ham maddesidir. Yalnızca gerçekten yaşananlar yazılır.

## P1. Windows PowerShell 5.1'de Türkçe harflerin bozuk görünmesi (U3)

- **Belirti:** Simülatör özeti varsayılan Windows PowerShell 5.1'de `Simülatör` yerine `Sim╝lat├Âr` gibi görünüyordu.
- **Neden:** Konsol çıktısı kodda zorla UTF-8 yapılmıştı; PowerShell 5.1 konsolu ise başka bir kod sayfasıyla
  çalışıyor. Baytlar UTF-8 yazılıyor, konsol başka biçimde okuyor.
- **Geçici çözüm (kullanıcı tarafında):** `[Console]::OutputEncoding` UTF-8 yapılınca düzeliyordu; ama bu her
  kullanıcıdan ek ayar istemek demekti.
- **Kalıcı çözüm:** Kodda UTF-8 zorlaması kaldırıldı; Java 21'in `stdout.encoding` varsayılanı (konsolun kod sayfası)
  kullanılıyor. JSON özet dosyası konsoldan bağımsız olarak UTF-8 kaldı. UTF-8 konsolu olanlar için isteğe bağlı
  `-Dstdout.encoding=UTF-8` seçeneği `--help` çıktısında belirtildi.
- **Ders:** Çıktı kodlaması, çıktının gösterileceği ortama bırakılmalı; dosya biçimleri ise sabit (UTF-8) olmalı.
  Bu problemin "önce" ekran görüntüsü alınmadı; raporda metinle anlatılır. "Sonra" durumunda Türkçe harflerin düzgün
  göründüğü ekran görüntüleri: `docs/screenshots/07-simulator-ozet-tamam.png`, `09-simulator-ctrl-c-gercek-java.png`.

## P2. Ctrl+C ile temiz durdurmanın "SORUN VAR" sayılması (U3)

- **Belirti:** Kullanıcı Ctrl+C ile durdurunca hata ve onaysız mesaj 0 olduğu halde "SONUÇ: SORUN VAR (çıkış kodu 1)"
  yazılıyordu.
- **Neden:** Sonuç yalnızca "temiz mi, değil mi" ikilisiyle değerlendiriliyordu; bilerek durdurma "değil" tarafına düşüyordu.
- **Çözüm:** Üç durumlu değerlendirme: TAMAM (0), YARIDA KESİLDİ (130), SORUN VAR (1). Hata veya onaysız mesaj
  varsa kesilme olsa bile SORUN VAR kalır. Üç kombinasyon birim testle kilitlendi; çıkış kodunu 130'dan 1'e bozan
  mutasyon iki testi, "kesilme sorun sayılır" mutasyonu üç testi kırdı (`docs/test-results/04-mutasyon-denemeleri.md`,
  M7 ve M8).
- **Kanıt:** "önce": `docs/screenshots/10-simulator-ctrl-c-sorun-var-eski.png` (hatasız kesilmeye `SORUN VAR`
  yazıyor). "Sonra": `09-simulator-ctrl-c-gercek-java.png` ve `11-simulator-ctrl-c-betik.png` (`YARIDA KESİLDİ`, kod 130).

## P3. Windows'ta Ctrl+C: kabuk çıkış kodunu ve özeti yanlış gördü (U3)

- **Belirti:** Ctrl+C sonrası PowerShell istemi, simülatör özeti yazılmadan geri geldi; `$LASTEXITCODE` 130 yerine
  `-1073741510` (0xC000013A, STATUS_CONTROL_C_EXIT) çıktı; özet istemin altına karışarak yazıldı.
  Programın kendi çıktısındaki sayılar doğruydu (80 benzersiz, 80 PUBACK, 0 onaysız).
- **Neden (ölçülerek doğrulandı):** `PATH`'teki `C:\Program Files\Common Files\Oracle\Java\javapath\java.exe` gerçek JVM
  değil, bir yönlendiricidir; gerçek `C:\Program Files\Java\jdk-21.0.10\bin\java.exe`'yi alt süreç olarak başlatır
  (süreç listesinde ana-çocuk ilişkisi görüldü). Ctrl+C aynı konsoldaki tüm süreçlere gider. Yönlendirici sinyali
  karşılamadığı için hemen 0xC000013A koduyla ölür; kabuk onu beklediğinden istemi geri verir. Gerçek JVM ise
  bağımsız olarak kancasını çalıştırıp özeti yazar ve 130 ile çıkar.
- **Deney (otomatik Ctrl+C, cmd.exe ile, aynı jar, aynı koşul):**

  | java.exe | cmd'nin gördüğü çıkış kodu | Özet dosyasından önce mi sonra mı |
  | --- | --- | --- |
  | yönlendirici (`javapath`) | -1073741510 | kod, özet dosyasından ÖNCE görüldü (Ctrl+C'den +20 ms; özet dosyası +90 ms) |
  | gerçek (`jdk-21.0.10\bin`) | 130 | kod, özet dosyasından SONRA görüldü (özet +160 ms; kod +210 ms) |

  Her durum için tek denemedir; milisaniyeler yalnızca sıralamayı gösterir. İki durumda da JSON özet eksiksizdi: `outcome=INTERRUPTED`, gönderilen = onaylanan, hata 0, onaysız 0.
- **Sonuç:** Programın davranışı doğru; sorun Windows'taki java yönlendiricisinde. Düzeltilemeyen değil, belgelenen bir
  ortam sınırlamasıdır. Yardım metnine not eklendi. Docker'da (U11) bu yönlendirici olmadığından etkilenmez.
- **Türkçe harf bozulması (varsayım, desteklendi):** Yönlendiriciyle özetin harfleri bozuk çıkmıştı
  (`docs/screenshots/08-simulator-ctrl-c-javapath-sorunu.png`). Varsayım: istem özetten önce dönünce konsol kod
  sayfası değişiyor ve geç yazılan özet yanlış çözülüyor. Aynı Windows PowerShell 5.1'de gerçek `java.exe` ile özet
  istemden önce eksiksiz yazıldı, harfler düzgün çıktı, `$LASTEXITCODE` 130 oldu
  (`09-simulator-ctrl-c-gercek-java.png`). Bu varsayımla tutarlıdır; ama tek bir gözlemdir ve kod sayfasının gerçekten
  değiştiği ayrıca ölçülmedi.
- **Çözüm:** `scripts/run-simulator.ps1` simülatörü `%JAVA_HOME%\bin\java.exe` ile çalıştırır ve parametreleri
  aynen geçirir; yönlendirici sorunu yüzünden vardır, JAVA_HOME tanımsızsa açık hata verir (bu makinede JAVA_HOME
  tanımlı değildi; betik bunu bildirir ve `setx` komutunu gösterir). Betik de PowerShell olduğundan Ctrl+C onu durdurur; çıkış kodu
  `try/finally` içinde iletilir (otomatik Ctrl+C deneyinde betik özetten sonra bitti ve 130 verdi). 3. rapordaki
  simülatör komutları bu betikle verilir. Kanıt: `11-simulator-ctrl-c-betik.png` (betikle Ctrl+C: özet istemden önce,
  `SONUÇ: YARIDA KESİLDİ (çıkış kodu 130)`, `$LASTEXITCODE` 130).

## P4. Ortam ve araç sorunları (U2, kısa)

- Makinede Maven kurulu değildi: Maven Wrapper (`mvnw`) kullanıldı; böylece kurulum gerektirmeden aynı sürüm çalışır.
- Spring Boot 3.5 hattının desteği sona erdiği için Spring Boot 4.1.x seçildi; bu hatta Jackson 3'ün varsayılanı bilinmeyen
  alanları reddetmediğinden bu denetim `ReadingValidator` içinde elle yapıldı (ADR-0002).
- Windows'ta `/tmp` yolu `C:\tmp` olarak çözüldüğünden, deneme sırasında depo dışında bir dosya oluştu; elle temizlendi.

## P5. Türkçe yerel ayarda PowerShell `-match` büyük `I` harfini kaçırıyor (U4)

- **Belirti:** `.env` okuyan betik `POSTGRES_PASSWORD` satırını okuyor, ama `ADMIN_PASSWORD` ve `VIEWER_PASSWORD` satırlarını
  okumuyordu ("üç parola da tanımlı olmalı" hatası). Üç anahtarın ortak noktası: adlarında `I` harfi var.
- **Neden (ölçülerek doğrulandı):** Yerel ayar `tr-TR`. PowerShell'in `-match` operatörü varsayılan olarak büyük/küçük
  harfe duyarsızdır ve bu modda Türkçe kültürde `[A-Z]` aralığı `I` harfiyle eşleşmedi: `'ADMIN_PASSWORD=x' -match '^[A-Z_]+='`
  `False`, aynı ifade `-cmatch` (duyarlı eşleşme) ile `True` verdi. Sebebi Türkçedeki noktalı/noktasız `i` ile `I` ilişkisidir.
- **Çözüm:** Büyük harfli anahtar adları okunurken `-cmatch` kullanıldı (`scripts/parola-sizinti-kontrolu.ps1`).
- **Ders:** Bu hata sessizdir; eksik anahtar "yok" olarak görünür. Bir tarayıcı betiğinin "0 bulundu" demesi tek başına
  kanıt değildir: betiğe taranan satır sayısı da yazdırıldı ve geçici bir dosyaya parola konarak tarayıcının sızıntıyı
  gerçekten yakaladığı gösterildi (pozitif kontrol: 1 eşleşme, sonra dosya silindi).

## P6. `git ls-files` Türkçe karakterli dosya adlarını tırnaklı verir (U4)

- **Belirti:** Betik, `git ls-files` çıktısındaki yolları `Test-Path` ile denerken "Yolda geçersiz karakterler var" hatası
  verdi (dosya: `Bilgisayar_Tasarımı_Formu.docx`).
- **Neden:** Git, ASCII dışı karakter içeren yolları tırnak içinde ve sekizlik (octal) kaçışla yazar; PowerShell bunu gerçek yola çeviremez.
- **Çözüm:** Dosya listesi `Get-ChildItem -Recurse` ile doğrudan alındı (`.git`, `target` vb. hariç, yalnızca metin uzantıları).

## P7. Windows PowerShell 5.1 `-Dx.y=z` argümanını noktadan bölüyor (U5)

- **Belirti:** `java -Xmx256m -Duser.timezone=UTC -jar ...` betikten çalışınca `Error: Could not find or load main class
  .timezone=UTC` hatası.
- **Neden:** Windows PowerShell 5.1, tırnaksız `-Duser.timezone=UTC` argümanını `-Duser` ve `.timezone=UTC` olarak iki parçaya
  bölüp Java'ya öyle verdi.
- **Çözüm:** Argümanı tırnak içine almak: `"-Duser.timezone=UTC"` (`scripts/run-ingestion.ps1`).

## P8. Windows'ta Java NIO `Selector.open()` başarısız: Kafka istemcisi başlamıyor (U5)

- **Belirti:** Veri alım servisi `Kafka üreticisi oluşturulamadı` ile kapanıyordu; iç neden zinciri:
  `Failed to create new NetworkClient` → `Unable to establish loopback connection` → `SocketException: Invalid argument: connect`.
  Simülatör (Paho, `Selector` kullanmaz) etkilenmedi.
- **En küçük örnek:** Tek satırlık bir Java programı, `java.nio.channels.Selector.open()`, aynı hatayı verdi; düz loopback TCP
  bağlantısı ise çalıştı. Yığın: `WEPollSelectorImpl` → `PipeImpl` → `UnixDomainSockets.connect0`. Yani JDK 21, Windows'ta `Selector`
  uyandırma kanalı için bir **Unix domain socket** (AF_UNIX) bağlantısı kuruyor ve bu başarısız oluyor.
- **Ölçümler (ayrı küçük programla; sonuç: BAŞARILI / HATA):**

  | Koşul | Sonuç |
  | --- | --- |
  | Varsayılan (`TEMP` = `C:\Users\Zekiye Nur Kırat\AppData\Local\Temp`) | HATA |
  | `-Djava.io.tmpdir=C:\Windows\Temp` (yalnızca `java.io.tmpdir`) | HATA (etkisiz) |
  | `-Djava.net.preferIPv4Stack=true` | HATA (etkisiz) |
  | `TEMP`/`TMP` ortam değişkeni `C:\Windows\Temp` ya da `C:\tmp` | BAŞARILI |
  | `-Djdk.net.unixdomain.tmpdir=` `C:\Windows\Temp`, `C:\tmp`, `C:\Users\Public` | BAŞARILI |
  | `-Djdk.net.unixdomain.tmpdir=` Masaüstü klasörü (Türkçe `ı` ve boşluk içeren yol) | BAŞARILI |
  | `-Djdk.net.unixdomain.tmpdir=` `AppData\Local\Temp` (8.3 kısa adıyla) | HATA |

- **Çıkarım ve bilinmeyen:** Hata Türkçe karakterden kaynaklanmıyor (aynı karakterli Masaüstü yolu çalışıyor); `AppData\Local\Temp`
  klasöründe AF_UNIX bağlantısı kurulamıyor. **Bu klasörün neden uygun olmadığı bilinmiyor** (güvenlik yazılımı, klasör özelliği
  ya da başka bir neden olabilir; araştırılmadı). Ölçümler Claude'un komut ortamında yapıldı; öğrencinin kendi terminalinde ayrıca
  doğrulanmadı (aynı kullanıcı klasörü olduğundan aynı sonucun beklenmesi bir tahmindir).
- **Çözüm:** `scripts/run-ingestion.ps1` Java'ya `-Djdk.net.unixdomain.tmpdir=<proje>\.tmp` verir (`.tmp/` `.gitignore`'da).
  Servis bu ayarla çalıştı (ADR-0006). **Sonraki adımlar için risk:** Kafka tüketicisi (U6), Spring Boot ve Testcontainers (U10)
  Windows'ta aynı `Selector`'ı kullanır; IDE ve Maven çalıştırmalarına aynı özellik verilmelidir.

## P9. Windows PowerShell 5.1 borulanan metnin başına UTF-8 BOM ekledi (U5)

- **Belirti:** `gecersiz-mesaj-gonder.ps1` ilk sürümünde mesajı `... | docker exec -i ... mosquitto_pub -s` ile gönderiyordu.
  Servisin logunda dört mesaj da `Geçersiz JSON ... (code 65279 / 0xfeff)` ile reddedildi; "bilinmeyen alan" ve "konu–gövde
  uyuşmazlığı" denemeleri gerçekte hiç denenmemiş oluyordu. Boyut denemesi 5000 yerine 5005 bayt göründü (3 bayt BOM + 2 bayt satır sonu).
- **Neden:** Boru ile native komuta giden metnin başına BOM (`U+FEFF`) eklendi. `$OutputEncoding`'i BOM'suz UTF-8 yapmak bunu
  **engellemedi** (denendi).
- **Çözüm:** Mesaj boru yerine `-m` argümanıyla verildi, JSON tırnakları `\"` ile kaçırıldı. Sonuç: dört mesaj beklenen dört nedenle
  reddedildi, boyut tam 5000 bayt göründü.
- **Ders:** Kanıt betiği ilk çalıştırmada "çalıştı" görünse bile her denemenin gerçekten beklenen nedenle reddedildiği logdan
  doğrulanmalı.
