# Değişiklik Yönetimi notları (3. ara rapor için)

Bu dosya, tasarımdan sonra verilen kararların raporlardaki hangi ifadeleri etkilediğini toplar.
3. raporun Değişiklik Yönetimi tablosu buradan yazılacak. **1. ve 2. rapor bu dosyadaki nedenlerle henüz
değiştirilmedi.** Raporlarda tarih yazılmaz; bu yüzden tabloda tarih sütunu yoktur.

## DY-1: Spring Boot 3 yerine Spring Boot 4.1.3

| | |
| --- | --- |
| Eski | Spring Boot 3 |
| Yeni | Spring Boot 4.1.3 |
| Gerekçe | Spring Boot 3.5'in ve Spring Security 6.5'in açık kaynak desteği Haziran 2026'da bitti; 4.1 Temmuz 2027'ye kadar destekleniyor (ADR-0002) |
| Alternatifler | 3.5.16 (desteği bitti), 4.2.0 (serinin ilk sürümü) |
| Karar veren | Öğrenci |

**Raporlardaki "Spring Boot 3" ifadesinin geçtiği yerler:**

| Yer | Metin | Yapılacak |
| --- | --- | --- |
| 1. rapor, `docs/raporlar/rapor1.py` 230. satır (Tablo 3.2, ilk satır) | "Java 21, Spring Boot 3, Maven" | 3. raporda "Spring Boot 4.1" olarak anlatılır; 1. rapor tarihçe olarak kalır |
| 1. rapor, `rapor1.py` 327. satır (Tablo 4.2, maliyet) | "Java 21, Spring Boot, Kafka, ..." | Sürüm yok, değişiklik gerekmez |

2. raporda "Spring Boot" sürümü geçmiyor ("Spring Security" geçiyor, sürümsüz).
Proje yönergesinin teknoloji listesinde de "Spring Boot 3" yazıyor (rapor değil, güncellenmesi öğrencinin kararına bağlı).

## DY-2: JUnit 5 yerine JUnit 6.0.3 (Spring Boot 4.1 yönetiyor)

Spring Boot 4.1.3'ün BOM'u JUnit Jupiter 6.0.3'ü getiriyor. Test yazma biçimi aynı (`org.junit.jupiter.api`);
yalnızca sürüm numarası değişti.

| Yer | Metin |
| --- | --- |
| 1. rapor, `rapor1.py` 243. satır (Tablo 3.2) | "JUnit 5, Mockito, Testcontainers" |
| 1. rapor, `rapor1.py` 348. satır (Bölüm 4.3) | "birim testleri (JUnit 5, Mockito)" |
| Proje yönergesi, teknoloji listesi | "Test: JUnit 5, Mockito, Testcontainers" |

## DY-3: Sürümsüz geçen ama sürümü değişen kütüphaneler (raporlarda değişiklik gerekmez)

Raporlarda sürüm yazılmadığı için ifadeler doğru kalıyor; 3. raporda "kullanılan teknolojiler"
bölümünde gerçek sürümler yazılmalı.

| Kütüphane | Boot 4.1.3 ile gelen | Fark |
| --- | --- | --- |
| Jackson | 3.1.8 | grup kimliği ve paket `tools.jackson`; bilinmeyen alan reddi varsayılan kapalı |
| Spring Security | 7.1.3 | yeni ana sürüm |
| Testcontainers | 2.0.5 | yeni ana sürüm |
| Flyway | 12.4.0 | |
| Kafka istemcisi | 4.2.2 | |

## Daha önce yapılan değişiklikler (bilgi için; raporlara işlendi)

| Değişiklik | Eski | Yeni | Gerekçe |
| --- | --- | --- | --- |
| MQTT sürümü | 5.0 (kaynak [1]) | 3.1.1 (ISO/IEC 20922) | Paho mqttv3 istemcisi olgun, manuel onay ve kalıcı oturum destekliyor |
| TLS | "zaman kalırsa eklenecek" | MQTT ve REST API için 3. rapor kapsamında zorunlu | Projenin güvenlik iddiası |

## DY-4: U3 sensör simülatöründe alınan kararlar (U3-1 ... U3-12)

Tasarımla **çelişen** bir değişiklik yoktur: F1–F3 (ayarlanabilir sensör sayısı ve hız, Tablo 4.1 alanları, mükerrer
modu) ve "yük üretimi simülatörle yapılır" kararı aynen geçerlidir. Aşağıdakiler 2. raporda olmayan, uygulama sırasında
verilen yeni kararlardır (ayrıntı: `docs/adr/0003-sensor-simulatoru.md`, problemler: `docs/karsilasilan-problemler-notlari.md`).

| No | Karar | 2. raporda | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U3-1 | `--rate` toplam mesaj/sn (mükerrer dahil) | belirtilmemişti | Brokera binen gerçek yük budur | Yalnızca benzersiz mesaj sayısı |
| U3-2 | Yayıncıda `cleanSession=true`, bellekte kalıcılık, otomatik yeniden bağlanma kapalı | yok | Dosya bırakmaz; sessiz yeniden bağlanma mesajı gizlice tekrarlayabilir | Dosya kalıcılığı, otomatik yeniden bağlanma |
| U3-3 | Seed yalnızca değerleri ve mükerrer kararını belirler; eventId her zaman rastgele UUID | seed yoktu | Aynı seed'li iki çalıştırma veritabanında mükerrer sayılmasın | eventId'yi seed'den türetmek |
| U3-4 | Yayın hatası yeniden denenmez; `hata` ve `onaysız` sayaçları tutulur | yoktu | Simülatör ölçüm aracıdır; yeniden deneme gönderilen sayısını belirsizleştirir ve istemeden mükerrer üretir | Uygulama düzeyinde yeniden deneme |
| U3-5 | Bitişte zaman sınırlı PUBACK bekleme; Ctrl+C kancası; sonuç TAMAM / YARIDA KESİLDİ / SORUN VAR; çıkış kodları 0 / 1 / 2 / 3 / 130 | yoktu | Bilerek yapılan temiz durdurma hata değildir | İkili (temiz / değil) sonuç |
| U3-6 | `--summary-file` ile JSON özet | yoktu | U7'de veritabanı sayılarıyla karşılaştırılacak | Yalnızca ekran günlüğü |
| U3-7 | Parola yalnızca `MQTT_PASSWORD` ortam değişkeninden; `--password` benzeri parametreler reddedilir | yoktu | Komut satırı süreç listesinde ve komut geçmişinde görünür | Komut satırı parametresi |
| U3-8 | Paho mqttv3 1.2.5 sürümü sabitlendi; CVE denetimi yapıldı (1.2.5 etkilenmez; kayıt CVE-2019-11777 yalnızca 1.2.1'den öncesini etkiler) | yoktu | Spring Boot BOM'u yönetmiyor; CVE TLS ana bilgisayar adı doğrulamasıyla ilgili | Paho v5 istemcisi, Spring Integration MQTT |
| U3-9 | Konsol çıktısına UTF-8 zorlanmaz (`stdout.encoding` varsayılanı); JSON özet UTF-8 (P1) | yoktu | Varsayılan Windows PowerShell 5.1'de Türkçe harfler bozuluyordu | Zorla UTF-8 |
| U3-10 | `scripts/run-simulator.ps1`: gerçek `java.exe`'yi `JAVA_HOME` üzerinden çağırır (P3) | yoktu | PATH'teki Oracle `javapath` yönlendiricisi Ctrl+C'de çıkış kodunu ve özeti bozuyordu | PATH'teki `java` komutu |
| U3-11 | Birimler `C`, `%`, `mm/s`; normal ve anomali değer aralıkları | yoktu | U4'te eşikler bu aralıklarla uyumlu seçilecek | — |
| U3-12 | Mükerrer taklidi yalnızca bitişik ve bayt bayt aynı yeniden gönderimdir; araya karışmış ve gecikmeli mükerrer, U7'ye T-D testi olarak eklendi | yoktu | Gerçekte mükerrer geç ve başka mesajların arasında gelebilir | Simülatöre gecikmeli mükerrer modu (U6'da karar) |

