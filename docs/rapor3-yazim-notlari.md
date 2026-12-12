# 3. ara rapor yazım notları

Bu dosya, 3. ara rapor yazılırken dikkat edilecek noktaları toplar. 1. ve 2. rapor SABİS'e yüklendiği için **değiştirilmez**;
düzeltmeler 3. raporun güncel metin ve şekillerinde yapılır. Raporlara yalnızca gerçekten yapılmış ve kanıtı olan şeyler yazılır.

## Rapor planı (yalnızca yönergeye göre)

**Durum:** metin bu plana göre yazıldı (`docs/raporlar/rapor3.py`, çıktı docx ve PDF). Gövde 22 sayfa; aşağıdaki
sayfa tahminleri planlama aşamasına aittir.

Yapı kaynağı: `docs/referans/Tasarim_ara_raporlar (1).docx`, "3. Ara Rapor: Uygulama ve Geliştirme". Bölüm ve alt başlık
adları yönergedeki maddelerdir; sona yalnızca "Kaynaklar" eklenir (öğrencinin kararı). Geçen yılın final raporlarına
(`BSM401_Tasarim_*.pdf`) 3. rapor için bakılmaz. Aşağıdaki plan, bu dosyadaki daha eski adım notlarındaki "3. rapora şu
şekil/tablo girer" önerileriyle çelişirse **plan geçerlidir**.

**Uzunluk:** gövde (kapak, içindekiler ve kaynaklar hariç) **15-20 sayfa**; 2. raporun gövdesi aynı ölçüyle 17 sayfaydı.
Yönergede sayfa sınırı yoktur. Kısaltmak için içerik çıkarılmaz; aynı bilgi iki yerde anlatılmaz, dolgu eklenmez. Bölüm
sayfaları tahmindir (toplam yaklaşık 18,5).

**Kapsam:** yük testi (U11b) ve kabul testlerinin (U12, U12b-UC7, U12c) **ayrıntılı sonuçları 4. rapora** kalır; 3.
raporda kısa özet ve "ayrıntısı 4. raporda verilecektir" notu vardır. Eşik paneli (U12b) ve alarm olayları (U12c) uygulama,
ekran görüntüsü ve algoritma olarak **ayrıntılı** anlatılır.

**Biçim:** BSM401 şablonu; diyagramlar PlantUML; raporda tarih yazılmaz.

### Kapak sayfası

1. ve 2. raporun kapağıyla aynı düzen: T.C., üniversite, fakülte, ders adı, proje adı, "B231210388 - Zekiye Nur KIRAT",
bölüm, danışman, "3. ARA RAPOR: UYGULAMA VE GELİŞTİRME", "2026-2027 Güz Dönemi". Teslim tarihi yoktur.

### BÖLÜM 1. GİRİŞ (yaklaşık 0,75 sayfa)

Yönerge maddesi: "Bir önceki ara rapordan sonra gerçekleşen ilerlemelerin özeti".

- İki kısa paragraf: tasarımdan çalışan sisteme; ana iddianın (mükerrer kayıt oluşmaması) nasıl sınandığı.
- Tablo: adım, yapılan iş, Git etiketi (v0.1 ... v0.13; kaynak `CHANGELOG.md`).

### BÖLÜM 2. PROJENİN GERÇEKLEŞTİRİLEN KISMI (yaklaşık 7,5 sayfa)

#### 2.1. Geliştirme Ortamının Kurulumu ve Yapılandırılması (1,5 sayfa)

- Gerekli araçlar ve sürümleri (Java 21, Maven sarmalayıcısı, Docker Desktop, Node).
- Kurulum adımları sırayla: depo, `.env` (yalnızca anahtar adları, değer yok), `scripts/generate-certs.ps1`, CA'nın güven
  deposuna eklenmesi, `docker compose up -d`, `scripts/demo.ps1`.
- Yapılandırma: servis başına bellek sınırı, portların yalnızca `127.0.0.1`'e bağlanması, veritabanı rolleri.
- Git kullanımı: her adım ayrı dal, anlamlı commit, `--no-ff` merge, etiket.
- Şekiller: `90-u11-ps.png`, [YAPILACAK: görüntü 135, `git log --graph` + `git tag`].

#### 2.2. Kod Yapısı (1,5 sayfa)

- Klasör/modül tablosu: `common`, `test-support`, `simulator`, `ingestion-service`, `processing-service`, `query-api`,
  `web-ui`, `db`, `scripts`, `load-tests`, `docs`; her biri için görev, dil ve çatı. Yalnızca `query-api` Spring Boot
  uygulamasıdır.
- `query-api` paketleri (`auth`, `device`, `reading`, `alarm`, `alarmevent`, `threshold`, `duplicate`, `rejected`, `stats`,
  `web`, `config`) ve `web-ui` klasörleri (`api`, `auth`, `views`, `ui`, `refresh`).
- Uç nokta tablosu: 12 uç, rolü ve 2. rapordaki Tablo 4.5'e göre durumu.
- Şekil: [YAPILACAK: güncel mimari diyagramı].

#### 2.3. Algoritma ve Yöntem Açıklamaları (3,5 sayfa)

Her algoritma için: kısa amaç, numaralı sözde kod, "neden böyle" (alternatifiyle).

- **Algoritma 1, veri alım:** MQTT mesajı, doğrulama, Kafka'ya `deviceId` anahtarıyla yazma, MQTT onayı yalnızca Kafka
  onayından sonra (ADR-0006).
- **Algoritma 2, işleme ve mükerrer önleme:** toplu işlem, cihaz kaydı, `INSERT ... ON CONFLICT (event_id) DO NOTHING`,
  eşik ve alarm yalnızca yeni satırda, mükerrer kaydı, offset COMMIT'ten sonra; hata dalları (ADR-0007, ADR-0009).
- **Algoritma 3, giriş ve yetkilendirme:** BCrypt, sahte özetle süre eşitleme, deneme sınırı, JWT ve rol denetimi.
- **Algoritma 4, eşik güncelleme (U12b):** arayüz doğrulaması (sayı, `min < max`), onay, sunucuda rol ve değer denetimi,
  eski değerin `FOR UPDATE` ile kilitlenerek okunup loglanması, panelin yazılmakta olan kutuyu ezmemesi, yeni eşiğin
  sonraki okumalara uygulanması (ADR-0010 eki, DY-22).
- **Algoritma 5, alarm olayları (U12c):** tanım, alarm satırlarından yürüyen gruplama adımları, AKTİF/TEMİZLENDİ, geç
  gelen okuma, küçük bir örnek zaman çizgisi tablosu, en son 5000 alarm sınırı ve nedeni (ADR-0015, DY-23).
  Ayrıntılı performans ölçümü 4. raporda.
