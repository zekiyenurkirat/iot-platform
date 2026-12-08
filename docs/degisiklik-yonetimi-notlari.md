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
Proje belgesi `CLAUDE.md` 21. satırda da "Spring Boot 3" yazıyor (rapor değil, güncellenmesi öğrencinin kararına bağlı).

## DY-2: JUnit 5 yerine JUnit 6.0.3 (Spring Boot 4.1 yönetiyor)

Spring Boot 4.1.3'ün BOM'u JUnit Jupiter 6.0.3'ü getiriyor. Test yazma biçimi aynı (`org.junit.jupiter.api`);
yalnızca sürüm numarası değişti.

| Yer | Metin |
| --- | --- |
| 1. rapor, `rapor1.py` 243. satır (Tablo 3.2) | "JUnit 5, Mockito, Testcontainers" |
| 1. rapor, `rapor1.py` 348. satır (Bölüm 4.3) | "birim testleri (JUnit 5, Mockito)" |
| `CLAUDE.md` 27. satır | "Test: JUnit 5, Mockito, Testcontainers" |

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