**Sayaç notu.** Proje belgesindeki dört sayaç (gönderilen benzersiz, gönderilen mükerrer, kaydedilen, reddedilen)
U3 ve sonraki adımlar arasında bölünür. U3'ün payı: gönderilen benzersiz, gönderilen mükerrer, onaylanan (PUBACK),
hata ve onaysız sayaçları (simülatör tarafı). "Kaydedilen" ve "reddedilen" (ve mükerrer olarak atılan) sayaçları veri alım
ve işleme servislerindedir (U5, U6); raporda "dört sayaç U3'te tamam" denmez. PUBACK toplamı mükerrerleri de içerir
(ör. 12 = 10 benzersiz + 2 mükerrer); veritabanı satır sayısıyla karşılaştırılacak değer benzersiz gönderilen sayısıdır
ve kesin eşitlik için hata ile onaysız sayaçlarının 0 olması gerekir.

**Doğrulama kanıtı.** Testlerin kuralları gerçekten koruduğu, bilerek bozulan 10 satırla gösterildi; her denemede en az bir
test kırıldı (`docs/test-results/04-mutasyon-denemeleri.md`).

## DY-5: U4 veritabanı ve altyapı kararları (U4-1 ... U4-9)

2. raporun ER modeliyle ve başlangıç eşiklerinin Flyway ile yüklenmesi kararıyla **çelişen** bir değişiklik yoktur.
Aşağıdakiler 2. raporda olmayan, uygulama sırasında verilen kararlar ya da tamamlamalardır (ayrıntı:
`docs/adr/0004-veritabani-gocleri.md`, `docs/adr/0005-kafka-kalici-disk.md`).

| No | Karar | 2. raporda | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U4-1 | Göçleri ayrı, tek seferlik `flyway` compose işi çalıştırır; SQL `db/migration/` içinde | kimin çalıştıracağı belirtilmemişti | İşleme servisi henüz yok; servisler Flyway bağımlılığı taşımaz; tek sahip çift çalışmayı önler | İşleme servisi / sorgulama API'si çalıştırsın, ayrı Maven modülü |
| U4-2 | Kullanıcı parolaları Flyway yer tutucusu + `pgcrypto` (BCrypt) ile V3'te hash'lenir; düz parola yalnızca yerel `.env`'de | "parolalar ortam değişkenlerinde" (N4) | Depoda düz parola yok; hash'i Postgres üretir | Hazır hash, Java tabanlı göç, uygulama açılışında oluşturma |
| U4-3 | ER'ye tamamlama: NOT NULL, `DEFAULT now()`, `thresholds` için iki CHECK, `users.role` CHECK, `alarms(created_at)` indeksi, okunur kısıt adları | ER ve Tablo 4.4'te yok (role kuralı yazılıydı) | Eksik veri yazılmasın; `GET /api/alarms` sorgusu hızlı olsun | Yalnızca raporlanan kısıtlar |
| U4-4 | Başlangıç eşikleri: TEMPERATURE 10–50, HUMIDITY 20–80, VIBRATION 0–10 | değerler belirtilmemişti | Simülatörün normal aralığı eşiğin içinde, anomali aralığı dışında kalsın | Başka eşik değerleri |
| U4-5 | V3'e en az 12 karakterlik parola denetimi eklendi | yoktu | Boş yer tutucu değeri boş parolalı kullanıcı üretebilirdi (ölçülerek doğrulandı) | Yalnızca compose'un `:?` denetimi |
| U4-6 | `docker-compose.yml`'den varsayılan parola kaldırıldı; `.env` zorunlu, `.env.example` depoda | geliştirme parolası compose içindeydi | Bilinen parolaya sessizce düşülmesin | Varsayılan parolayı bırakmak |
| U4-7 | Flyway imajı 12.4.0 (Spring Boot 4.1.3 ile aynı sürüm) | yoktu | U10 testleriyle aynı sürüm; 13.x çıkmış olsa da bilerek geride | En yeni sürüm |
| U4-8 | Kafka verisi kalıcı diskte (`kafkadata`), sabit KRaft `CLUSTER_ID` | 1. raporda "Mesajları kalıcı olarak tutan" (Kafka satırı) deniyordu, compose'ta disk yoktu | Rapordaki ifade `docker compose down` sonrasında da doğru olsun | Bind mount; disksiz bırakmak |
| U4-9 | `.gitattributes`: `*.sql text eol=lf` | yoktu | SQL dosyaları Linux konteynerine bağlanıyor; satır sonu sabit kalsın | Varsayılan |

**Sınırlamalar (raporda açık yazılacak).** V3 yalnızca bir kez çalıştığı için `.env`'deki parola sonradan değişirse
veritabanındaki parola değişmez (yeni göç ya da yönetim işlemi gerekir). "Kafka mesajları kalıcı olarak tutar" cümlesi
saklama süresi (varsayılan 168 saat) boyunca geçerlidir ve tek brokerlı, replikasyonsuz yapıda disk kaybı veri kaybıdır.
Hash'in Spring ile uyumu U8'de gerçek girişle sınanacak.

## DY-6: U5 veri alım servisi kararları (U5-1 ... U5-12)

2. raporun F4 ve F5 kararlarıyla (geçerli mesaj Kafka'ya `deviceId` anahtarıyla, `acks=all` ve idempotent producer ile yazılır;
geçersiz mesaj yazılmaz, loglanır) ve "MQTT onayı Kafka onayından sonra" kararıyla **çelişen** bir değişiklik yoktur. Aşağıdakiler
2. raporda olmayan ya da ayrıntısı verilmemiş kararlardır (ayrıntı: `docs/adr/0006-veri-alim-servisi.md`).