- Şekiller: [YAPILACAK: güncellenmiş ER diyagramı, 7 tablo], [YAPILACAK: güncellenmiş işleme akış diyagramı].

#### 2.4. Kullanılan Teknolojiler Hakkında Açıklayıcı Bilgiler (1 sayfa)

- Tablo: teknoloji, sürüm, projedeki görevi, neden seçildiği ve alternatifi (sürümler `pom.xml`, `docker-compose.yml`,
  `web-ui/package.json` dosyalarından alınır).

### BÖLÜM 3. GERÇEKLEŞTİRİLEN ÇALIŞMALARIN EKRAN GÖRÜNTÜLERİ (yaklaşık 4 sayfa)

Yönerge maddesi: "Arayüzler ve fonksiyonların ekran görüntüleri (ekran görüntüleri ve açıklamaları ile)". Her görüntüye
ne gösterdiğini anlatan 2-4 cümle.

| Konu | Görüntü |
| --- | --- |
| Panel: sayaçlar ve alarmlar | `115-u12-alarm-demo-panel.png` |
| Panel: engellenen mükerrerler sekmesi | [YAPILACAK: görüntü 136, güncel görünümle] |
| Eşik paneli: yönetici görünümü | `117-u12b-uc7-admin-esikler.png` |
| Eşik paneli: girdi doğrulaması | `118-u12b-uc7-dogrulama-hatasi.png` |
| Eşik paneli: onay penceresi | `119-u12b-uc7-onay-10-55.png` |
| Eşik değişikliğinin logu (eski → yeni) | `123-u12b-uc7-log.png` |
| Alarm olayı üretme (simülatör) | `126-u12c-demo-olay.png` |
| Alarm olayları: AKTİF | `127-u12c-aktif-10.png` |
| Alarm olayları: TEMİZLENDİ | `130b-u12c-temizlendi-366.png` |
| Sorgulama API'si (Swagger, HTTPS) | `72-u9-swagger-https.png` |
| Türkçe girdi hatası yanıtı | `133b-u12c-swagger-400-duzeltmeden-sonra.png` |

Bunlar özellik görüntüleridir; kabul testinin adım adım sonuçları 4. rapordadır. Görüntülerdeki tarih ve saatler veri
olarak kalır; metinde tarih yazılmaz.

### BÖLÜM 4. TEST SENARYOLARI VE TEST SONUÇLARI (ÖN TESTLER) (yaklaşık 2 sayfa)

Yönerge maddesi: "Sistem bileşenlerinin doğruluğunu gösteren temel test sonuçları".

- Test yöntemi: birim, entegrasyon (Testcontainers), çalışan sisteme karşı betikler.
- Otomatik testler tablosu: `mvn test` 515 (common 99, simulator 108, ingestion-service 69, processing-service 92,
  query-api 147), arayüz testleri 66, atlanan 0. Şekil: [YAPILACAK: görüntü 134, güncel `mvn test`;
  `88-u10-mvn-test.png` 463 gösterdiği için kullanılmaz].
- Ön testler tablosu (U7): kayıpsızlık, mükerrer, baştan okuma, gecikmeli ve eşzamanlı mükerrer (yukarıdaki "U7 sonuçları").
- Güvenlik (özet): U9 42/42; ZAP (U11c ve U12c yinelemesi): yeni uçta bulgu yok, giriş ucundaki uyarı yanlış alarm.
- Yük testi (özet, U11b): 1000 mesaj/sn'de kayıp 0, çift 0, görünür olma süresi p95 15 ms. **Ayrıntısı 4. raporda.**
- Kabul testi (özet, U12): UC3-UC7 yedi senaryo beklenen sonucu verdi; eşik paneli ve alarm olayları da kabul
  testinden geçti. **Ayrıntısı 4. raporda.**

### BÖLÜM 5. KARŞILAŞILAN PROBLEMLER VE ÇÖZÜM ÖNERİLERİ (yaklaşık 1,25 sayfa)

Yönerge maddesi: "Çalışma sırasında karşılaşılan zorluklar, çözümleri ve gelecek planlaması".

- Tablo (sorun, nasıl bulundu, çözüm): P8, P10, P11, P25 (boş bayt), P26 (BCrypt 72 bayt), P27 (negatif gecikme); onay
  penceresinde kalan uyarı (DY-22), alarm olayları sorgusunun büyük veride 51-62 sn sürmesi (ADR-0015), İngilizce 400
  iletisi (`u12c-alarm-olaylari/kabul-sonuc.md`).
- Gelecek planlaması: cihaz başına kimlik (en önemli açık), alarm yaşam döngüsü, kalıcı denetim kaydı, artımlı olay
  özeti.

### BÖLÜM 6. MÜHENDİSLİK STANDARTLARI (yaklaşık 0,75 sayfa)

- Tablo: standart, projede nerede uygulandığı, atıf. Adaylar: MQTT 3.1.1 (ISO/IEC 20922), TLS, HTTPS, JWT (RFC 7519,
  RFC 8725), Bearer (RFC 6750), problem+json (RFC 9457), OpenAPI 3, ISO 8601 ve UTC, UTF-8, BCrypt, OWASP API Security
  Top 10, UML, Conventional Commits.
- `docs/kaynaklar.md`'de doğrulanmış olanlar: MQTT, JWT, Bearer, OWASP, UML. [YAPILACAK: ötekilerin bağlantıları açılıp
  doğrulanacak; TLS sürümü kurulumdan kontrol edilecek.]

### BÖLÜM 7. DEĞİŞİKLİK YÖNETİMİ (yaklaşık 1,25 sayfa)

Yönerge maddesi: "Projeye Değişiklik Yönetiminin **nasıl uygulanacağı** ile ilgili bilgiler". Önce süreç, sonra örnekler.

- Süreç: değişiklik isteği → etki ve alternatifler → öğrenci onayı → karar kaydı (ADR / DY) → ayrı dal → test → merge,
  etiket, `CHANGELOG.md`; 1. ve 2. rapor değiştirilmez, fark sonraki raporda yazılır.
- Uygulanan değişiklikler tablosu (ne, neden, etkisi): Spring Boot 4.1.3 (DY-1), tablo sayısı 5'ten 7'ye (DY-12), web
  arayüzü ve panelden eşik yönetimi (DY-10, DY-22), alarm olayları (DY-23), TLS ve veritabanı rolleri (DY-14), k6 yerine
  simülatör (DY-16).
- **Örnek (iş-zaman çizelgesi değişikliği):** web arayüzü ayrı iş paketi açılmadan İP6'ya katıldı; İP6 "Sorgulama
  API'si, JWT ve web arayüzü" oldu. Aynı revizyonda yinelenen İP10 numarası düzeltildi (İP11).

