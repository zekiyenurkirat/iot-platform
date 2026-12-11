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
  ya da başka bir neden olabilir; araştırılmadı). Ölçümler geliştirme sırasındaki komut ortamında yapıldı; öğrencinin kendi terminalinde ayrıca
  doğrulanmadı (aynı kullanıcı klasörü olduğundan aynı sonucun beklenmesi bir tahmindir).
- **Çözüm:** `scripts/run-ingestion.ps1` Java'ya `-Djdk.net.unixdomain.tmpdir=<proje>\.tmp` verir (`.tmp/` `.gitignore`'da).
  Servis bu ayarla çalıştı (ADR-0006). **Sonraki adımlar için risk:** Kafka tüketicisi (U6), Spring Boot ve Testcontainers (U10)
  Windows'ta aynı `Selector`'ı kullanır; IDE ve Maven çalıştırmalarına aynı özellik verilmelidir.
- **U8 eki (web sunucusunda ölçüldü):** Gerçek sunucu açan `ListenAddressTest`, bayraksız `mvn test` çalıştırmasında aynı
  `SocketException: Invalid argument: connect` ile kaldı; `query-api/pom.xml`'de surefire'a bayrak verilince geçti.
- **U6 eki (tüketicide ölçüldü):** Gerçek bir `KafkaConsumer` (kafka-clients 4.2.2) bayraksız oluşturulunca aynı hata çıktı
  (`KafkaException`, kök neden `SocketException: Invalid argument: connect`); `-Djdk.net.unixdomain.tmpdir=C:	mp` ile başarılı oldu.
  `scripts/run-processing.ps1` aynı bayrağı verir. Birim testler sahte nesnelerle çalıştığı için `Selector` açmaz, `mvn test`
  bundan etkilenmedi. Gerçek Kafka ya da Testcontainers kullanacak testler (U10) ve Spring Boot uygulaması (U8) için Maven'in test
  JVM'ine aynı özellik verilmeli; proje yolu boşluk içerdiği için tırnaklama U10'da çözülecek.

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

## P10. Başka bir projenin brokeri 1883 ve 5433 portlarını tuttu: istemciler "Not authorized" aldı (U5)

- **Belirti:** Bilgisayar yeniden açıldıktan sonra `run-ingestion.ps1` sürekli `MQTT bağlantısı kurulamadı ya da koptu: Not
  authorized to connect (5)` yazdı, `run-simulator.ps1` `MQTT bağlantısı kurulamadı (tcp://localhost:1883): Not authorized to
  connect` ile durdu. Daha önceki çalıştırmada aynı komutlar anonim bağlantıyla çalışmıştı. `mosquitto.conf` ve kod değişmemişti.
- **Neden (günlük ve Docker kayıtlarıyla doğrulandı):** `localhost:1883` bizim Mosquitto'ya gitmiyordu. Aynı makinedeki başka bir
  Docker Compose projesi (`akilli-ev`, klasör `Desktop\akilli_ev_aglari`) kendi Mosquitto'sunu (`akilli-ev-mosquitto`) 1883'te
  yayımlıyordu; bu broker `allow_anonymous false`, `password_file` ve `acl_file` kullanıyor. "Not authorized (5)", MQTT
  CONNACK dönüş kodu 5'tir ("Connection Refused, not authorized", MQTT 3.1.1 Tablo 3.1).

  | Kanıt | Sonuç |
  | --- | --- |
  | `akilli-ev-mosquitto` günlüğü | `Client iot-ingestion-1 [...] disconnected: not authorised.` kaydının zamanı, ekran görüntüsündeki ilk hatanın saniyesiyle aynı (`17:28:40Z`); bizim simülatörün istemcisi (`simulator-...`) de aynı brokerda reddedilmiş. Toplam 9 kayıt |
  | Bizim `iot-mosquitto` günlüğü | `not authorised` satırı yok; `iot-ingestion-1` bağlantısı yok; yalnızca anonim sağlık kontrolü bağlantıları var |
  | `docker ps` | `akilli-ev-mosquitto` `0.0.0.0:1883->1883`; bizim `iot-mosquitto` yalnızca `1883/tcp` (yayımlanmamış) |
  | `docker inspect iot-mosquitto` | İstenen: `PortBindings 1883->1883`. Gerçekleşen: `NetworkSettings.Ports = {"1883/tcp":[]}` (boş) |
  | `mosquitto.conf` | Konteynerin içindeki dosya çalışma kopyasıyla aynı (`allow_anonymous true`); `git diff HEAD -- mosquitto docker-compose.yml` boş |
  | `akilli-ev` konteynerleri | Bizim U5 duman testlerimizden sonra oluşturulmuş; `restart: unless-stopped` olduğu için bilgisayar açılınca kendiliğinden başlıyor |