| No | Karar | Raporda | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U5-1 | Veri alım servisi (ve simülatör) **sade Java**, Spring Boot değil | 1. rapor Tablo 3.2, `rapor1.py` 230. satır: "Java 21, Spring Boot 3, Maven", kapsam "Tüm servisler". 2. raporda veri alım servisi için Spring Boot yazmıyor (yalnızca sorgulama API'sinde Spring Security var) | İş tek yönlü ve dar; onay mantığı açık yazılsın; daha az bağımlılık ve bellek. Spring Integration MQTT 2. raporda "mesaj onayı üzerinde doğrudan denetim" gerekçesiyle zaten elenmişti. İşleme ve sorgulama servislerinin Spring Boot olup olmayacağı U6 ve U8'de kararlaştırılır | Spring Boot |
| U5-2 | PUBACK'ler mesajların **geliş sırasıyla** gönderilir (`OrderedAcker`) | "manuel onay" vardı, sıralama yoktu | MQTT 3.1.1 §4.6 [MQTT-4.6.0-2] zorunlu kılar; Kafka onayları sırasız gelebilir | Kafka onayı gelen mesajı hemen onaylamak |
| U5-3 | Kafka yazımı kesin başarısız olursa bağlantı ayrı iş parçacığında kesilip yeniden kurulur (Kademe 2 B) | belirtilmemişti | Kalıcı oturum + MQTT-4.4.0-1: onaylanmamış mesajlar yeniden iletilir | Serviste yeniden gönder; süreci kapat |
| U5-4 | Bağlantı **nesil sayacı**: eski bağlantıya ait varış, tamamlama ve hata yok sayılır | yok | Eski bağlantıdan geç gelen Kafka onayı, yeni bağlantıda aynı numaralı başka mesajı yanlış onaylayamasın | Yok |
| U5-5 | `cleanSession=false`, sabit `clientId`, tek servis örneği | "kalıcı oturum" vardı | Servis kapalıyken gelen mesajlar broker'da beklesin; ikinci örnek ilkini atar (yatay ölçekleme Kafka tarafında) | Geçici oturum |
| U5-6 | **Yeni karar:** boyut üst sınırı **4096 bayt**; boyut aşılırsa mesaj ayrıştırılmadan reddedilir | yok | Büyük mesaj bellek ve işlemci harcatmasın (Mosquitto'nun `message_size_limit` varsayılanı sınırsız) | Sınırsız |
| U5-7 | **Yeni karar:** konudaki `deviceId` ve `sensorType` gövdedekiyle aynı olmalı, değilse reddedilir | yok | Bir cihaz başka cihaz adına veri yazamasın (U9'daki erişim listesiyle ikinci savunma) | Yalnızca şema |
| U5-8 | Reddedilen mesaj loglanır (nedenler + en çok 120 karakter, kontrol karakterleri temizlenmiş), sayılır ve **onaylanır** | F4: "geçersiz mesajı Kafka'ya yazmaz, loglar"; sayaç ve onay yoktu | Onaylanmazsa her bağlanışta tekrar gelir (zehirli mesaj döngüsü); log enjeksiyonu önlenir | Onaylamamak |
| U5-9 | Mosquitto: kalıcılık (`mosquittodata` diski), `autosave_interval 10`, `max_inflight_messages 500`, `max_queued_messages 100000`, `max_queued_bytes` 64 MB | yok | Varsayılanlar (kalıcılık kapalı, 20, 1000, 1800 sn) servis kapalıyken ve onay gecikirken yetersiz (ADR-0006'da hesap) | Varsayılanlar |
| U5-10 | `MqttConnectionSettings` `common` modülüne taşındı | yok | Simülatör ve veri alım servisi aynı ayarı kullanır; TLS (U9) tek yerden eklenir | Kopyalamak |
| U5-11 | Loglama: `slf4j-simple`, UTC ve ISO-8601 zaman damgası; sayaçlar bellekte (log + kapanış özeti) | yok | Kafka istemcisi slf4j kullanır; basit tutma | Spring Actuator |
| U5-12 | Windows'ta Kafka istemcisi için `-Djdk.net.unixdomain.tmpdir=<proje>\.tmp` (betikte) | yok | JDK 21 `Selector` açamıyordu (`karsilasilan-problemler-notlari.md` P8) | Varsayılan TEMP |

**Sayaç notu.** Adım planındaki dört sayaçtan veri alım servisi **alınan**, **Kafka'ya yazılan** ve **reddedilen** sayaçlarını tutar
(ayrıca Kafka hatası, bekleyen, gönderilen onay ve yeniden bağlanma). Veritabanına **kaydedilen** ve mükerrer olarak atılan
sayaçları işleme servisindedir (U6). Sayaçlar bellekte olduğu için servis yeniden başlayınca sıfırlanır; kayıpsızlık veritabanındaki
satır sayısıyla gösterilir.

**Doğrulama kanıtı.** Birim testle denenebilen 20 mutasyonun hepsi en az bir testi kırdı; manuel onay, abonelik QoS 1 ve nesil
filtresi gibi Paho bağlantısı gerektiren üç kural birim testle korunmuyor (`docs/test-results/06-ingestion-mutasyon-denemeleri.md`).
Gerçek broker ve Kafka ile yedi duman deneyi yapıldı (ADR-0006).

## DY-7: Host portlarının `.env` ile ayarlanabilir olması (PostgreSQL 5433 → 5435, Mosquitto 1883 → 1884 bu makinede)

Bir tasarım kararından sapma değil, çevre kaynaklı bir değişiklik: aynı makinede başka bir proje (`akilli-ev`) 1883 ve 5433'ü
tuttu (`docs/karsilasilan-problemler-notlari.md` P10). Konteynerlerin iç portları (1883, 5432) ve aralarındaki bağlantılar
değişmedi; yalnızca bilgisayardan erişim portları değişti.

| Konu | Eski | Yeni | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| PostgreSQL host portu | sabit `5433` | `.env`'deki `POSTGRES_HOST_PORT` (varsayılan `5433`; bu makinede `5435`) | `akilli-ev-postgres-gateway` 5433'ü tutuyor; bilgisayardan bağlanan servis yanlış veritabanına gidebilirdi | Diğer projeyi durdurmak (her açılışta geri gelir) |
| Mosquitto host portu | sabit `1883` | `.env`'deki `MQTT_HOST_PORT` (varsayılan `1883`; bu makinede `1884`) | `akilli-ev-mosquitto` 1883'ü tutuyor ve kimlik doğrulaması istiyor | Anonim bağlantıyı diğer projenin brokerında açmak (başka projeye dokunmak, reddedildi) |
| MQTT portunu verme | her komutta elle | `run-ingestion.ps1` ve `run-simulator.ps1` `.env`'den okur; açık port (`MQTT_PORT`, `--port=`) önceliklidir | Port numarasını elle yazmak hata riskli (yanlışlıkla diğer projenin brokerına gidebilir) | Elle yazmak |

**Raporlarda geçen yerler (rapor metinleri değiştirilmedi, tarihçe olarak kalır):**

| Yer | Metin | Yapılacak |
| --- | --- | --- |
| 1. rapor, `docs/raporlar/rapor1.py` 275. satır (altyapı doğrulama paragrafı, aksaklık-çözüm örneği) | "bilgisayarda yerel olarak kurulu PostgreSQL 15, 5432 portunu kullandığı için ... konteyner dışarıya 5433 portundan açılmıştır" | O an için doğru kalır. 3. raporun "Karşılaşılan sorunlar" bölümünde ikinci bir örnek olarak P10 anlatılır: 5433 de başka bir proje tarafından tutulunca host portu `.env` ile ayarlanabilir yapıldı, bu makinede `5435` |
| `docs/adr/0001-altyapi-secimi.md` 38. satır | "PostgreSQL dışarıya **5433** portundan açıldı" | Altına "U5 notu" eklendi (aşağıdaki bağlantı) |
| `docs/screenshots/01-docker-compose-ps.png` (1. rapor Şekil 3.1) | O günkü `docker compose ps -a` çıktısı | Değişmez; o günün gerçek durumudur |
| `README.md` port tablosu | `localhost:1883`, `localhost:5433` | Güncellendi: portların `.env` ile değiştiği ve çakışma uyarısı yazıldı |

**Rapor ve ekran görüntüsü kuralı.** `docker compose ps -a` çıktısı rapora girecekse, `iot-mosquitto` ve `iot-postgres` satırlarında
portlar `0.0.0.0:<port>->...` biçiminde görünmeli; yalnızca `1883/tcp` gibi bir gösterim yayımlanamamış bir portu gösterir (P10).

## DY-8: U6 işleme servisi kararları (U6-1 ... U6-13)

Ayrıntı: `docs/adr/0007-isleme-servisi.md`. Aşağıdakiler, 2. raporda ya da 1. raporda yazılandan **farklı** ya da 2. raporda
ayrıntısı verilmemiş kararlardır. 2. raporun F6 (işleme servisi Kafka'dan okur, veritabanına yazar), F7 (offset yalnızca veritabanı
işlemi tamamlandıktan sonra) ve F8 (yeni satır eşik dışındaysa alarm; mükerrer alarm üretmez) kararlarıyla **çelişen** bir değişiklik yoktur.

| No | Karar | Raporda | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U6-1 | **Sade Java** (Spring uygulama çatısı yok): işleme servisi, veri alım servisi ve simülatör `kafka-clients` / Paho / düz JDBC kullanır; yalnızca sorgulama API'si (U8) Spring Boot uygulaması olacak | **1. rapor, Tablo 3.2: "Java 21, Spring Boot 3, Maven — Tüm servisler".** 2. raporda "Eclipse Paho ... mesaj onayı üzerinde doğrudan denetim (basit tutma ilkesi)" gerekçesi var; işleme servisi için ayrı bir çatı kararı yok | Bu servisin değeri *"önce veritabanı COMMIT, sonra offset"* sırasıdır; `spring-kafka` bunu gizler, sade kodda okunur ve test edilir. Daha az bağımlılık/bellek (`-Xmx256m`). Not: Spring Boot, **tüm modüllerde bağımlılık sürümü yönetimi (BOM) ve çalıştırılabilir jar paketleme eklentisi olarak** kullanılıyor; "Spring Boot ile derlenen" ifadesi doğrudur, "tüm servisler Spring uygulamasıdır" ifadesi doğru değildir. 3. raporda bu fark açıkça yazılacak | `spring-kafka` + `spring-jdbc` |
| U6-2 | **6. tablo:** `rejected_messages` (V4 göçü) | **2. rapor, "Veritabanı Tasarımı" alt başlığı, Şekil 4.2 ve Tablo 4.4: veritabanı beş tablodan oluşur** (`thresholds`, `devices`, `readings`, `alarms`, `users`) | İşlenemeyen mesaj sessizce kaybolmasın: neden ve kısaltılmış gövde saklanır; `UNIQUE(konu, bölüm, offset)` ile yeniden okumada çiftlenmez | Yalnızca log (kalıcı iz yok); Kafka'da ölü mektup konusu (veritabanı işlemiyle atomik değil) |
| U6-3 | İşlem birimi: her `poll()` grubu (en çok 500 kayıt) **tek veritabanı işleminde**; hata olursa kayıt kayıt ayrıştırılır | 2. raporda işlem birimi belirtilmemiş ("veritabanı işleminden sonra elle commit") | Mesaj başına COMMIT hedef hız için riskli; grup hatasında sorunlu kayıt ayrıştırılır | Mesaj başına işlem; `executeBatch` |
| U6-4 | Eşikler her toplu işlemin başında okunur; **eski alarmlar geriye dönük yeniden hesaplanmaz** | 2. raporda eşiklerin ne zaman okunacağı yok; `PUT /api/thresholds` var | Alarm, işlendiği andaki kurala göre verilmiş bir olaydır | Süreli önbellek; geriye dönük yeniden hesaplama |
| U6-5 | Bozuk (şemaya uymayan) ya da cihaz tipiyle çelişen mesaj **atlanır, offset ilerler, `rejected_messages`'a yazılır** | F4: geçersiz mesaj veri alım servisinde elenir; işleme servisinde ne yapılacağı yok | Hattı tıkamadan kaybı görünür kılar (derinlemesine savunma) | Servisi durdurmak |
| U6-6 | Hata sınıfları: geçici (yeniden dene), kayda özgü (ayrıştır, reddet), kurtarılamaz (servis durur); bilinmeyen kod geçici sayılır | yok | Veri kaybetmemek için; yanlış parola gibi yapılandırma hatasında sonsuz denememek için | Hepsini yeniden denemek |
| U6-7 | Veritabanı geçici kapalıyken aynı grup **bellekte** beklenir, bölümler `pause` edilir, `poll()` sürer; offset ilerlemez | **Plan:** Kafka'da geri sarma (`seek`) | `poll()` sürdüğü için grup üyeliği düşmez; basit | `seek` ile yeniden okuma |
| U6-8 | **`received_at` her satır için uygulama saatinden, INSERT'ten hemen önce** yazılır (`DEFAULT now()` yedek) | 2. rapor Tablo 4.4: `received_at` sütunu var, nasıl dolacağı belirtilmemiş; N9 (uçtan uca gecikme) ölçülecek | `now()` işlem başlangıcıdır, gruptaki tüm satırlar aynı değeri alır ve N9 ölçümünü bozar (duman denemesinde 300 satırlık grup 0,56 sn'ye yayıldı). Birim testle sabitlendi | `DEFAULT now()`; SQL'de `clock_timestamp()` |
| U6-9 | Alarm iletisi ASCII Türkçe (`deger 72.5 ust esik 50.0 uzerinde (TEMPERATURE)`) | 2. raporda ileti biçimi yok | Windows konsolunda Türkçe karakter bozulması (P1) | Türkçe karakterli ileti |
| U6-10 | Sayaçlar yalnızca COMMIT edilmiş işlemlerden sayılır; çökme sonrası yeniden okunan mesajlar **mükerrer sayılır** | Adım planı: "gönderilen benzersiz, gönderilen mükerrer, kaydedilen, reddedilen" sayaçları | Geri alınan grup sayacı şişirmesin; kayıpsızlık/mükerrersizlik kanıtı satır sayısıdır | Okunan kaydı saymak |
| U6-11 | Veritabanına şimdilik sahip kullanıcı `iot` ile bağlanılır; en az yetkili rol U9'da | 2. raporda veritabanı rolü yok | Bir adımda tek konu; **sınırlama olarak raporlanır** | Şimdi ayrı rol |
| U6-12 | `Backoff` ve `LogSanitizer` `common/util` paketine taşındı | yok | İki servis aynı yardımcıları kullanıyor; taşıma sonrası tüm testler geçti (common 78, simulator 105, ingestion 63, processing 63; P11 düzeltmesinden sonra common 99, processing 64) | Kopyalamak |
| U6-13 | **U5'te teslim edilen paylaşılan doğrulayıcı değişti:** `ReadingValidator` metin alanlarında kontrol karakterini reddeder (`unit`: ISO kontrol, U+2028/9, eşlenmemiş vekil; `deviceId` zaten desenle korunuyordu, testle kilitlendi) | 2. rapor Tablo 4.1: `unit` "ölçü birimi", yalnızca tür/uzunluk (en çok 16 karakter) | NUL içeren birim doğrulamadan geçip PostgreSQL'de `22021` hatası veriyordu (P11); loga sahte satır da ekletebilirdi. Mesajın biçimi (alanlar, sırası, türleri) değişmedi; yalnızca kabul edilen karakter kümesi daraldı. `common` 78 → 99 test, 7 mutasyon denemesi | Yalnızca işleme servisinde savunmak (kalıcı iz var, ama veri alım servisi geçersiz mesajı Kafka'ya yazmaya devam ederdi) |

**Ek kayıt.** V4 uygulanana kadar işleme servisi gerçek veritabanında başlamaz (başlangıçta şema sürümünü denetler):
`docker compose up -d` Flyway işini yeniden çalıştırır ve V4'ü uygular (yalnızca tablo ekler, veri silmez).

## DY-9: U7 kararları

| No | Karar | Raporda | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U7-2 | T-D2 (eşzamanlı mükerrer) Testcontainers yerine ayrı bir `iotdb_test` veritabanıyla çalışan bir JUnit testidir; `U7_TEST_DB_NAME` yoksa **Skipped** görünür | Adım planı: "U10'da Testcontainers" | Testcontainers U10'da gelecek; gerçek veritabanına yazmadan gerçek PostgreSQL davranışı şimdi sınanır | İki `psql` oturumu (yalnız veritabanını gösterir) |
| U7-1 | Tabloya eklenmeyen reddedilen mesaj ayrı sayılır (`reddedilen_zaten_kayıtlı`) ve log "yazıldı" demez | yok (2. raporda ret sayacının ayrıntısı yok) | Log ve sayaç veritabanının gerçeğini söylemeli; `kaydedilen`/`mükerrer` ayrımıyla aynı mantık | Yeni göçle tekilliğe zaman damgası katmak (şema değişikliği; şimdilik yapılmadı) |

## DY-10: Arayüz kararları (Swagger UI ve web arayüzü)

**Raporlarda ne yazıyor:**

- **2. rapor, "REST API Tasarımı ve Arayüz Prototipi":** "Projede grafik kullanıcı arayüzü bulunmaz; sisteme erişim arayüzü REST API'dir. Bu nedenle arayüz
  prototipi olarak uç noktalar (Tablo 4.5) ve örnek istek-yanıt çiftleri (Tablo 4.6) verilmiştir."
- **1. rapor, "Projenin Kapsamı":** bileşenler arasında kullanıcı arayüzü sayılmıyor (yalnızca REST API). Kapsam dışı bırakılanlar listesinde (hafif kriptografi, Redis,
  Kubernetes, ESP32 sensörü) arayüz adıyla geçmiyor. Prometheus ve Grafana "zaman kalırsa" diye yazılı.

| No | Karar | Raporda | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U8-1 | Sorgulama API'sine **Swagger UI** (springdoc) eklenir; "Authorize" ile JWT girilip uç noktalar tarayıcıdan denenir | 2. rapor: grafik arayüz yok, prototip Tablo 4.5/4.6 | Uç noktaların denenmesi ve gösterilmesi kolaylaşır | Yalnızca komut satırı istekleri |
| U8b-1 | Ayrı bir adımda **küçük bir web arayüzü**: giriş ekranı (JWT), son okumalar tablosu (cihaz filtresiyle), alarm listesi, birkaç saniyede bir otomatik yenileme. Sade TypeScript + Vite | **2. rapor: "grafik kullanıcı arayüzü bulunmaz"** — bu karar o cümleyi değiştirir | Danışmana gösterim (demo) bu arayüzle yapılacak | Yalnızca Swagger UI; React (gereksiz çatı ve kütüphane eklememe ilkesi nedeniyle seçilmedi) |
| U8-2 | Grafana bu adımda yok; zaman kalırsa U11'den sonra | 1. rapor: "zaman kalırsa" | Önce çekirdek işlevler. **Rapordan sapma değildir** | — |

**3. raporda yapılacaklar:** "arayüz yoktur" ifadesi yeni durumla değiştirilir; iş-zaman çizelgesine web arayüzü iş paketi eklenir; kurulum adımlarına arayüz
eklenir. 2. rapor tarihçe olarak değiştirilmez.

## DY-11: Sorgulama API'sinde 2. rapordan farklar

2. rapordaki yedi uç nokta (Tablo 4.5), roller ve 401/403/404 davranışı aynen uygulandı. Farklar:

| No | Karar | Raporda | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U8-3 | Yeni uç nokta `GET /api/readings?deviceId=&limit=`: **son kaydedilen** okumalar (tüm cihazlar ya da biri) | Tablo 4.5'te yok | Arayüzdeki "son okumalar" tablosu cihaz cihaz istek atmadan dolsun | Her cihaz için `latest` çağırmak |
| U8-4 | `GET /api/alarms` cihaz filtresi (`deviceId`) ve sayfalama alır | Tablo 4.5: "zaman aralığına göre alarmlar" | Arayüz ve büyük sonuçlar için | Tüm alarmları tek yanıtta dönmek |
| U8-5 | Yanıtlarda ek alanlar: girişte `tokenType` ve `role`; okumada `deviceId`, `sensorType`, `unit`, `receivedAt`; sayfada `size` | Tablo 4.6 örnekleri daha az alanlı | Arayüz rol ve birim bilgisine ihtiyaç duyar | Ek istek yapmak |
| U8-7 | Veritabanına ulaşılamıyorsa **503** ve anlaşılır ileti | Tablo 4.5 yalnızca 400/401/403/404 sayar | Kapsayıcılar kapalıyken giriş 500 dönüyordu (P14) | 500 bırakmak |
| U8-6 | Sayfa boyutu ya da `limit` sınırı aşılırsa **400** | T4: "Boyut üst sınıra indirilir veya istek reddedilir"; reddetme seçildi (sapma değildir) | İstemci eksik veriyi fark etsin | Sessizce üst sınıra indirmek |

## DY-12: Engellenen mükerrerlerin kaydı (veri modeli değişikliği, V5)

**Raporda:** ER modelinde 5 tablo (V4 ile `rejected_messages` eklenmişti, DY-8); mükerrer yalnızca engellenir, kaydı tutulmaz;
Tablo 4.5'te aşağıdaki uç noktalar yok.

| No | Karar | Gerekçe | Alternatif |
| --- | --- | --- | --- |
| V5-1 | Yeni tablo `duplicate_events` (7. tablo); `readings`'e Kafka kaynak konumu sütunları | Engellenen mükerrer arayüzde gösterilebilsin; yeniden okuma ile tekrar gönderim ayrılabilsin | Yalnızca sayaç ve log |
| V5-2 | `cause` ayrımı; liste ve ana sayı yalnızca `TEKRAR_GONDERIM` | Kafka'dan yeniden okuma gönderenin tekrarı değildir | Hepsini tek sayı yapmak |
| V5-3 | Teklik anahtarına Kafka kayıt zamanı (`duplicate_events` ve `rejected_messages`) | P13: konu yeniden yaratılınca yeni satır yutuluyordu | Sınırlama olarak bırakmak |
| V5-4 | `GET /api/duplicates`, `GET /api/stats`, `GET /api/rejected-messages` (sonuncusu yalnızca ADMIN) | Demo ve izlenebilirlik; ham gövde yalnızca yöneticiye | Veritabanına elle sorgu |
| V5-5 | "Reddedilen" her yerde **yalnızca işleme servisinin reddettikleri** olarak adlandırılır | Veri alım servisinin reddettikleri veritabanında yok | Genel "reddedilen" sayısı (yanıltıcı) |

**3. raporda yapılacaklar:** ER diyagramı 7 tabloyla güncellenir; uç nokta tablosuna üç satır eklenir.

**U8b (web arayüzü) için gereksinim:** "reddedilen" sayısı ve listesi ekranda "yalnızca işleme servisinin reddettikleri"
açıklamasıyla gösterilir.

## DY-13: Web arayüzü için yeni araçlar (U8b)

**Raporda:** teknoloji listesi Java ekosistemidir; 2. rapor "grafik kullanıcı arayüzü bulunmaz" der (DY-10, U8b-1).

| No | Karar | Gerekçe | Alternatif |
| --- | --- | --- | --- |
| U8b-2 | Node.js, TypeScript, Vite, Vitest ve jsdom eklendi (yalnızca geliştirme araçları; çalışma anında kütüphane yok) | Küçük, tiplenmiş ve testli bir panel | Çatılı arayüz (React); derlemesiz JavaScript |
| U8b-3 | Arayüz API'den ayrı sunulur (`localhost:5173`, CORS) | API'de belirteçsiz yeni yol açmamak | API'nin statik dosya sunması |

**3. raporda yapılacaklar:** teknoloji tablosuna araçlar, iş-zaman çizelgesine arayüz iş paketi, use-case diyagramına "paneli
izle", ekran görüntüleri. 2. rapor tarihçe olarak değiştirilmez.

## DY-14: Güvenlik altyapısı (U9)

TLS, kimlik doğrulama ve Kafka/PostgreSQL'in şifresiz kalması 2. raporla uyumludur (Bölüm 4 sınırlamaları, N4, T5, T6).
Raporda olmayan ya da farklı olanlar:

| No | Karar | Raporda | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U9-1 | MQTT 8883, API 8443; şifresiz 1883 ve HTTP tamamen kapalı | Port belirtilmemiş | Standart TLS portları; boş oldukları denetlendi | Şifresiz dinleyiciyi de açık tutmak (T6'ya aykırı) |
| U9-2 | CA'da ad kısıtlaması (yalnızca localhost ve 127.0.0.1) | yok | CA Windows güven deposuna eklendiği için anahtarı sızsa bile başka siteye sertifika üretilememeli | Kısıtsız CA |
| U9-3 | Girişte deneme sınırı (5 yanlış, 60 sn) | yok | Parola tahminini yavaşlatmak | Sınır koymamak |
| U9-4 | Veritabanında üç servis rolü ve `db-roles` işi | Tek veritabanı kullanıcısı | En az yetki | Süper kullanıcıyla bağlanmak |
| U9-5 | Bütün yayımlanan portlar 127.0.0.1 | yok | Kafka'da kimlik doğrulama yok; ağdan yazılabiliyordu | Kafka'ya SASL/TLS (tek makine için orantısız) |
| U9-6 | Port varsayılanları kaldırıldı | yok | Eksik ayarda başka projenin brokerına/veritabanına bağlanıyordu (P10) | Varsayılanı bu makineye göre değiştirmek |
| U9-7 | Arayüz sayfası HTTP'de kalır (`localhost:5173`), API çağrıları HTTPS | yok | Sayfa yalnızca bu bilgisayarda; sınırlama | `vite preview`'i de HTTPS yapmak |

**3. raporda sınırlama olarak:** Kafka ve PostgreSQL bağlantıları şifresizdir ve Kafka'da kimlik doğrulama yoktur; bu
bilgisayardaki bir süreç Kafka'ya yazabilir. Java istemcileri CA'nın ad kısıtlamasını denetlemez (denenmedi; JDK güven
çapasındaki kısıtları uygulamayabilir); kısıtlama Windows zincir doğrulamasında ve OpenSSL'de sınandı.

## DY-15: Otomatik testler (U10)

| No | Karar | Öncesi / plan | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U10-1 | Veritabanı testleri Testcontainers'a taşındı (U7-2'deki geçici yol kapandı) | Ayrı `iotdb_test`, elle ayar, varsayılan atlanır | Her `mvn test`'te çalışsın | `iotdb_test`'te kalmak |
| U10-2 | Yeni `test-support` modülü | 5 modül | Kapsayıcı kurulumu tek yerde | Kopyalamak |
| U10-3 | Gerçek Kafka ve Mosquitto testleri | Adımda yalnızca veritabanı ve API isteniyordu | Manuel onay gibi kurallar birim testle korunmuyordu | Elle duman testi |
| U10-4 | `u7` (TD2) ve `u8` (Entegrasyon) betikleri yeni testleri çalıştırır | Ortam değişkeniyle `iotdb_test` | Testler değişti; eski kanıtlar duruyor | Betikleri bırakmak |
| U10-5 | Testcontainers'ın temizlik yardımcısı Ryuk kapalı | Planda açık kalacaktı | Portu ağa açık ve kimlik sormuyor | Açık bırakmak |

`iotdb_test` veritabanı silinmedi, artık kullanılmıyor.

## DY-16: Yük testinde mesaj yükü proje simülatörüyle (U11b planı)

| No | Karar | Raporlarda | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U11b-1 | MQTT mesaj yükünde k6 yerine projenin simülatörü | 1. rapor: "k6 ile yük testi" (Tablo 1.1, 3.2). 2. rapor aynı kararı vermiş: "Simülatör (MQTT), k6 (API)" (Giriş; Tablo 4.3) | k6 MQTT'yi eklentisiz konuşmuyor; simülatör gerçek mesaj biçimini ve mükerrerleri üretiyor, hızı ayarlanabiliyor | `xk6-mqtt` eklentisi derlemek |

2. raporda API yükünün k6 ile test edileceği belirtilmişti. Projenin performans kriteri (K4, N1) veri hattına ilişkin olduğu ve API izleme amaçlı, az kullanıcılı olduğu için, süre kısıtı nedeniyle yük testi veri hattına odaklandı; API yük testi kapsam dışı bırakıldı.

## DY-17: 2. rapordan, ayrıca kaydedilmemiş farklar

Web arayüzü (DY-10, DY-13), `rejected_messages` ve `duplicate_events` tabloları (DY-8 U6-2, DY-12), ek uç noktalar
(DY-11, DY-12), güvenlik ekleri (DY-14) ve yük testi (DY-16) zaten kayıtlıdır. Aşağıdakiler eksikti.

| No | 2. raporda | Uygulamada | Gerekçe |
| --- | --- | --- | --- |
| U17-1 | "Tasarımın Sınırlamaları": okunamayan mesajlar loglanıp atlanır, **ayrı bir hatalı mesaj kuyruğu yoktur** | İşleme servisinin reddettikleri `rejected_messages` tablosunda nedeniyle saklanır (Kafka kuyruğu değil, tablo). Veri alım servisinin reddettikleri hâlâ yalnızca loglanır | Kayıp sessiz kalmasın, sayılabilsin |
| U17-2 | "Sistem Mimarisi": **dört** uygulama ve üç altyapı servisi, hepsi Docker Compose ağında (Şekil 4.1) | **Beş** uygulama (web arayüzü eklendi); uygulamalar U11'e kadar bilgisayarda çalışıyor, Compose ağında değil | Arayüz kararı; adım sırası |
| U17-3 | Veri akışı: işleme servisi **mesajı** tek bir veritabanı işleminde yazar (Şekil 4.4) | Her `poll()` grubu (en çok 500 mesaj) tek işlemde yazılır; hata olursa mesaj mesaj ayrıştırılır (DY-8 U6-3) | Mesaj başına COMMIT hedef hız için pahalı |

3. raporda: Şekil 4.1, 4.2 (7 tablo) ve 4.4 güncellenir; "hatalı mesaj kuyruğu yoktur" cümlesi yeni durumla değiştirilir.

## DY-18: Her şey Compose'da (U11)

| No | Karar | Raporda / plan | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U11-1 | Web arayüzü ve simülatör de compose servisi (simülatör istenince) | 2. rapor: dört uygulama; simülatör ayrı | Tek komut; U11b'de tek saat | Bilgisayarda çalıştırmak |
| U11-2 | Yeni CA, ad kısıtına `mosquitto` | U9: yalnızca localhost ve 127.0.0.1 | Kapsayıcılar brokera adla bağlanır | Ağ ad alanı paylaşımı |
| U11-3 | Kapsayıcı bellek sınırları | N6 yalnızca JVM sınırını sayıyor | Toplamın 7,6 GiB altında kalması | Yalnızca JVM sınırı |

N7 notu: "tek komut" bir kereye özgü hazırlığı (`.env`, sertifikalar, CA) içermez; raporda böyle yazılır.

## DY-19: Güvenlik taraması ve girdi doğrulaması (U11c)

**Raporda:** güvenlik doğrulaması T1-T6 senaryolarıdır (Tablo 4.7); otomatik tarama aracı ve girdi biçimi kuralı yazmaz.
Tablo 4.5 hata yanıtlarında `GET` uçları için 400 yoktur.

| No | Karar | Öncesi | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U11c-1 | OWASP ZAP ile otomatik API taraması; ayrı, iç ağlı compose projesinde | Yalnızca elle yazılmış senaryolar | Tasarlanmamış girdileri de denemek | Yalnızca T1-T6; demo yığınını taramak (veriyi değiştirebilir) |
| U11c-2 | `deviceId` alan bütün uçlarda `[A-Za-z0-9_-]{1,64}`; uymayan değer 400 | Boş bayt 500; diğer geçersiz değerler 404 ya da (alarmlarda) boş liste | Bulgu B1; cihaz adı kuralı ortak modülde zaten var | Veritabanı hatalarını topluca 400'e çevirmek (başka hataları gizler) |
| U11c-3 | Kullanıcı adında denetim karakteri yasak; 400 ve deneme sayılır | Boş bayt 500, sayılmıyordu | Aynı bulgunun belirteçsiz yolu | Bean doğrulaması (sayaçtan önce reddeder, deneme sayılmazdı) |

**3. raporda:** güvenlik testlerine ZAP taraması ve "önce / sonra" tablosu; "karşılaşılan sorunlar"a B1 (P25).

## DY-20: Parola uzunluğu sınırı 72 bayt (U11c)

**Raporda:** parola uzunluğu için kural yazmaz; parolalar BCrypt ile saklanır.

| No | Karar | Öncesi | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U11c-4 | Girişte UTF-8 uzunluğu 72 baytı aşan parola 400; deneme sayılır | En çok 100 karakter; BCrypt 72. bayttan sonrasını sessizce yok sayıyordu | Girilen parolanın tamamı denetlensin | `@Size(max = 72)` (karakter bayt değildir); parolayı önce SHA-256 ile özetlemek (mevcut özetler geçersiz olur) |
| U11c-5 | `flyway` servisi açılırken `.env`'deki iki parolanın 72 baytı aşmadığı denetlenir | İlk kurulumda sınır yoktu | V3 uygulanmış bir göçtür, değiştirilemez | SQL ile denetlemek (hata veren ifade parolayla birlikte veritabanı loguna yazılabilir) |

`parola-ayarla.ps1` zaten 12-72 harf ve rakam kabul ediyordu. Web arayüzü 400 yanıtında genel hata yerine "Parola çok
uzun (en fazla 72 bayt)" yazar; parola kutusunun sınırı 100'den 73 karaktere indi (72 olsaydı tarayıcı yapıştırılan uzun
parolayı sessizce geçerli uzunluğa keserdi).

## DY-21: Yük ve ölçeklenebilirlik ölçümü (U11b)

**Raporda:** 2. rapor N1 (yaklaşık 1.000 mesaj/sn) ve N9 (gecikme) der; N9'da sayısal ölçüt yoktur. Yük için k6
yerine simülatör kullanımı DY-16'dadır. Aşağıdakiler ölçümde farklı yapılanlar ya da eklenenlerdir.

| No | Karar | Plan / rapor | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U11b-2 | N9'a sayısal ölçüt: 1000 mesaj/sn'de görünür olma süresi p95 en çok 1 sn, medyan en çok 250 ms, LAG büyümemeli | 2. raporda sayı yok | "Düşük gecikme" ölçülebilsin; dayanak kısa demo koşuları | Sayı koymadan değerleri yazmak |
| U11b-3 | İki gecikme tanımı: işlenme (`received_at - measured_at`) ve görünür olma (`commit - measured_at`); ikincisi için yük projesinde `track_commit_timestamp=on` | Planda COMMIT süresi ölçülmüyordu | Veri satırı ne zaman sorguyla görünür oldu; kod değişmez | Servise COMMIT süresi logu eklemek |
| U11b-4 | Negatif gecikme kuralı **çözümleme aşamasında** uygulandı: 2 koşu geçersiz sayıldı, yeniden ölçülmedi | Plan: negatif görülen koşu geçersiz; koşu sırasında otomatik denetim öngörülmemişti | Betik yalnızca sayıyor; ham satırlar korunur | Koşuyu otomatik tekrarlamak (uzun süre) |
| U11b-5 | LAG yaklaşık 8-10 sn'de bir örneklendi | Plan: 5 sn | Her örnekleme bir Kafka aracı başlatıyor | Tüketici içinden ölçmek |
| U11b-6 | Hız taraması en çok 3000 mesaj/sn'de bırakıldı; doyum görülmedi | Plan: doyuma kadar, en çok 3000 | Süre; hedef 1000 | 3000'in üstünü denemek |
| U11b-7 | Ani çökme `docker kill` ile; Docker bunu elle durdurma sayıp yeniden başlatmadı | Plan: kendiliğinden yeniden başlayıp başlamadığı kaydedilir | `docker kill` tek örneği seçebilir | İçeriden `kill -9` (ayrıca sınanmadı) |

**3. raporda:** performans bölümüne `ozet.md` tablosu, `hiz.png`, `ornek.png`, `dayaniklilik.png` ve N1/N9 karşılaştırma
tablosu; "Sınırlamalar"a tek dizüstü, tek PostgreSQL, tek MQTT istemcisi; "ileride geliştirme"ye U11b-7 cümlesi
(`test-results/u11b-yuk/degerlendirme.md`, bölüm 3).

## DY-22: Panelden eşik yönetimi (U12b)

**Raporda:** 2. rapor, "REST API Tasarımı ve Arayüz Prototipi": "Projede grafik kullanıcı arayüzü bulunmaz; sisteme erişim
arayüzü REST API'dir." Eşik güncelleme yalnızca `PUT /api/thresholds/{sensorType}` ile tasarlanmıştı (Tablo 4.5, UC7).
DY-10 ile eklenen web arayüzü yalnızca **okuyordu**.

| No | Karar | Plan / rapor | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U12b-1 | Web panelinde "Eşikler" sekmesi: `VIEWER` görür, `ADMIN` alt ve üst sınırı onay vererek değiştirir | 2. rapor: eşik güncelleme yalnızca API'den; arayüz salt okunurdu | UC7 belirteç kopyalamadan, kullanıcı gözüyle yapılabilsin; yetki denetimi değişmedi, sunucuda | Yalnız Swagger ile sürdürmek |
| U12b-2 | "Eşik güncellendi" log satırı eski ve yeni değeri yazar; eski değer aynı SQL ifadesinde satır kilitlenerek okunur | Ayrıntı yoktu (sapma değil, ekleme) | Kimin neyi neden neye çevirdiği logdan okunabilsin | Denetim tablosu (yeni göç); ileride geliştirme |
| U12b-3 | `scripts/demo.ps1`: demo simülatörünü tek komutla çalıştırır | Sapma değil (kolaylık) | Sunumda uzun komutu yazmadan, çalışan komutu göstererek | Komutu kontrol listesinden kopyalamak |
| U12b-4 | **Kabul testinde bulunan ve düzeltilen kusur:** geçerli değerlerle "Kaydet"te, onay penceresi açıkken önceki hata mesajı ekranda kalıyordu (görüntü 119). Doğrulama geçince ileti silinir ve pencere bir ekran çiziminden sonra açılır | Kabul ölçütünde yoktu | Kullanıcı, düzelttiği hatanın sürdüğünü sanmasın | Yazmaya başlayınca iletiyi silmek (istenmedi); tarayıcı penceresi yerine sayfa içi onay kutusu (daha çok kod) |

**3. raporda:** ekran görüntüleri bölümüne Eşikler sekmesi; "arayüz yoktur" ifadesi DY-10 ile birlikte düzeltilir; UC7'nin
arayüzden de yapılabildiği yazılır.

## DY-23: Alarm olayları özeti (U12c)

**Raporda:** 2. raporda alarm için yalnızca alarm kayıtları ve `GET /api/alarms` vardır (F8: her eşik dışı okuma bir
alarm). "Olay" kavramı, `GET /api/alarm-events` ucu ve panel sekmesi yoktur.

| No | Karar | Plan / rapor | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| U12c-1 | Yeni uç `GET /api/alarm-events` (VIEWER, ADMIN; `deviceId`, `status`, sayfalı) ve "Alarm olayları" sekmesi | 2. raporda yok (kapsama ek) | Süren tek bir arıza onlarca alarm satırı olur; kullanıcı arıza sayısını ve sürüp sürmediğini görebilsin | Yalnız alarm listesi |
| U12c-2 | Olaylar sorgu anında hesaplanır; tablo, göç ve işleme servisi değişikliği yok (ADR-0015) | — | F8 ve mevcut zincir değişmesin; geç gelen veri kendiliğinden doğru yerine otursun | İşleme servisinin tuttuğu olay tablosu |
| U12c-3 | Olayda en düşük ve en yüksek değer iki ayrı alan | Plan önerisi "en uç değer" (ileti metninden) idi; öğrenci değiştirdi | Metin ayrıştırmak kırılgan | İleti metnindeki sınırdan tek uç değer |
| U12c-5 | Olaylar yalnızca **en son 5000 alarm kaydından** hesaplanır | Planda sınır yoktu; p95 1 sn aşılırsa zaman penceresi önerilecekti | 16,5 milyon okumada sınırsız hesap 51-62 sn sürdü; sınırla en çok 320 ms. Zaman penceresi yoğun veride maliyeti sınırlamaz (öğrencinin kararı) | Zaman penceresi (`from`); sınırsız + sorgu zaman aşımı; olay tablosu |
| U12c-6 | **Kabul testinde bulunan ve düzeltilen kusur:** girdi hatalarında (400) açıklama Türkçe ve alanı söyler (bütün uçlar) | İleti dili ölçütü yoktu; Spring varsayılanı "Validation failure" | Öteki hata iletileriyle tutarlılık; kullanıcı neyi düzelteceğini bilsin | Varsayılan iletiler |
| U12c-4 | `demo.ps1 -Olay` ve `-Temizle` | — (kolaylık) | Rastgele %5 anomali belirgin olay üretmez | Komutları elle yazmak |

**3. raporda:** ekran görüntülerine "Alarm olayları" sekmesi; API uç noktası sayısı ve Tablo 4.5'e göre fark; algoritma
bölümüne gruplama sözde kodu; performans sınırı.


## DY-24: Web arayüzünde ekran uyumu

Talep (öğrenci): %100 yakınlaştırmada (1920x1080, Windows ölçeği %125; tarayıcı genişliği 1536 px) giriş kutusu küçük
kalıyor, panel ortada dar duruyor; elle büyütmek gerekiyor. Ölçümde ayrıca iki kusur bulundu: büyük sayılar karttan
taşıyordu (1024 px'de 3 kart) ve 420 px'de sayfa 69 px yana kayıyordu.

| No | Karar | Önceki hali | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| W-1 | Temel yazı ekran genişliğiyle büyür (18-24 px; `rem` payı sayesinde yakınlaştırma çalışmaya devam eder) | 18 px; 1600 px üstünde 21 px | 1536 px'de yazı 18 px'den 21 px'e | Kullanıcının elle yakınlaştırması; yalnız `vw` (yakınlaştırmayı bozar) |
| W-2 | İçerik üst sınırı `120rem`, giriş kutusu `34rem` | `76rem` ve `26rem` | 1536 px'de panel tam genişlik (kenar 76 px'den 0); giriş kutusu 468'den 716 px | Sınırı tamamen kaldırmak (çok geniş ekranda satır okunmaz) |
| W-3 | Kart sayısının boyutu kartın genişliğine göre (`container-type`); 600 px altında tek sütun | `clamp(2.8rem, 5vw, 4.5rem)` | Sayı karttan taşmaz | `overflow: hidden` (sayı kesilir) |

Yalnızca `web-ui/src/styles.css` değişti; veri, API çağrıları, yetki ve güvenlik davranışı aynı. Dışarıdan yüklenen bir
şey eklenmedi.

Doğrulama: vitest 66/66. Tarayıcıda sahte veriyle 1920, 1536, 1366, 1024, 800 ve 420 px genişliklerde panel ölçüldü:
sayfada yatay kaydırma 0, taşan kart 0; geniş tablolar gerektiğinde yalnız kendi kutusunda kayar. Bedel: 1536x730'da
kaydırmadan görünen alarm satırı 8'den 6'ya indi.

**Görüntüler:** önce 74 (giriş) ve 137 (panel); sonra 140 (panel), %100 yakınlaştırmada. Giriş ekranının yeni görüntüsü daha
sonra, alanlar boşken alınacak. Görünüm öğrenci tarafından uygun bulundu.

**Raporlarda:** teslim edilen raporlardaki arayüz görüntüleri önceki görünümdedir; değiştirilmez. Final raporunda yeni
görünümün görüntüleri kullanılabilir.

## DY-25: Web arayüzünde yeni görsel tema, sol menü ve iki bölmeli giriş ekranı

Talep (öğrenci): turuncu ana renkli, gri-beyaz zeminli, profesyonel bir izleme arayüzü (başka platformların logosu, adı
ya da tasarımı kullanılmadan); sekmeler yerine sol menü; iki bölmeli giriş ekranı; sensör bilgileri ve eşik çizgili çizgi
grafiği.

| No | Karar | Önceki hali | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| T-1 | Turuncu ana renk; kırmızı yalnız alarm ve uyarı, yeşil yalnız "normal"; durum yazıyla da belirtilir | Mavi vurgu | Talep; renk tek ipucu olmasın | Koyu tema (projeksiyonda okunurluk riski) |
| T-2 | Sekmeler sol menüye taşındı; bölüm adları, rol kuralları ve açılış bölümü aynı | Yatay sekmeler | Tablolar için dikey yer açılır; demo akışı korunur | Üst menü |
| T-3 | Alçak kartlar (artış bilgisi sayının yanında), sık tablo satırları; uzun metinli "Reddedilenler" satıra sarar | 1536x730'da 6 satır | Aynı ekranda 9-11 satır | Kartları gizlemek (demo adımları kartlara bakıyor) |
| T-4 | Giriş ekranı: solda proje adı ve üç özellik, sağda aynı form; görsel ya da logo yok | Ortada tek kutu | Talep | Tek bölme |

Arka uç (API, veritabanı), nginx ve güvenlik başlıkları (CSP) değişmedi; dışarıdan yüklenen bir şey eklenmedi. Yetki
davranışı aynı: Reddedilenler yalnız yöneticide, eşiği yalnız yönetici değiştirir (sunucuda denetlenir).

Doğrulama: vitest 72/72 (6'sı yeni: giriş bölmeleri, menü adları ve rol farkı), tip denetimi temiz. Sahte veriyle
tarayıcıda 1536, 1366, 1024, 800 ve 420 px genişliklerde sayfada yatay kaydırma 0, taşan kart 0.

İkinci aşama ve ilk denemeden sonraki düzeltmeler:

| No | Karar | Önceki hali | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| T-5 | Artış bilgisi sayının altında, kartlar eşit yükseklikte; menü adları tek satır, küçük satır içi SVG simgeler; rol renkli etiket (yazıyla birlikte); izleyiciye Eşikler'de "yalnızca görüntüleyebilirsiniz" notu | Bilgi sayının yanında iki satır; iki ad bölünüyor; rol düz yazı | Öğrencinin ilk deneme geri bildirimi; yetki denetimi değişmedi | Simge kütüphanesi (ek bağımlılık) |
| T-6 | "Sensörler" bölümü: toplam ve türe göre sayı, her sensörün son değeri ve "2 dk önce" biçiminde yaşı, AKTİF alarm olayı olan satır kırmızı ve "Alarm" yazılı | Yoktu | Hangi sensörün sorunlu olduğu tek bakışta görülsün | Çevrimiçi/çevrimdışı durumu: simülatör yalnız demoda çalıştığı için yanıltıcı olurdu |
| T-7 | Kütüphanesiz SVG çizgi grafiği: son 50 okuma, alt ve üst eşik kesik kırmızı çizgi, eşik dışı noktalar kırmızı | Yoktu | İnternet ve paket bağımlılığı yok, içerik güvenlik politikası değişmiyor | Chart.js (pakete yaklaşık yüzlerce KB ekler) |
| T-8 | Yatay eksen zaman ölçekli değil, okumalar eşit aralıkla | — | Demo verisinde günlerce boşluk var; zaman ölçeği çizgiyi sıkıştırırdı. Grafikte yalnız ilk ve son okumanın zamanı yazılı | Zaman ölçeği ve boşlukta çizgiyi kesme |
| T-9 | Mevcut uçlar kullanıldı; sensör başına bir "son değer" isteği, yalnız bölüm açıkken | — | Arka uca dokunmama şartı | Tek toplu uç (arka uç değişikliği) |

Sınır: istek sayısı sensör sayısıyla artar (10 sensörde her yenilemede sayaç isteğiyle birlikte 15 istek);
sensör sayısı yüzlere çıkarsa toplu bir uç gerekir.

Doğrulama (ikinci aşama): vitest 85/85, tip denetimi temiz. Sahte veriyle tarayıcıda 1536x730'da 10 sensör ve grafik
tek ekranda; 1536, 1366, 1024 ve 420 px'te sayfada yatay kaydırma yok; konsolda hata yok. Gerçek veriyle ve
`demo.ps1 -Sunum` ile bu arayüzde henüz prova yapılmadı.


Önizleme geri bildirimiyle üç düzeltme:

| No | Karar | Önceki hali | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| T-10 | "Engellenen mükerrer" kartının açıklaması "cihazın tekrar gönderdiği kopyalar"; yeniden okuma ve bilinmiyor sayıları yalnız "Engellenen mükerrerler" bölümünde (Neden süzgeci) | Açıklamada üç sayı yan yana | Büyük sayı yalnız tekrar gönderimdir (API: `blockedDuplicates`); diğerleri toplamla karışıyordu | Kartta toplam göstermek (farklı nedenleri tek sayıda birleştirirdi) |
| T-11 | Grafiğin altında yalnız okuma sayısı, zaman aralığı ve eşik dışı sayısı; eksenin zaman ölçekli olmadığı cümlesi kaldırıldı (karar T-8 aynen geçerli) | Açıklayıcı ikinci cümle | Öğrenci isteği; sade görünüm | Cümleyi ipucu (title) olarak tutmak |
| T-12 | Eşik etiketleri hep çizim alanının içinde: altta yer yoksa çizginin üstüne, iki etiket yakınsa yan yana; uzun sayılarda sol boşluk genişler | Alt etiket zaman yazısına biniyor, üst etiket kenardan kırpılıyordu | Ölçüm: 3000 rastgele eşik/veri durumunun 478'inde çakışma ya da kırpılma, düzeltmeden sonra 0 | Etiketleri grafiğin üstünde açıklama satırı yapmak |

Doğrulama: vitest 93/93 (eşik yerleşimi için 8 yeni durum), tip denetimi temiz; tarayıcıda yazı kutuları ölçülerek 11 uç
durumda ve 3000 rastgele durumda çakışma ve kırpılma yok.

Gerçek veriyle ilk denemeden sonraki değişiklikler:

| No | Karar | Önceki hali | Gerekçe | Alternatif |
| --- | --- | --- | --- | --- |
| T-13 | `demo.ps1` terminale tam adres yazmaz: "PUT /api/thresholds/TEMPERATURE (izleyici)" | Tıklanabilir adres | Tıklayınca tarayıcı belirteçsiz gidip 401 gösteriyordu | Adresi metin olarak tırnak içinde yazmak (terminal yine bağlantı yapardı) |
| T-14 | Menü genişliği en uzun ada göre; seçili öğe kalınlaşmıyor | Sabit genişlik; seçili "Son kaydedilen okumalar" kesiliyordu | Yazı tipi ve yakınlaştırma farkından bağımsız | Menüyü sabit daha geniş yapmak |
| T-15 | "Son kaydedilen okumalar": en son 200 kayıt, tarayıcıda 20'şer sayfa. Sensörler: grafikteki okumalar 50'şer sayfa (sunucuda) | Son 20; grafik yalnız son 50 | `/api/readings` sayfa parametresi sunmuyor, en çok 200 veriyor; cihaz okuma ucu sayfalıyor | Uca sayfalama eklemek (arka uç değişikliği) |
| T-16 | Başlıkta zil ve aktif alarm olayı sayısı; yeni olayda 5 saniyelik uyarı. Mevcut alarm olayı ucu 3 saniyede bir sorulur | Yoktu | Alarm hangi bölümdeyken olursa olsun görülsün | Sunucudan itme (WebSocket/SSE): arka uç değişikliği |
| T-17 | Grafikte kırmızı nokta ve "Eşik dışı" sayısı alarm kayıtlarına göre; kesik çizgi güncel eşik | Güncel eşikle yeniden hesaplanıyordu | Eşik değişince eski ölçümler "eşik dışı" görünürdü; sistemde karar ölçüm işlenirken verilir (ADR-0015) | Okuma yanıtına alarm bilgisi eklemek (arka uç değişikliği) |
| T-18 | Demoya "eşik değişikliğinin etkisi" adımı (30, sonra 50); simülatör sabit `--seed=67` ile; betik eşiği okuyup doğrular, değiştirmez | Adım yoktu | Normal sıcaklık 15-35 arasında; rastgele değerlerle hiçbir sensörün alarmda kalmama olasılığı yaklaşık üçte birdi | Eşiği daha düşük seçmek (yine rastgele sonuç) |

Sınır: zil iki sorgu (3 saniye) arasında başlayıp kapanan olayı göstermez; sayı son 5.000 alarm kaydından hesaplanan
olaylardandır.

Doğrulama: vitest 100/100, tip denetimi temiz. `seed=67` gerçek simülatör sınıfıyla denendi: sensor-004 34,92 ve
sensor-010 32,94 ile biter, sensor-001 ve sensor-007 30'un altında. `demo.ps1 -Yetki` 403 döndü; eşik denetimi 50'yi
okudu. Sahte veriyle 420-1920 px'te menü kesilmiyor, konsolda hata yok. 7. adım gerçek sistemde baştan sona henüz
denenmedi.