### BÖLÜM 8. GÜNCELLENMİŞ PROJE PLANI (yaklaşık 1 sayfa)

Yönerge maddesi: "Sonraki döneme ait faaliyetlerin planlanması ve zaman çizelgesi revizyonu".

- Gantt: İP1-İP11, "Aşama" ile; İP6'nın yeni adı (aşağıdaki "Gantt şeması: İP numaraları" notu).
- Sonraki faaliyetler tablosu: 4. ara rapor (yük, güvenlik ve kabul testi ayrıntıları, hedeflere ulaşma), final raporu
  (ticarileşme planı burada), savunma.

### KAYNAKLAR (gövde sayfa sayısına girmez)

2. rapordaki biçim: numarasız "KAYNAKLAR" başlığı; metindeki ilk atıf sırasıyla `[n]`; "Yazar, "başlık," yayıncı, yıl.
[Çevrimiçi]. bağlantı"; erişim tarihi yazılmaz. Yalnızca `docs/kaynaklar.md`'deki (ya da aynı yöntemle doğrulanıp oraya
eklenen) kaynaklar girer.

## Gantt şeması: İP numaraları

- **Sorun:** 1. ve 2. raporun Gantt şemasında `İP10` numarası **iki satırda** geçiyor: `İP10 Ara raporlar (1-4)` ve
  `İP10 Final raporu ve savunma` (`docs/raporlar/rapor1.py` 310–311. satırlar, `docs/raporlar/rapor2.py` 485–486. satırlar).
  1. raporun metni de çalışmanın "on iş paketine" ayrıldığını söylüyor (`rapor1.py` 292. satır).
- **3. raporda yapılacak:** Güncel Gantt'ta final satırı `İP11 Final raporu ve savunma` olur ve iş paketi sayısı **11** yazılır
  (`İP10 Ara raporlar (1-4)` kalır). Tablodaki paketler: İP1 Altyapı kurulumu, İP2 Analiz ve tasarım, İP3 Sensör simülatörü,
  İP4 Veri alım servisi, İP5 İşleme servisi ve veritabanı, İP6 Sorgulama API'si, JWT ve web arayüzü, İP7 Birim/entegrasyon testleri,
  İP8 Güvenlik testleri, İP9 Yük testi, İP10 Ara raporlar (1-4), İP11 Final raporu ve savunma.
- **Değişiklik Yönetimi'ne de girer:** 1. ve 2. rapordaki numaralandırma hatası, 3. raporda düzeltildi.
- **İP6'nın adı değişti (öğrencinin kararı):** web arayüzü bu pakete katıldı (DY-10); paket sayısı 11 kalır.
- Gantt şemasında takvim tarihi yazılmaz, "Aşama" kullanılır (rapor kuralı).

## U5 kanıtları: raporda belirtilecek koşullar

- **Kafka teslim süresi:** Kanıt çalıştırmalarında servis `KAFKA_DELIVERY_TIMEOUT_MS=15000` ile çalıştırıldı (ekran görüntülerinde
  servisin başlangıç satırında `kafka teslim süresi=15000 ms` yazıyor). **Varsayılan değer 120000 ms'dir.** Kısa değer, Kafka
  kapalıyken bağlantı yenilemenin (Kademe 2) hızlı görülebilmesi içindi.
- **Başlangıç sayısı:** `sensor.readings` kanıtlardan önce **200** benzersiz `eventId` içeriyordu (önceki deneme çalıştırmalarından);
  beklenen ve görülen sayılar: K-A 250, K-B 250 (değişmedi), K-C 350, K-E 360, K-F 375. Rapor, mutlak sayıdan çok "başlangıca göre
  artış"ı vurgulamalı (50, 0, 100, 10, 15).