- **Aynı çakışma PostgreSQL'de de vardı:** `akilli-ev-postgres-gateway` host'ta `5433`'ü tutuyor, bizim `iot-postgres` `5432/tcp`
  gösteriyordu. Fark edilmeseydi U6'da bilgisayardan çalışan işleme servisi `localhost:5433`'e bağlanınca **başka projenin
  veritabanına** gidecekti. Bizim Kafka (`9092`) etkilenmedi.
- **Önceki çalıştırma ile bu çalıştırma arasındaki fark:** kodumuz ve ayarlarımız aynı; tek fark `akilli-ev` konteynerlerinin 1883 ve 5433'ü
  bizden önce tutması. Docker, çakışan iki port bağlamasını gerçekleştirmedi ve bizim iki konteyner yine de "çalışıyor" görünüyordu.
- **Çözüm:** (1) `docker-compose.yml`'de host portları `.env`'den okunur: `${MQTT_HOST_PORT:-1883}` ve
  `${POSTGRES_HOST_PORT:-5433}`; bu makinede `.env`'de `1884` ve `5435` kullanılıyor. Konteynerler birbirine iç portlarla
  bağlandığı için yalnızca bilgisayardan erişim etkilenir. (2) `scripts\run-ingestion.ps1` ve `scripts\run-simulator.ps1` MQTT
  portunu `.env`'deki `MQTT_HOST_PORT`'tan kendileri okur; port açıkça verilirse (`MQTT_PORT` ortam değişkeni ya da `--port=`) o
  kullanılır. Böylece komutlar değişmeden kalır ve yanlışlıkla başka brokera gidilmez. (3) Anonim bağlantı "kolay yol" diye
  başka projenin brokerında açılmadı; o projeye (konteynerleri, diskleri, klasörü) dokunulmadı.
- **Doğrulama:** Düzeltme öncesi ve sonrası `docker ps` karşılaştırıldı: `akilli-ev` konteynerlerinin kimliği, başlama zamanı ve
  `RestartCount` değeri aynı kaldı. Bizim konteynerler `1884` ve `5435`'te yayımlıyor. Servis ve simülatör port verilmeden
  `tcp://localhost:1884`'e bağlandı, 6 mesaj Kafka'ya geçti; `akilli-ev-mosquitto` günlüğüne yeni kayıt düşmedi.
- **İkincil gözlem (Flyway):** `iot-flyway` bu sırada `Exited (1)` görünüyordu: `UnknownHostException: postgres`. Zaman damgalı
  günlükte iki başarısız başlatma var (`17:17Z` ve `17:26Z`, bilgisayar yeniden açıldıktan hemen sonra); konteynerler yeniden
  oluşturulduktan sonraki çalıştırmada (`17:40Z`) `Schema "public" is up to date` ile `Exited (0)`. Veritabanı sağlam kaldı (3 göç,
  2 kullanıcı, 3 eşik). **Kesin nedeni kanıtlamadım.** Varsayım: iki başarısızlık, `iot-postgres`'in port bağlaması gerçekleşmemiş
  durumda çalıştığı döneme denk geliyor ve ad çözümlemesi o durumda başarısız oldu; yeniden oluşturma düzeltti.
- **Ders:** `docker compose ps -a` çıktısında `1883/tcp` gibi `->` içermeyen bir port, yayımlanamamış bir port demektir ve istemciler
  sessizce başka bir servise gidebilir. Kanıt ekran görüntüsü almadan önce portların `0.0.0.0:...->...` biçiminde göründüğüne bakılmalı.

## P11. Doğrulayıcıdan geçen NUL karakteri PostgreSQL'e yazılamıyor (U6)