- **Portlar:** Bu makinede MQTT 1884, PostgreSQL 5435 (başka bir proje 1883 ve 5433'ü tuttu; DY-7, P10). Görüntülerde
  `tcp://localhost:1884` görünmesi bu yüzdendir.
- **Servis çalışma ortamı:** `scripts\run-ingestion.ps1` (gerçek `java.exe`, `-Xmx256m`).

## Görüntü açıklamalarında yazılacak ve yazılmayacak şeyler

- `kafka-eventid-say.ps1` çıktısındaki konsol tüketicisi `--timeout-ms` süresince yeni mesaj gelmeyince normal biçimde kapanır;
  bu bir hata değildir (betik bu satırı göstermez, doğrudan `kafka-console-consumer` çalıştırılırsa `TimeoutException` yazar).
- K-E görüntüsündeki `NetworkClient ... Connection to node -1 ... could not be established` satırları **beklenen** uyarılardır
  (Kafka bilerek durduruldu); asıl kanıt, bağlantının yenilenmesi (`Bağlantı yenileniyor`, `nesil 2`) ve `kafka_hatası=1`,
  `bekleyen=1` ile onayın verilmemesidir, ardından sayının 360'a çıkması.
- `docker compose ps -a` görüntüsünde `iot-mosquitto` ve `iot-postgres` portları `0.0.0.0:<port>->...` biçiminde görünmeli
  (yalnızca `1883/tcp` gibi bir gösterim, portun yayımlanamadığı anlamına gelir; P10).
- "Idempotent producer mükerrer sorununu çözer" **yazılmaz**: yalnızca aynı producer oturumundaki yeniden denemeleri tekilleştirir
  (ADR-0006).
- "Servis verimi X msg/sn" **yazılmaz**: hız ölçülmedi, yük testinde ölçülecek.

## U5 görüntü dosyaları (docs/screenshots)

| Kanıt | Görüntü | Gösterdiği |
| --- | --- | --- |
| Önkoşul | `24-u5-g0-docker-compose-ps-portlar.png` | `iot-mosquitto` 1884, `iot-postgres` 5435, `iot-flyway` `Exited (0)` |
| K-A | `25-u5-ka-simulator-ve-kafka-sayim-250.png` | simülatör 50 mesaj, `.env`'den port 1884, Kafka'da benzersiz 250 (örnek satırlarda `sensor-003\|{json}`: anahtar `deviceId`) |
| K-A | `26-u5-ka-servis-sayaclari.png` | servis başlangıcı, `alınan=50 kafkaya_yazılan=50 bekleyen=0 gönderilen_onay=50` |
| K-B | `27-u5-kb-reddedildi-loglari.png` | dört `REDDEDİLDİ` logu, her biri beklenen nedenle; `alınan=54 kafkaya_yazılan=50 reddedilen=4` |
| K-B | `28-u5-kb-gecersiz-gonder-ve-kafka-sayim-250.png` | geçersiz mesajlar gönderildi, Kafka sayısı 250'de kaldı |
| K-B | `29-u5-kb-kapanis-ozeti.png` | Ctrl+C sonrası özet: alınan 54, yazılan 50, reddedilen 4, `TEMİZ KAPANIŞ` |
| K-B | `30-u5-kb-yeniden-acilis-reddedilen-yok.png` | servis yeniden açılınca `alınan=0 reddedilen=0` (reddedilen mesajlar onaylandığı için yeniden gelmedi) |
| K-C | `31-u5-kc-servis-yeniden-acilis-100.png` | servis kapalıyken gelen mesajlar: `alınan=100 kafkaya_yazılan=100 reddedilen=0` |
| K-C | `32-u5-kc-kafka-sayim-350.png` | Kafka'da benzersiz 350 |
| K-E | `33-u5-ke-kafka-kapali-servis-logu.png` | Kafka kapalıyken `Bağlantı yenileniyor`, `kafka_hatası=1 bekleyen=1`, onay verilmedi, bağlantı yenilendi (nesil 2) |
| K-E | `34-u5-ke-kafka-sayim-360.png` | Kafka geri gelince benzersiz 360, mükerrer 0 |
| K-F | `35-u5-kf-servis-yeniden-acilis-15.png` | broker yeniden başlatıldıktan sonra servis: `alınan=15 kafkaya_yazılan=15` |
| K-F | `36-u5-kf-kafka-sayim-375.png` | Kafka'da benzersiz 375 |
| U5 adım planı kanıtı | `37-u5-kcc-ham-kafka-console-consumer.png` | ham `kafka-console-consumer` (`--max-messages 5`, `print.key=true`): anahtar `sensor-003`, JSON değer, `Processed a total of 5 messages` |

## Eksik kanıtlar (raporda iddia edilmez ya da tamamlanır)

- **K-E, K-F:** `docker compose stop kafka`, `docker compose start kafka` ve `docker compose restart mosquitto` komutlarının
  kendi çıktıları ve bu aşamalardaki simülatör çalıştırmaları ekran görüntüsü olarak yok; olaylar yalnızca servis loglarından
  ve sayılardan çıkarılıyor. [YAPILACAK: istenirse bu komutların görüntüsü eklenir.]
- **33 numaralı görüntü** üstten kırpık: `Kafka yazımı başarısız, mesaj ONAYLANMADI` satırı görünmüyor, yalnızca ardından gelen
  `Bağlantı yenileniyor` görünüyor. Bu satırın görüntüsü **bulunamadı**; kanıt olarak sayaçlar kullanılır (`kafka_hatası=1`,
  `bekleyen=1`, `gönderilen_onay=100`: onay verilmedi) ve `Bağlantı yenileniyor`. Satırın kendisi yalnızca geliştirme sırasındaki
  duman denemesinde görüldü (ADR-0006, S5); raporda bu satır alıntılanmaz, öğrencinin kanıtına dayanılır.
- **Adım planındaki "kafka-console-consumer çıktısı":** tamamlandı, doğrudan komutun çıktısı `37-...` olarak eklendi.
- **Birim testle korunmayan kurallar:** `setManualAcks(true)`, abonelik QoS 1 ve yenileme isteğinin nesil kontrolü (ADR-0006,
  `docs/test-results/06-ingestion-mutasyon-denemeleri.md` M21-M23). Duman testleri ve K-C, K-E kanıtları bunları gösterir; otomatik
  test U10'da (Testcontainers) yazılacak.

## U6 (işleme servisi): 3. raporda anlatılacaklar ve dikkat edilecekler

- **Algoritma (sözde kod):** `docs/adr/0007-isleme-servisi.md` tablosundan çıkarılır: poll → toplu işlem (tek veritabanı işlemi) →
  her kayıt için *bozuk mu → cihaz → INSERT ... ON CONFLICT DO NOTHING RETURNING id → yeni satırsa eşik/alarm* → COMMIT → `commitSync`.
  Hata dalları: geçici (bekle, aynı grubu yeniden dene), kayda özgü (kayıt kayıt ayrıştır, `rejected_messages`), kurtarılamaz (dur).
- **Diyagramlar (PlantUML):** (1) dizi diyagramı: tüketici, veritabanı işlemi, offset kaydı sırası ve çökme noktaları; (2) ER diyagramı **6 tablo**
  ile güncellenir (2. raporda 5 idi; DY-8 U6-2). [YAPILACAK: ER diyagramı ve dizi diyagramı üretilecek.]
- **Değişiklik Yönetimi bölümüne:** DY-8 (U6-1 ... U6-12). Özellikle U6-1: 1. raporda "Java 21, Spring Boot 3, Maven — tüm servisler" yazıyordu
  (DY-1: sürüm de 4.1.3 oldu); gerçekte yalnızca sorgulama API'si Spring Boot **uygulamasıdır**; diğer üç servis sade Java'dır, Spring Boot onlarda
  yalnızca bağımlılık yönetimi ve jar paketleme için kullanılıyor.
- **Mühendislik Standartları bölümüne uygun maddeler:** aynı mesajın birden çok kez işlenmesine karşı idempotent işleme (UNIQUE kısıt),
  Kafka'da "en az bir kez" teslim ve offset yönetimi, zamanın UTC ve ISO-8601 tutulması, parolanın ortam değişkeniyle verilmesi.
- **Karşılaşılan sorunlar bölümüne:** P8 ek notu (aynı Windows `Selector` sorunu tüketicide de çıktı), P11 (NUL karakteri doğrulamadan geçti,
  veritabanı reddetti, işleme servisi ayrıştırıp `rejected_messages`'a yazdı; sonra doğrulayıcı düzeltildi ve 7 mutasyonla denendi, biri ilk turda
  testin zayıflığını ortaya çıkardı), mutasyon denemelerinde ilk sürümdeki bir test kurgusu hatası
  (iki kayıt ayrı poll'larda eklenince ikincisi beklerken tüketilmedi: test düzeltildi, üretim kodu değil).
- **Test bölümüne:** birim test sayıları (common 99, simulator 105, ingestion-service 63, processing-service 64; toplam 331); mutasyon tablosu
  (`docs/test-results/07-isleme-mutasyon-denemeleri.md`); duman denemeleri (`08-isleme-duman-denemeleri.md`) **geliştirme sırasında yapılmıştır**,
  nihai kanıt öğrencinin gerçek tablolarla alacağı çıktılardır.
- **Gecikme (N9):** `received_at − measured_at` ölçümü ancak simülatör ve işleme servisi **aynı anda** çalışırken anlamlıdır; birikmiş
  mesajlar sonradan okunursa fark büyük çıkar (hata değildir). 4. raporda ölçüm yöntemi: simülatörü ve servisi birlikte çalıştırıp `received_at − measured_at`
  dağılımını (ortanca, yüzdelikler) almak. Zaman INSERT'ten hemen önce alınır; satır grubun COMMIT'inden sonra görünür (birkaç yüz ms'ye kadar).
- **Raporda iddia edilmeyecekler:** saniyede 1000 mesaj (ölçülmedi); "kayıp yok" cümlesinin
  kanıtı satır sayısı eşitliğidir (sayaçlar değil).
- **Kanıtlar tamam (E0-E8):** aşağıdaki görüntü tablosu ve `docs/test-results/u6-loglar/` altındaki üç `sonuc.txt` (ham loglar depoda değil).
  Başlangıçtaki planda E1 "ilk açılışta 375 mesaj" idi; grubun kayıtlı offset'i oluştuğu için tekrarlanamadı, E1 yeni 50 mesajla uçtan uca akışı gösterir.

### U6 görüntü dosyaları (docs/screenshots)

E0-E7 testleri **otomatik betikle** (`scripts/u6-kanit-testleri.ps1`) yapıldı; E8 elle yapıldı. Raporda böyle yazılacak.

| Kanıt | Görüntü | Gösterdiği (görüntüdeki sayılar) |
| --- | --- | --- |
| Ön kontrol, E0, E1 | `38-u6-on-kontrol-e0-e1.png` | V4 uygulanmış, 331 test 0 hata; simülatör 50 → `readings` 2775 → 2825; LAG 0 |
| E2 | `39-u6-e2-mukerrer.png` | 100 benzersiz + 30 mükerrer: `readings` +100, Kafka mesajı +130, servis mükerrer 30 |
| E3 | `40-u6-e3-alarm.png` | eşik dışı 26 = yeni alarm 26; bir okumaya birden fazla alarm yok |
| E4 | `41-u6-e4-cokme.png` | işlem sürerken sert öldürme; biriken 1537; `readings` 3025 → 5025 (+2000), mükerrer satır 0 |
| E6 | `42-u6-e6-bozuk-mesaj.png` | bozuk mesaj `rejected_messages`'a (0 → 1), `readings` değişmedi |
| E8 | `43-u6-e8-ctrl-c-temiz-kapanis.png` | 2000 mesaj sonrası Ctrl+C: özet, `denge ... : 0`, `SONUÇ: TEMİZ KAPANIŞ` |
| E5 | `44-u6-e5-veritabani-kesintisi.png` | postgres durdu; yeniden deneme 1000, 2000, 4000, 8000 ms; kapalıyken LAG 200; `readings` 7235 → 7435; 11/11 GEÇTİ |
| E7 (down) | `45a-u6-e7-down.png` | `docker compose down` (`-v` yok), çıkış kodu 0, kapsayıcılar kaldırıldı |
| E7 (up) | `45b-u6-e7-up.png` | `docker compose up -d`, çıkış kodu 0, yığın sağlıklı |
| E7 (kontroller) | `45c-u6-e7-kontroller.png` | offset'ler aynı (0:1557 1:2973 2:2992), `alınan=0`, volume'ler yerinde, port ilk denemede kabul etti |
| E7 (sonuç) | `45d-u6-e7-sonuc.png` | yeniden açılış sonrası 10 mesaj uçtan uca, 16/16 GEÇTİ |

**Dikkat edilecekler:**

- E4'teki "Logdaki son kaydedilen=495", servisin E1'den beri **toplam** sayacıdır; yalnız E4'ün satırı değildir.
- E4'te yeniden başlatmada `mükerrer=0` çıktı: "COMMIT yapıldı, offset kaydedilmedi" anı bu çalıştırmada denk gelmedi; denendi diye yazılmaz.
- E8 görüntüsünde servis 2000 mesaj işledi (`alınan=2000`, `denge 0`); Ctrl+C hepsi işlendikten **sonra** yapıldı, yani "akış sürerken durdurma" diye yazılmaz.
- E6 görüntüsünde bir satırda Türkçe harf bozuk görünüyor ("Ge├ğersiz"): `psql` çıktısının PowerShell 5.1'de çözülmesi (P1); veri doğrudur.

### E7'nin ilk denemesi (raporda böyle yazılacak)

> E7'nin ilk denemesinde, yığın yeniden açıldıktan sonra sensör simülatörü broker'a bağlanamadı; **kök neden bilinmiyor, testin tekrarında geçti**
> (16/16). Ayrıntı: problem notları P12.

Eklenen port beklemesi tekrarda ilk denemede geçti; yani bir şeyi "düzelttiği" gösterilmedi, "zamanlama sorunuydu, çözdük" diye **yazılmaz**.

### Hangi kanıt betiğin hangi sürümüyle alındı

E0-E4 ve E6 betiğin ilk sürümüyle alındı. O sürümde iki hata vardı (compose komutları ve `.Count`, P12); bu testlerin kontrollerini
etkilemediği sözdizim ağacı taraması ve loglarla doğrulandı. E5 compose düzeltmesinden sonraki, E7 son sürümle alındı. E8 elle yapıldı.

### E6'yı hocaya göstermek (demo)

`.\scripts\u6-kanit-testleri.ps1 -Testler E6` (alım servisi açık, işleme servisi kapalı). Her çalıştırma yeni bir `test.bozuk-<sayı>` konusu açar,
`rejected_messages`'a 1 satır ekler. Görüntü `42-u6-e6-bozuk-mesaj.png` betiğin önceki sürümüyle (`test.bozuk` konusu, 6 kontrol) alınmıştır; güncel sürümde
7 kontrol vardır.

## U7 (ön testler)

- **Testler:** `scripts\u7-on-testler.ps1`: T-A (1000 benzersiz), T-B (300, mükerrer oranı 0,3), T-C (konunun yeni grupla baştan okunması),
  T-D1 (elle sıralı MQTT mesajları; araya karışmış ve en az 60 sn sonra gelen mükerrer, arada servis yeniden başlatılır), T-D2 (ayrı `iotdb_test` veritabanında
  iki bağlantının aynı anda yazması).
- **T-D2 nasıl çalıştırılır:** `.\scripts\u7-on-testler.ps1 -Testler TD2`; betik şu Maven komutunu, `U7_TEST_DB_*` değişkenlerini yalnızca o sürece vererek çalıştırır:
  `.\mvnw.cmd -B -pl processing-service -am test "-Dtest=PostgresEszamanlilikTest" "-Dsurefire.failIfNoSpecifiedTests=false"`.
  Veritabanı öğrenci tarafından oluşturuldu ve aynı Flyway göçleri uygulandı; sonuç aşağıdaki tabloda ve `docs/test-results/u7-loglar/TD2/sonuc.txt`'de.
- **Atlanmış test kuralı:** ortam değişkeni yoksa bu 4 test Maven'de `Skipped: 4` görünür. Raporda test sayısı verilirken atlananlar **geçmiş sayılmaz** ve
  ayrı yazılır (ör. "333 test çalıştı, 4 atlandı").
- **Test veritabanı:** aynı PostgreSQL sunucusunda ayrı veritabanı `iotdb_test`; şema aynı Flyway göçleriyle kurulur. Gerçek `iotdb`'ye yazılmaz
  (test, adı `_test` ile bitmeyen veritabanını reddeder).

### U7 sonuçları (betikle, öğrenci tarafından çalıştırıldı)

| Test | Ölçülen | Görüntü |
| --- | --- | --- |
| T-A | 1000 benzersiz → `readings` 7445 → 8445; eksik 0 (7/7) | `46-u7-ta-kayipsizlik.png` |
| T-B | 300 benzersiz + 96 mükerrer → +300; servis mükerrer 96; Kafka +396 (9/9) | `47-u7-tb-mukerrer.png` |
| T-C | yeni grupla 8928 mesaj yeniden okundu: kaydedilen 0, mükerrer 8928; satır, alarm, `rejected_messages` ve offset'ler değişmedi (12/12) | `48-u7-tc-bastan-okuma.png` |
| T-D1 | 14 mesaj, 10 benzersiz → +10; 1. bölüm 6/2, yeniden başlatma sonrası 4/2; 3 kez gelen eşik dışı mesaj için 1 alarm (11/11) | `49a-u7-td1-mesajlar.png`, `49b-u7-td1-sonuc.png` |
| T-D2 | `iotdb_test`: 4 test, 0 atlanan; ikinci bağlantı kilitte bekledi; aynı sırada 500 satır, ters sırada 3 kilitlenme sonrası 500 satır, 50 alarm; gerçek `iotdb` değişmedi (4/4) | `50-u7-td2-eszamanli.png` |

### Kilitlenme (raporda nasıl anlatılacak)

> Eşzamanlılık testinde iki işlem aynı 500 mesajı ters sırada yazınca PostgreSQL üç kez kilitlenme (SQLState 40P01) algılayıp işlemlerden birini geri
> aldı. Servis bu hatayı geçici saydığı için grup yeniden denendi; sonuçta 500 satır ve 50 alarm oluştu, kayıp ya da mükerrer olmadı. Normal çalışmada
> bu durum beklenmez: bir cihazın mesajları aynı Kafka bölümüne gider ve bir bölümü aynı anda tek tüketici işler. Yazmaların sabit bir sıraya
> konması kilitlenmeyi azaltır [PostgreSQL belgesi]; mevcut yapıda gerekli görülmediği için uygulanmamıştır.

- "Test ters sırayı **bilerek** zorladı" denir; gerçek sistemde ölçülmüş bir kilitlenme değildir. Testte yeniden denemeyi testin kendisi yaptı (200 ms);
  servisin döngüsündeki bekle-yeniden dene davranışı birim testlerle ve veritabanı kesintisi testiyle (E5) gösterildi, kilitlenmeyle ayrıca denenmedi.
- Kaynak (bağlantısı açılıp doğrulandı): PostgreSQL 16 belgesi, "Explicit Locking", "Deadlocks" alt bölümü,
  https://www.postgresql.org/docs/16/explicit-locking.html

## U8: sorgulama API'si (3. rapor için notlar)

- Karar kaydı: `docs/adr/0008-sorgulama-apisi.md`; farklar: DY-10, DY-11.
- Kod yapısı: `query-api` paketleri `config`, `auth`, `device`, `reading`, `alarm`, `threshold`, `web`.
- Güvenlikte anlatılacak üç kod noktası: `config/SecurityConfig` (yetki kuralları, varsayılan reddet), `config/JwtConfig`
  (HS256, yayıncı ve süre), `auth/LoginService` (olmayan kullanıcıda sahte BCrypt karşılaştırması).
- Mutasyon denemeleri: 6 kural bilerek bozuldu, 6'sında test kaldı (ADR-0008 "Doğrulama").
- Mühendislik standartları adayları: RFC 7519 (JWT), RFC 6750 (Bearer), RFC 9457 (problem+json), OpenAPI 3.
  Kaynakçaya eklemeden önce bağlantılar açılıp doğrulanacak.
- Kanıt: `docs/screenshots/51-u8-401.png`, `52-u8-200.png`, `53-u8-403.png`, `54-u8-api-testleri.png`.

## Mükerrer görünürlüğü (V5; 3. rapor için notlar)

- Karar kaydı: `docs/adr/0009-mukerrer-gorunurlugu.md`, DY-12. ER diyagramında 7 tablo.
- Raporda ve arayüzde "reddedilen" yazılan her yerde: **yalnızca işleme servisinin reddettikleri**; veri alım servisinin
  reddettiği geçersiz MQTT mesajları veritabanında yoktur, yalnızca onun logundadır.
- `TEKRAR_GONDERIM` "sensör yeniden gönderdi" diye tek nedene indirgenmez: MQTT yeniden teslimi de bu sınıfa girer.

### V5 sonrası sonuçlar (betiklerle)

| Test | Kontrol / geçen / kalan | Dosya |
| --- | --- | --- |
| U6 (E0-E7, gizlilik) | 78 / 78 / 0 | `docs/test-results/u6-loglar/v5-sonrasi/sonuc.txt` |
| U7 (TA, TB, TC, TD1, TD2, gizlilik) | 50 / 50 / 0 | `docs/test-results/u7-loglar/v5-sonrasi/sonuc.txt` |
| Entegrasyon (`iotdb_test`) | 5 / 5 / 0 | `docs/test-results/u8-loglar/sonuc-entegrasyon.txt` |
| API (çalışan sunucu) | 63 / 63 / 0 | `docs/test-results/u8-loglar/sonuc.txt` |

- **E8 (elle, V5'li kod):** simülatör çalışırken Ctrl+C: alınan 638 / 2000, denge 0, TEMİZ KAPANIŞ. Kalan mesajlar işlendikten
  sonra `readings` = Kafka benzersiz `eventId` = 14525, mükerrer satır 0. Görüntüler: `55-u8-e8-simulator.png`,
  `56-u8-e8-kafka-eventid.png`, `57-u8-e8-ctrl-c-temiz-kapanis.png`, `58-u8-e8-veritabani-sorgusu.png`.
- **Gecikme ölçümü uyarısı:** görüntü 58'de `received_at − measured_at` en büyük fark yaklaşık 21 saat. Bu, servis kapalıyken Kafka'da biriken
  mesajların sonradan işlenmesinden gelir; **gecikme (N9) olarak raporlanmaz**. N9, 4. raporda servis açıkken yapılan kontrollü bir testte ölçülecek.

## U8b: web arayüzü (3. rapor için notlar)

- Karar kaydı: `docs/adr/0010-web-arayuzu.md`; farklar: DY-10, DY-13.
- Kod yapısı: `web-ui/src` altında `api`, `auth`, `views`, `ui`, `refresh`.
- Güvenlikte anlatılacak: metin düğümü ile XSS önleme (`ui/dom.ts`), belirtecin `sessionStorage`'da tutulması ve süre / 401
  davranışı (`auth/session.ts`, `views/dashboard.ts`), role göre sekme (asıl engel API'de).
- Kullanılabilirlik: projeksiyon için büyük sayılar, tek vurgu rengi, kesinti uyarısı.
- Demo (gerçek `iotdb`, 3.000 benzersiz mesaj, %30 mükerrer, %5 anomali, 20 mesaj/sn):

| Sayı | Önce | Sonra | Fark |
| --- | --- | --- | --- |
| Kaydedilen okuma | 14.525 | 17.525 | +3.000 |
| Engellenen mükerrer (tekrar gönderim) | 168 | 1.061 | +893 |
| Alarm | 82 | 214 | +132 |
| Reddedilen (işleme servisi) | 3 | 3 | +0 |

- Görüntüler: `59-u8b-giris.png`, `60-u8b-panel-baslangic.png`, `61a-u8b-panel-demo-sirasinda.png`, `61-u8b-panel-demo-sonrasi.png`,
  `62-u8b-mukerrerler.png`, `63-u8b-admin-reddedilenler.png`, `64-u8b-kesinti-uyarisi.png`, `64b-u8b-uyari-kalkti.png`.
- Görüntüler 59-64b **geniş ekran yazı düzeltmesinden önceki** görünümdür; rapora yeni görünüm konacaksa yeniden alınır.
- **Karar (öğrenci):** son ekran görüntüleri U11'den sonraki demo hazırlığında yeni görünümle yeniden alınacak; 59-64b şimdilik kalıyor.

## U9: güvenlik altyapısı (3. rapor için notlar)

- Karar kaydı: `docs/adr/0011-guvenlik-altyapisi.md`; farklar: DY-14.
- Anlatılacak: yerel CA ve ad kısıtlaması, MQTT TLS + ACL, HTTPS, deneme sınırı, veritabanı rolleri.
- ACL notu: MQTT 3.1.1'de yetkisiz yayına broker hata döndürmeyebilir; doğrulama "mesaj aboneye ulaşmadı" diye yapılır.
- Test sonuçları (TLS'li kurulumda): U9 40/40 (`u9-loglar/sonuc-2.txt`; ilk çalıştırma `sonuc.txt` betik hatası, P18),
  U6 78/78, U7 50/50, U8 entegrasyon 7/7, U8 API 63/63 (`v9-sonrasi` klasörleri). Toplam 238/238.
- Ekran görüntüleri (öğrenci aldı): `65`-`71` güvenlik testleri (40/40, `sonuc-3.txt`), `72`-`73` Swagger HTTPS ve HTTP reddi,
  `74`-`78` web arayüzü HTTPS API ile, `79`-`83` E8.
- Arayüz demosu (`--count=3000 --rate=20 --duplicate-rate=0.3 --anomaly-rate=0.05`): okuma 21.295 → 24.295 (+3.000),
  engellenen mükerrer 1.208 → 2.103 (+895), alarm 241 → 375 (+134).
- E8: işleme servisi simülatör çalışırken Ctrl+C ile kapatıldı: alınan 4481 = kaydedilen 3466 + mükerrer 1015, denge 0,
  TEMİZ KAPANIŞ. Yeniden başlatınca LAG 0; veritabanında 25.495 satır (24.295 + 1.200), hepsi benzersiz `event_id`.
- Görüntü notu: `71`, `72`, `73`, `78` kırpıldı (yer imleri, DevTools yan paneli, Windows etkinleştirme yazısı; `71`'de yazı
  boş zeminin üstü kapatılarak silindi). `78`'deki 2 konsol hatası tarayıcı eklentisinin mesajlaşma hatasıdır; kodumuzda
  mesaj dinleyicisi yok.
- Veritabanı ve Kafka görüntüleri: `84` `readings` verisi, `85` kısıtlar (`pk_readings`, `uq_readings_event_id`), `86` Kafka
  diskinde `sensor.readings-0/1/2`, `87` `readings` sütunları. `84`'te saatler DBeaver'ın yerel saatiyle (+03:00) görünür;
  sütun `timestamptz`'dir ve servisler UTC çalışır.
- Dikkat: `86`'daki klasör boyutları mesaj hacmi **değildir**. Kafka etkin parçanın dizin dosyalarını önceden ayırır (tek
  mesajlık `test.bozuk-*` klasörleri de yaklaşık 20 MB görünür). Raporda "21 MB veri tutuluyor" denmemeli.

## U10: otomatik testler (3. rapor için notlar)

- Karar kaydı: `docs/adr/0012-otomatik-testler.md`; farklar: DY-15; bozma denemeleri: `test-results/12-u10-mutasyon-denemeleri.md`.
- Sayılar: 463 test, 0 hata, 0 atlanan; 26'sı kapsayıcılı entegrasyon testi. Süre 56 sn → 128 sn (tek ölçüm).
- T-D'nin eksikleri kapandı: gecikmeli mükerrer (Y3) ve tam yolda iki servis yarışı (Y4) artık otomatik.
- Dikkat: "Docker kapalıyken testler kalır" denenmedi; rapora iddia olarak **yazılmayacak**. Ryuk kapalı (ADR-0012):
  test kapsayıcılarının portları yalnızca `127.0.0.1`'de.
- Kanıt: `88-u10-mvn-test.png` (öğrenci çalıştırdı): 99 + 108 + 69 + 92 + 95 = 463 test, hata 0, atlanan 0, 2 dk 43 sn.
  Aynı paket diğer çalıştırmalarda 128 ve 134 sn sürdü; raporda tek bir süre değil "yaklaşık 2-3 dakika" yazılmalı.
- Uyarılar (raporda tek cümle): "Test çıktısındaki SLF4J, Mockito ve Java agent iletileri test araçlarının bilgilendirme
  uyarılarıdır; test sonuçlarını ve servisleri etkilemez." Kaynakları: SLF4J `simulator` testlerinde (log kütüphanesi test
  yolunda yok), Mockito ve agent `query-api` testlerinde (ileriki JDK sürümleri ajanın ayrıca tanımlanmasını isteyecek),
  "Generating ... key pair" satırı `HttpsOnlyTest`'in geçici sertifika üretiminin çıktısı.

## U11: Docker Compose (3. rapor için notlar)

- Karar kaydı: `docs/adr/0013-compose.md`; fark: DY-18.
- N7: `docker compose up -d` (hazırlık hariç). Mevcut veride 19 sn, boş disklerle 12 sn (imajlar hazırken, tek ölçüm);
  imaj derleme ilk seferde yaklaşık 6 dk.
- N6: boşta toplam 756-801 MiB; **yük altında ölçülmedi** (U11b).
- Test: `u11-loglar` (39/39 ve boş disklerle 40/40), `u9-loglar/sonuc-4.txt` (42/42).
- Kanıt: [YAPILACAK] öğrencinin `docker compose ps`, `docker stats` ve arayüz görüntüleri.

- Sınırlamalar bölümü için öneri cümle: "Web arayüzünün sayfası yalnızca aynı bilgisayardan erişilebilen
  `http://localhost` adresinde şifresiz sunulur; giriş bilgileri, belirteç ve veriler ise tarayıcıdan API'ye doğrudan HTTPS
  ile gider."

## U11c: güvenlik taraması

- Kanıtlar: `test-results/u11c-zap/` (`bulgular.md`, "önce / sonra" tablosu, HTML raporlar). Karar: ADR-0014; fark: DY-19.
- "Yöntem ve sınırlamalar" `bulgular.md`'den alınır; "sızma testi" yerine "geliştirici tarafından otomatik güvenlik
  taraması" yazılır.
- Test sayısı artık 473 (U10'daki 463 + 10).
- Ekran görüntüleri: ZAP raporunun "Summary of Alerts" bölümü (`admin-ornekli.html` önce, `admin-ornekli-sonra.html`
  sonra; oluşturulma tarihi görüntüye alınmaz) ve `ozet-sonra.txt`.
- Uç nokta tablosu (Tablo 4.5'e göre farklarla): `sozlu-sinav-notlari.md`, "API uç noktaları".

## U11c: raporda kullanılacak şekiller (96-98)

**96 ve 97 yan yana** (rapor için tarih satırı çıkarılmış kopyalar: `screenshots/96-u11c-zap-once-rapor.png`,
`screenshots/97-u11c-zap-sonra-rapor.png`; `admin` koşusunun önceki ve sonraki ZAP özeti). Altına şu cümle:

> Boş bayt girdisi bulgusu (B1) girdi doğrulamasıyla giderildi; yineleme taramasında düşük riskli bulgu kalmadı.

**98 ayrıca** (`screenshots/98-u11c-zap-ozet.png`; yineleme koşularının özeti). Altında kısaca:

- Tarama Docker iç ağında yapıldı (`iç ağ: true`), bilgisayara yayımlanan port sayısı 0, API kapsayıcısında dışarıya
  giden yol yok.
- Anonim koşuda korumalı uçların hepsi 401 döndü; veri döndüren tek yanıt yayımlanan API tanımıdır (`/v3/api-docs`),
  giriş ucu bozuk gövdeye 400 verdi. (Görüntüde `sensor-001` satırlarının boş olması: anonim koşuda tanım örneksizdi,
  bu iki uç başka cihaz adlarıyla istendi ve 401 döndü.)
- `/api/rejected-messages`: `VIEWER` 247 kez 403; `ADMIN` 11 kez 200 (geçersiz parametrelerde 400). Rol kuralı
  taramada da görünüyor.

## Güvenlik incelemesi sırasında bulunan ve giderilen sorunlar (rapor tablosu)

| Sorun | Nasıl bulundu | Etki | Çözüm | Doğrulama |
| --- | --- | --- | --- | --- |
| `deviceId` parametresinde boş bayt (B1) | OWASP ZAP taraması (geçerli örnek değerlerle ikinci tur) | Üç uçta 500; iç ayrıntı sızmıyor, veri değişmiyor | `deviceId` alan beş uçta cihaz adı kuralı; 400 | `ValidationTest`, `HostileInputPostgresTest`; ZAP yinelemesinde düşük ve üstü uyarı 0 |
| Giriş kullanıcı adında boş bayt | Koda bakılarak (ZAP bulmadı) | Belirteçsiz istekle 500 | Denetim karakteri yasağı; 400, deneme sayılır | `ValidationTest`, `LoginLockTest`; demo API'sine istek 400 |
| BCrypt 72 bayt sınırı | B1 düzeltmesinin ardından girdiler gözden geçirilirken fark edildi | 72 baytı aşan parolada yalnızca ilk 72 bayt karşılaştırılıyordu; risk düşük | Girişte 400 ve arayüzde anlaşılır ileti; ilk kurulumda `flyway` açılış denetimi | `ValidationTest`, `LoginLockTest` (72 bayt kabul, 73 red, Türkçe harf); `flyway` denetimi; `mvn test` 481/481; U9 42/42; arayüz testleri 41/41 |

Test sayısı artık 481 (U10'daki 463 + B1'de 10 + 72 bayt sınırında 8).

## U11b: yük ve ölçeklenebilirlik (3. rapor için notlar)

- Kanıtlar: `test-results/u11b-yuk/` (`ozet.md`, `ozet.csv`, `degerlendirme.md`, `kosu.log`, `kosullar.md`, grafikler).
  Fark kaydı: DY-21; sorunlar: P27, P28. Yöntem ve sınırlamalar `degerlendirme.md` bölüm 6'dan alınır.
- Dürüstlük: yalnızca ölçülenler yazılır. Doğrulanmayanlar (3000/sn'de tek örneğin sınırının mekanizması, negatif gecikmenin
  nedeni, yeniden başlatma politikasının gerçek serviste davranışı) "doğrulanmadı" olarak kalır.
- **4. rapora** (3. raporda yalnızca özet; bkz. "Rapor planı"):
- Şekiller (öneri): `hiz.png` (N1), `ornek.png` (1 ve 3 örnek, birikim boşaltma), `dayaniklilik.png`; `lag.png` ikinci
  planda. `lag-tumu.png` rapora girmez.
- **4. rapora:** tablolar N1/N9/N6 karşılaştırma ve 1/3 örnek karşılaştırma (`degerlendirme.md` bölüm 4); hız basamakları tablosu
  `ozet.md`'den (geçersiz iki koşu çıkarılmış, `Koşu` sütunu 2/3 gösterir).
- Tek cümle özet: 1000 mesaj/sn'de görünür olma süresi medyan 11 ms, p95 15 ms; hiçbir koşuda kayıp ya da çift satır yok.
  Üst sınır bulunmadı: 3000 mesaj/sn'ye kadar hız tutturuldu.
- "İleride geliştirme" cümlesi: bkz. `degerlendirme.md` bölüm 3.
- Ekran görüntüsü önerisi: `ozet.md`'nin tablosu (biçimli), `docker volume ls` (demo ve yük diskleri, silmeden önce) ve
  demo satır sayılarının önce/sonra karşılaştırması (`kosu.log`).