- **Belirti:** Birimi (`unit`) NUL (`\u0000`) karakteri içeren geçerli bir JSON mesajı veri alım servisinin doğrulamasından geçip Kafka'ya
  yazılabiliyor; işleme servisi bunu veritabanına yazmaya çalışınca PostgreSQL `SQLState=22021` (`invalid byte sequence for encoding
  "UTF8": 0x00`) verdi. Tüm toplu işlem geri alındı.
- **Neden:** `common` modülündeki `ReadingValidator`, `unit` alanı için yalnızca boş olmama ve en çok 16 karakter kuralını denetliyor;
  kontrol karakterlerine bakmıyor. PostgreSQL metin sütunlarında NUL karakteri tutulamaz.
- **Bu adımdaki çözüm (savunma):** `22` sınıfı hatalar "kayda özgü" (DATA) sayılır; toplu işlem geri alınıp kayıtlar tek tek işlenir,
  sorunlu mesaj `rejected_messages`'a yazılır (gövdedeki kontrol karakterleri temizlenerek), diğer 150 mesaj kaydedilir
  (`docs/test-results/08-isleme-duman-denemeleri.md`, D3). Yani sistem düşmedi ve veri kaybolmadı.
- **Kalıcı çözüm (öğrencinin kararıyla yapıldı):** `ReadingValidator`'a metin alanlarında kontrol karakteri reddi eklendi: `unit` için
  ISO kontrol karakterleri (NUL, satır sonu, ESC, U+0085), U+2028/U+2029 ve eşlenmemiş UTF-16 vekil karakterleri reddedilir; hata mesajı
  değeri yansıtmaz. `deviceId` zaten `[A-Za-z0-9_-]{1,64}` desenine (tam eşleşme) bağlıydı; kontrol karakteri alamaz, bu **testle kilitlendi**
  (daha önce kilitleyen test yoktu). `common` testleri 78 → 99. Aşırı kısıtlama olmaması için `°C`, `%`, `mm/s` ve emoji gibi normal birimlerin
  kabul edildiği de testle sabitlendi.
- **Mutasyonla denendi:** yedi bozma, hepsi testi kırdı (`docs/test-results/09-dogrulayici-mutasyon-denemeleri.md`). Bunlardan biri (V2, U+2028/2029)
  ilk turda **kırılmadı**: test değerleri tek başına satır ayırıcıydı ve `isBlank()` kuralına da takılıyordu; test değerleri düzeltilince kırıldı.
  Yani mutasyon denemesi, yazdığımız testin zayıf olduğunu ortaya çıkardı.
- **Ders:** Doğrulama ve veritabanı kısıtları farklı şeyleri yakalar; iki katmanı da bilerek tutmak (derinlemesine savunma) böyle bir
  boşlukta veri kaybını önledi.

## P12. Kanıt betiğinde compose komutları hiç çalışmadı; testler "KALDI" verdi (U6)

- **Belirti:** `u6-kanit-testleri.ps1` ile E5 ve E7'de postgres durmadı, `docker compose down` kapsayıcıları kaldırmadı; testler KALDI yazdı. E7'de ayrıca
  "alım servisi yeniden bağlanmadı" çıktı.
- **Neden (iki betik hatası):** (1) Toplu bir metin değişikliğinde `compose` sözcüğünden sonraki boşluk silinmiş, komutlar `docker composestop`,
  `docker composedown` biçimine dönmüştü (`docker: unknown command`, çıkış kodu 1). Hata çıktısı `2>$null | Out-Null` ile yutulduğu ve çıkış kodu
  denetlenmediği için ekranda görünmedi. (2) Windows PowerShell 5.1'de tek süreçlik `Get-CimInstance` sonucunda `.Count` boş döner; bu yüzden yeniden bağlanma
  denetimi yanlış "hayır" dedi ve ön kontrolün "başka işleme servisi çalışıyor mu" denetimi de sessizce geçiyordu.
- **Neden fark edilmemişti:** Betik tam çalıştırılmadan yalnızca ön kontrolü ve E0'ı denenmişti; bu satırlar hiç çalışmamıştı.
- **Çözüm:** Tüm compose çağrıları tek bir yardımcıdan geçer: komutu, çıktısını ve **çıkış kodunu** yazar, `-v` seçeneğini reddeder; çıkış kodu ayrı bir
  kontroldür; komut etkisiz kalırsa test o noktada kesilir. E5/E7 seçiliyse ön kontrol `docker compose --dry-run` ile komut yolunu dener. `.Count` kullanılan
  yerler `@(...)` ile sarıldı.
- **Etki doğrulaması:** İlk çalıştırmadaki sürümde `.Count` hatası yalnızca dört yerdeydi (ön kontrolün üç denetimi ve E7'nin yeniden bağlanma kontrolü);
  E0-E4 ve E6 kontrollerinin hiçbiri bu kalıbı kullanmıyordu. Sessiz kalan ön kontrol denetimi de sonucu etkilemedi: loglarda her işleme servisi üç
  bölümün tamamını aldı (başka tüketici yoktu) ve Kafka mesaj artışları simülatör özetleriyle birebir aynıydı (başka simülatör yoktu).
- **Ders:** Kontroller sonucu komutun kendisinden değil **sistemin durumundan** (kapsayıcı çalışıyor mu, LAG) okuduğu için hata sessizce "geçti" sayılmadı.

### P12 devamı: düzeltilen betikle E7'de simülatör broker'a bağlanamadı (kök neden BELİRLENEMEDİ)

- **Belirti:** E5 GEÇTİ (11/11). E7'de `down` / `up -d`, offset, volume ve yeniden bağlanma kontrolleri GEÇTİ; son adımdaki simülatör
  `MQTT bağlantısı kurulamadı (tcp://localhost:1884): Unable to connect to server` ile çıktı (E7: 10/11, KALDI).
- **Salt okunur bulgular** (süreler `up -d` sonrası kapsayıcının başlamasına göredir):
  - Docker Desktop 1884 yönlendirmesini +0,6 sn'de kurdu; sonrasında o yönlendirmede değişiklik ya da hata kaydı yok.
  - Alım servisi +4 sn'de broker'a bağlandı; broker kapsayıcısı sağlıklıydı.
  - Simülatör yaklaşık +80 sn'de denedi; broker logunda ondan **hiçbir bağlantı yok**: deneme kapsayıcıya ulaşmadan host tarafında başarısız olmuş.
  - Sonradan ölçüm: `127.0.0.1:1884` ve `[::1]:1884` 30 denemenin 30'unda bağlantı kabul etti; Java `localhost` için `127.0.0.1` seçiyor.
- **Neden bilinmiyor:** simülatör yalnızca Paho'nun genel mesajını yazdığı için altındaki Java istisnası (bağlantı reddi mi, zaman aşımı mı) kayboldu.
  "Broker henüz hazır değildi" açıklaması kanıtlarla **uyuşmuyor** (80 sn sonra, alım servisi bağlıyken). Hata yeniden üretilmedi.
- **Betikte yapılan (testi kurtarmaz, görünür kılar):** E7'de simülatörden önce `127.0.0.1:<port>` için süre sınırlı, her denemesi yazılan açık bekleme
  (ayrı bir kontrol); E7 simülatöründe Paho'nun günlüğü açılır (kod değişmeden kök istisna görünür, ör. `java.net.ConnectException: Connection refused`);
  simülatör başarısız olursa kök istisna, portun o anki durumu ve broker logu yazılır, tam hata dosyaya kaydedilir. Simülatör yeniden denenmez.
- **Sonradan gelen kanıt (alım servisi logu, öğrencinin terminali):** up sonrasında bir kez yeniden bağlanmış (`yeniden_bağlanma=1`), simülatör denemesinden
  saniyeler öncesine kadar (son görünen satır) hata, reddedilen ya da bekleyen mesaj yok. Deneme anının satırları terminalde kalmamış.
- **Tekrar:** E7 yeniden çalıştırıldı, **16/16 GEÇTİ**; port beklemesi ilk denemede kabul edildi. Hata yeniden görülmedi.
- **Sonuç:** **kök neden bilinmiyor, tekrarında geçti.** Eklenen bekleme ve tanı bir düzeltme değil, aynı hata yinelenirse nedeni yakalamak içindir.

## P13. Kafka konusu silinip yeniden yaratılırsa yeni bozuk mesaj `rejected_messages`'a girmez (U6)

- **Nasıl bulundu:** deneme konusu `test.bozuk` silinmeden önce E6'nın yeniden çalışıp çalışmayacağı denetlendi. Tabloda `(test.bozuk, 0, 0)` satırı kalıyordu.
- **Neden:** `rejected_messages` tekliği `(konu, bölüm, offset)` üzerindedir. Aynı adlı konu yeniden yaratılınca offset 0'dan başlar; yeni mesaj eski satırla
  çakışır ve `ON CONFLICT DO NOTHING` onu eklemez. Mesaj yine ERROR olarak loglanır ve `reddedilen` sayılır, ama tabloya girmez; ayrıca log satırı bu durumda da
  "rejected_messages'a yazıldı" der (yanlış). Aynı şey `sensor.readings` yeniden yaratılırsa ya da Kafka diski kaybolup veritabanı kalırsa da olur.
- **Etkisi:** `readings` etkilenmez (tekillik `eventId` üzerindedir). Yalnızca reddedilen mesajların kalıcı kaydı eksik kalabilir.
- **Bu adımda yapılan:** yalnızca kanıt betiği düzeltildi: E6 her çalıştırmada yeni bir `test.bozuk-<sayı>` konusu açar ve "bu konu için önceden satır yok"
  kontrolü vardır (aksi halde "satır tabloda var" kontrolü eski satırla yanlışlıkla geçerdi). E6 yeni konuyla çalıştırıldı: 7/7 GEÇTİ.
- **Sonraki adımda servis tarafında yapılan (U7):** ekleme satır etkilemezse log artık "yazıldı" demez; "zaten kayıtlıydı, EKLENMEDİ" der (WARN, konum ve gövdeyle) ve
  mesaj ayrı bir sayaçta (`reddedilen_zaten_kayıtlı`) görünür. `reddedilen` yalnızca tabloya eklenen satırları sayar. Birim testi ve altı mutasyon denemesiyle sabitlendi
  (`docs/test-results/10-u7-p13-mutasyon-denemeleri.md`). **Şema değişmedi:** konu yeniden yaratılırsa o mesaj yine tabloya girmez; tek kaydı WARN log satırıdır.

**P13 eki (V5):** Teklik anahtarına Kafka kayıt zamanı eklendi (`duplicate_events` ve `rejected_messages`); konu yeniden
yaratılınca aynı konum artık ayrı satır olur (ADR-0009).

## P15. Çatı, tanımlanmamış yolları belirteçsiz açıyordu (U8)

- **Belirti:** 401 yanıtının başlığında bizim tanımlamadığımız bir adres göründü. Gerçek sunucuda ölçülünce
  `/.well-known/oauth-protected-resource` (200), `/error` (500) ve `/logout` (302) belirteçsiz yanıt veriyordu.
- **Çıkarım:** "geri kalan her yol kapalı" kuralı yazmak yetmiyor; çatının eklediği süzgeçler yetki kuralından önce çalışabiliyor.
- **Çözüm ve doğrulama:** ADR-0008 "Çatının kendiliğinden açtığı yollar"; `OpenPathsTest`.

## P14. Veritabanı kapalıyken API 500 dönüyordu (U8)

- **Belirti:** Docker kapsayıcıları kapalıyken giriş isteği 500 döndü; logda `CannotGetJdbcConnectionException`.
- **Neden:** Bağlantı hatası için özel bir işleyici yoktu; Spring yakalanmayan her hatayı 500 yapar.
- **Çözüm:** `DatabaseUnavailableHandler`: bağlantı kurulamaması ya da kopması 503 ve "Veritabanına ulaşılamıyor" iletisi; iç
  ayrıntı yalnızca sunucu logunda. SQL ve veri hataları 500 kalır.
- **Doğrulama:** `DatabaseDownTest` (kimsenin dinlemediği porta gerçek bağlantı denemesi), `DatabaseErrorTest`; işleyici
  devre dışı bırakılınca 4 test kaldı. Paketlenen jar kapalı porta yönlendirilince giriş 503 döndü.

## P16. Mosquitto: Windows'tan bağlanan parola ve ACL dosyaları için izin uyarısı (U9)

- **Belirti:** Broker açılırken "world readable permissions ... Future versions will refuse to load this file" uyarıları.
- **Neden:** Windows'tan bağlanan dosyalar kapsayıcıda herkese açık izinli ve sahibi `root` görünüyor.
- **Çözüm:** Dosyalar başlangıçta `/mosquitto/run` altına sahibi `mosquitto`, izin 0600 olarak kopyalanıyor. Uyarılar kayboldu.

## P17. Test CA'sı `.gitignore`'daki `*.pem` kuralına takıldı (U9)

- **Belirti:** Testlerin kullandığı açık sertifika commit'e girmedi; temiz bir klonda testler kalırdı.
- **Çözüm:** Yalnızca `**/src/test/resources/test-ca.pem` için istisna. Özel anahtar içermez (atılmıştır).

## P18. Güvenlik testinde "null-valued expression" hatası (U9)

- **Belirti:** `u9-guvenlik-testleri.ps1`'in ağ bölümü "You cannot call a method on a null-valued expression" ile kesildi; 38 kontrolden 1'i KALDI, bölümün 3 kontrolü çalışmadı.
- **Neden:** Yayımlanmamış portta `docker port` hiç çıktı vermez; Windows PowerShell 5.1'de `([string](...)).Trim()` boş değer üzerinde çağrıldı. Güvenlik açığı değil, betik hatası.
- **Çözüm:** Çıktı `"$(...)".Trim()` ile metne çevrildi. İlk sonuç (`sonuc.txt`) kayıt olarak duruyor, yeniden çalıştırma ayrı dosyada.

## P19. Test brokeri açılır açılmaz kapanıyordu (U10)

- **Belirti:** Testcontainers "Container startup failed"; Mosquitto kapsayıcısı çıkış kodu 1.
- **Neden:** `withCommand(String)` komutu boşluklardan böler; `sh -c` yalnızca ilk kelimeyi çalıştırdı.
- **Çözüm:** Komut tek parça dizi olarak verildi.

## P20. Eşzamanlılık testi yarış yapmıyordu (U10)

- **Belirti:** İki servisli testte bütün satırları hep tek servis yazdı (0 + 600).
- **Neden:** İkinci servis gruba geç katılıp birikimi sonradan okuyordu; sonuç doğruydu ama yarış yoktu.
- **Çözüm:** İki servis de bölümlerini aldıktan sonra mesaj gönderiliyor; üç denemede yaklaşık yarı yarıya paylaşıldı.

## P21. Ryuk portu ağa açık ve kimlik sormuyor (U10)

- **Belirti:** Test sırasında `testcontainers/ryuk` `0.0.0.0` ve `[::]` üzerinde yayımlanıyor.
- **Etkisi:** Aynı ağdan erişebilen biri kendi süzgecini göndererek kapsayıcı ya da disk sildirebilir (denenmedi; yalnızca
  bağlantının kimliksiz kabul edildiği, hiçbir şeye uymayan süzgeçle görüldü).
- **Çözüm:** Ryuk kapatıldı (kök POM); kesilen testten kalan kapsayıcılar etiket komutuyla silinir (README, ADR-0012).

## P22. Sertifika yenilenirken MQTT parola dosyası yazılamadı (U11)

- **Belirti:** `generate-certs.ps1 -Yenile`: "can't create /cikti/mosquitto-passwd: nonexistent directory".
- **Neden:** Çalışan `iot-mosquitto`, `certs/mosquitto-passwd` dosyasını tek dosya olarak bağlı tutuyordu; dosya altından
  taşınınca aynı yolda yenisi oluşturulamadı (Docker Desktop'ta Windows bağlaması). Broker durdurulunca yazıldı.
- **Çözüm:** Betik, `iot-mosquitto` çalışıyorsa hiçbir dosyaya dokunmadan durup `docker compose stop mosquitto` komutunu
  söylüyor.

## P23. Kabul betiği başka projelerin kapsayıcılarını saydı (U11)

- **Belirti:** `u11-compose-testleri.ps1` ilk çalıştırmada 6 kontrol KALDI: Kafka ve PostgreSQL "exited", 127.0.0.1 dışında
  2 port, başka projelerin kapsayıcılarında bellek sınırı yok.
- **Neden:** Kapsayıcılar yalnızca compose **servis adıyla** aranıyordu; bu bilgisayardaki başka projelerin aynı adlı
  servisleri de eşleşti. Betik yalnızca okuma yaptı; hiçbirini değiştirmedi.
- **Çözüm:** Arama compose **proje adıyla** da sınırlandı; çakışma denetimi yalnızca `iot-` projelerine bakıyor.

## P24. Entegrasyon sonucu önceki sonucun üzerine yazıldı (U11 regresyonu)

- **Belirti:** `u8-api-testleri.ps1 -Testler Entegrasyon` sonrası commit'li `entegrasyon-sonuc.txt` değişmiş görünüyordu.
- **Neden:** Benzersiz ad `sonuc.txt` için hesaplanıp sonra başına `entegrasyon-` ekleniyordu; o klasörde `sonuc.txt` hiç
  olmadığı için hep aynı dosyaya yazılıyordu.
- **Çözüm:** Benzersiz ad doğrudan `entegrasyon-sonuc*.txt` için aranıyor. Önceki sonuç git'ten geri alındı, yeni sonuç
  `-2` adıyla saklandı.

## P25. Boş bayt içeren girdi 500 döndürüyordu (U11c, güvenlik taraması)

- **Belirti:** `deviceId=%00` ve kullanıcı adında boş bayt olan giriş isteği 500 döndürüyordu.
- **Neden:** PostgreSQL metinde boş baytı kabul etmez; API bu girdiyi sorgudan önce reddetmiyordu.
- **Nasıl bulundu:** ZAP'in ilk turu temiz çıktı, çünkü ürettiği değerler girdi denetiminde kalıp sorguya ulaşmıyordu.
  API tanımına geçerli örnek değerler eklenince üç uçta 500 göründü; giriş ucundaki yol koda bakılarak bulundu.
- **Çözüm:** Girdi doğrulaması (DY-19). Önce 500'ü gösteren test yazıldı, sonra düzeltildi.
- **Ders:** "0 bulgu" sonucu, tarayıcının koda ne kadar ulaştığı denetlenmeden yeterli sayılmaz.

## P26. BCrypt uzun parolayı sessizce kesiyordu (U11c)

- **Belirti:** Belirti vermiyordu: 72 baytlık parolanın sonuna ek yapılmış parola da kabul edilirdi.
- **Neden:** BCrypt parolanın yalnızca ilk 72 baytını kullanır; `matches` fazlası için hata vermez. API 100 karaktere
  izin veriyordu.
- **Çözüm:** Girişte bayt sınırı ve ilk kurulumda `flyway` denetimi (DY-20). Önce 73 baytın reddini bekleyen testler
  yazıldı ve başarısız oldukları görüldü.

## P27. Yük ölçümünde iki koşuda negatif gecikme (U11b)

- **Belirti:** 42 koşunun ikisinde toplam 10 satırda `received_at` (ya da COMMIT zamanı) `measured_at`'ten önce çıktı;
  en büyük fark -4 ms.
- **Neden:** doğrulanmadı. İki saat de aynı sanal makinenin saatidir; dokuz satırın 7 ms içinde kümelenmesi saatin kısa süre
  geri ayarlanmasına uyuyor.
- **Ne yapıldı:** planlanan kural uygulandı; iki koşu geçersiz sayıldı ve özet hesaplarından çıkarıldı. Ham veri korundu.
  Sonuçlar değişmedi (DY-21 U11b-4).
- **Ders:** geçerlilik kuralı yalnızca yazılı kalırsa uygulanmayabilir; betik negatifi sayıyordu ama ilk özet tablosu
  koşuları dışlamadan çıkmıştı. Kural çözümleme betiğine konuldu.

## P28. `docker kill` yeniden başlatma politikasını devreye sokmadı (U11b)

- **Belirti:** Ani çökme denemesinde öldürülen işleme örneği `exited` kaldı, `yeniden_baslama=0`; servis `unless-stopped`
  politikasıyla tanımlı.
- **Neden:** Docker `docker kill` ile durdurulan kapsayıcıyı elle durdurulmuş sayar. Aynı politikalı geçici kapsayıcıda
  denendi: `docker kill` sonrası yeniden başlamadı, içeriden `kill -9` ile ölen kapsayıcı yeniden başladı.
- **Çözüm:** Politika değişmedi. Sonuç "kendiliğinden toparlanma yok" diye değil yöntem notu olarak yazılır; gerçek servis
  üzerinde içeriden öldürme denemesi ileride yapılacaktır (DY-21 U11b-7).
