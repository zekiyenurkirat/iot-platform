# ADR-0007: İşleme servisi: Kafka'dan PostgreSQL'e, offset veritabanından sonra (U6)

- Durum: Kabul edildi

## Bağlam

İşleme servisi Kafka'daki `sensor.readings` konusunu okur, her okumayı PostgreSQL'e yazar, eşik aşımında alarm üretir. Projenin
ana iddiası (mükerrer kayıt oluşmaması) bu serviste gerçekleşir: aynı `eventId` kaç kez gelirse gelsin tek satır ve en çok bir
alarm oluşmalı. Kayıpsızlık için de offset **yalnızca veritabanı işlemi tamamlandıktan sonra** kaydedilmelidir (2. rapor, F7 ve
teknoloji kararları tablosundaki "Offset yönetimi" satırı).

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Uygulama türü | Sade Java (Spring'siz), `kafka-clients` + düz JDBC, tek çalıştırılabilir jar | Spring Boot + `spring-kafka` + `spring-jdbc` | Bu servisin tüm değeri sıra kuralında: *önce veritabanı COMMIT, sonra offset*. `spring-kafka` bunu dinleyici konteyneri ve `@Transactional` arkasına saklar; sade kodda sıra okunur ve test edilir. Daha az bağımlılık ve bellek (`-Xmx256m`). Simülatör (ADR-0003) ve veri alım servisiyle (ADR-0006) aynı yaklaşım. Spring Boot yalnızca sorgulama API'sinde (U8) kullanılacak (DY-8) |
| Bağlantı havuzu | Tek JDBC bağlantısı, kopunca yeniden kurulur | HikariCP | Tek tüketici iş parçacığı var; havuz gereksiz |
| Tüketici ayarları | `enable.auto.commit=false`, `auto.offset.reset=earliest`, `max.poll.records=500`, tek iş parçacığı, grup `iot-processing` | Otomatik offset kaydı | Otomatik kayıt, veritabanı yazımı bitmeden offset ilerletebilir (kayıp). `earliest` yalnızca grubun kayıtlı offset'i **yoksa** (ilk çalıştırma) devreye girer (Kafka belgesi): konudaki birikmiş mesajlar işlenir, sonraki açılışlarda kayıtlı offset'ten devam edilir |
| İşlem birimi | Her `poll()` grubu (en çok 500 kayıt) **tek veritabanı işleminde**; sonra tek `commitSync` | A: her mesaj ayrı işlem + ayrı offset kaydı. C: JDBC `executeBatch` | A: her mesajda COMMIT ve ağ gidiş-dönüşü, hedef (saniyede ~1000 mesaj) için riskli. C: `RETURNING id` toplu çalıştırmada hangi satırın mükerrer olduğunu ayırt etmeyi zorlaştırır, kod karmaşıklaşır. Bedeli: grupta tek bir kayıt hata verirse tüm grup geri alınır (aşağıdaki ayrıştırma ile çözülür) |
| Kayıt sırası | Bozuksa `rejected_messages`; cihaz yoksa kaydet; `INSERT ... ON CONFLICT (event_id) DO NOTHING RETURNING id`; **satır geldiyse** eşik kontrolü ve alarm, gelmediyse yalnızca mükerrer sayacı | Önce `SELECT` ile var mı diye bakmak | `SELECT` + `INSERT` arasında başka bir istemci araya girebilir (yarış); tek ifade ve UNIQUE kısıt bunu veritabanına bırakır (ADR-0004). Alarmı yalnızca yeni satır için üretmek, mükerrer mesajın ikinci alarm üretmemesini sağlar; ayrıca `alarms.reading_id` UNIQUE |
| Cihaz kaydı | İlk mesajda `INSERT ... ON CONFLICT (device_id) DO NOTHING`; kayıtlı sensör tipi mesajdakiyle çelişirse mesaj **reddedilir**. Bellekte bir önbellek: yalnızca COMMIT'ten sonra güncellenir, hatada temizlenir | Her mesajda cihaz sorgusu; çelişkiyi yok saymak | Her mesajda ek gidiş-dönüş. Çelişen tiple okuma yazılırsa eşik yanlış tiple değerlendirilirdi. Geri alınmış bir cihaz kaydını "var" sanmamak için önbellek COMMIT'e bağlı |
| Eşikler | Her toplu işlemin başında `thresholds` tablosundan **taze** okunur (3 satır) | Her mesajda okumak; süreli önbellek; `LISTEN/NOTIFY` | Her mesajda: gereksiz yük. Süreli önbellek: eşik değişince bir süre eski değer. `LISTEN/NOTIFY`: bu ölçek için fazla kod. U8'deki `PUT /api/thresholds` yeni eşiği bir sonraki toplu işlemde görür |
| Eşik değişince eski alarmlar | **Geriye dönük yeniden hesaplanmaz** | Eski okumaları yeni eşikle tarayıp alarm eklemek/silmek | Alarm, okumanın işlendiği andaki kurala göre verilmiş bir olaydır; geçmişi yeniden yazmak denetlenebilirliği bozar. **Sınırlama olarak raporlanır.** Sınır değerin kendisi (`değer = min` ya da `= max`) alarm değildir; `değer < min` ya da `> max` alarmdır |
| Kayıt kaynaklı hata (DATA) | Grup geri alınır, kayıtlar **tek tek** (her biri kendi işleminde) işlenir; yine hata veren kayıt `rejected_messages`'a yazılır, offset ilerler | Servisi durdurmak; yalnızca loglamak; Kafka'da ölü mektup (DLQ) konusu | Durdurmak bütün hattı tıkar (zehirli mesaj). Yalnızca log: servis kapanınca iz kaybolur, "kayıp" sorgulanamaz. DLQ: servise bir üretici daha eklenir ve veritabanı işlemiyle atomik değildir. `rejected_messages` aynı işlemde yazılır, `UNIQUE(konu, bölüm, offset)` ile yeniden okumada çiftlenmez |
| Hata sınıfları | `StoreException`: **TRANSIENT** (SQLState `08`, `57P`, `40`, `53`, bilinmeyen), **DATA** (`22`, `23`), **FATAL** (`28`, `3D`, `42`) | Hepsini aynı yönetmek | Geçici hatada beklenir (kayıp yok); kayda özgü hatada ayrıştırılır; yapılandırma hatasında (yanlış parola, tablo yok) yeniden denemek işe yaramaz, servis durur. **Bilinmeyen kod bilerek TRANSIENT:** geçerli veriyi yanlışlıkla reddetmektense gürültülü biçimde yeniden denemek (kayıp yok) daha güvenli |
| Veritabanı geçici kapalı | Aynı grup **bellekte** tutulur; bölümler `pause` edilir; bekleme `poll()` ile yapılır (1, 2, 4 ... en çok 30 sn); veritabanı gelince devam; offset ilerlemez | Gruptan geri sarma (`seek`) ve yeniden okuma | `poll()` çağrısı sürdüğü için Kafka bizi ölü saymaz (`max.poll.interval.ms` = 5 dk). Durdurulmuş bölümden kayıt gelmemeli; gelirse atlamak kayıp olurdu, servis kayıp riskine karşı durur. `seek` de çalışırdı ama aynı kayıtları Kafka'dan yeniden indirir; bellekte tutmak daha basit. (Planda `seek` yazmıştı; uygulamada bellekte yeniden deneme seçildi, DY-8) |
| Offset kaydı | Grup işlenince bölüm başına `son offset + 1` ile `commitSync`. Kayıt başarısız olursa (`CommitFailedException`, zaman aşımı) servis **durmaz**: mesajlar zaten veritabanında; bir sonraki başarılı kayıt bunları da kapsar | Başarısızlıkta durmak | Durmak gereksiz. En kötü ihtimalle mesajlar yeniden okunur ve mükerrer sayılır (satır sayısı değişmez) |
| Başlangıç denetimi | Servis, `flyway_schema_history` içinde sürüm ≥ 4 yoksa **başlamaz** ve hangi `host:port/veritabanı`'na bağlandığını loglar | Denetim yok | Bu makinede başka bir proje 5433'ü tutuyor (P10); yanlış ya da eski şemalı veritabanına yazmamak için |
| Zaman | `measured_at` mesajdaki UTC zamandır; `OffsetDateTime.ofInstant(ts, UTC)` ile yazılır. JVM saat dilimi UTC | `Instant` doğrudan | PgJDBC `Instant` desteklemez, `timestamptz` için `OffsetDateTime` kullanır (PgJDBC belgesi) |
| **`received_at`** | Her satır için **uygulama saati** (`Clock.instant()`), INSERT'ten hemen önce, parametre olarak yazılır. Şemadaki `DEFAULT now()` yedek olarak kalır | (a) `DEFAULT now()`; (b) SQL'de `clock_timestamp()` | (a) `now()` işlemin başlangıç anıdır: 500 satırlık grubun hepsi aynı değeri alır, 4. raporda ölçülecek uçtan uca gecikme (`received_at − measured_at`, N9) grup süresi kadar yanılırdı (duman denemesinde 300 satırlık bir grup 0,56 sn'ye yayıldı). (b) doğru ama (1) saat farklı bir süreçte (veritabanı) okunur, (2) yalnızca gerçek veritabanıyla test edilebilir. Seçilen yol: `measured_at` simülatörün JVM saati, `received_at` işleme servisinin JVM saati; ikisi de aynı makinenin saatini kullanıyor (U11'de ortak Docker VM saati), ve **birim testle sabitlenir** (`her_satir_kendi_yazilma_anini_alir...`, sahte saat). Sınırlama: zaman INSERT ifadesinden önce alınır; satır grubun COMMIT'inden sonra görünür olur (en çok bir grup süresi, birkaç yüz ms). Farklı makinelerde saat kayması olursa fark bozulur (kapsam dışı, tek makine) |
| Alarm iletisi | ASCII Türkçe: `deger 72.5 ust esik 50.0 uzerinde (TEMPERATURE)` | Türkçe karakterli ileti | Windows konsolunda ve ekran görüntülerinde Türkçe karakterler bozulabiliyor (P1). Rapor metni Türkçe kalır |
| Sayaçlar | `ProcessingStats` (bellekte): alınan, kaydedilen, mükerrer, alarm, reddedilen, hata (+ toplu işlem, geri dönüş, offset kaydı) | Veritabanı / Actuator | Basit tutma; log satırı (10 sn) ve kapanış özeti |
| Sayaçların anlamı | Yalnızca **COMMIT edilmiş** işlemler sayılır. Kesintisiz çalışmada `alınan = kaydedilen + mükerrer + reddedilen + reddedilen_zaten_kayıtlı` (son sayaç: aynı (konu, bölüm, offset) tabloda olduğu için eklenmeyen retler; U7, P13) | Okunan kayıt sayısı | Geri alınan/yeniden denenen grup sayaçları şişirirdi. Servis COMMIT'ten sonra ama offset kaydından önce çökerse yeniden okunan mesajlar **mükerrer sayılır**; bu yüzden *kesintili* çalışmada mükerrer sayacı simülatörün gönderdiği mükerrer sayısından büyük olabilir. Doğru ölçüt her zaman satır sayısıdır |
| Veritabanı kullanıcısı | Şimdilik veritabanı sahibi `iot` | Yalnızca gereken tablolara `INSERT/SELECT` yetkili ayrı rol | **Sınırlama:** en az yetki ilkesine göre servis için ayrı rol daha iyi; U9'da (güvenlik adımı) ele alınır |
| Ayarlar | Ortam değişkenleri (`DB_*` parola dahil); `run-processing.ps1` yalnızca `.env`'deki dört anahtarı (`POSTGRES_HOST_PORT`, `_DB`, `_USER`, `_PASSWORD`) okur, değerleri yalnızca java sürecine verir, yazdırmaz ve betik bitince terminalden siler | Parolayı komut satırına koymak | Parola komut satırında ve süreç listesinde görünürdü |
| Windows | `-Djdk.net.unixdomain.tmpdir=<proje>\.tmp` betikte | Varsayılan TEMP | Kafka **tüketicisinde de** `Selector.open()` hatası ölçüldü (`KafkaException`, kök neden `SocketException: Invalid argument: connect`); bayrakla düzeliyor (P8) |
| Compose | U11'de eklenecek; şimdilik jar | Şimdi eklemek | Aynı jar U11'de konteynerde `kafka:19092` ve `postgres:5432` ile çalışır |

## Şema değişikliği: V4 `rejected_messages`

2. raporun ER modelinde 5 tablo vardı; bu adımda **6. tablo** eklendi (`db/migration/V4__reddedilen_mesajlar.sql`, DY-8). Sütunlar:
`id`, `topic`, `kafka_partition`, `kafka_offset`, `reason` (en çok 500), `payload` (kısaltılmış ve kontrol karakterlerinden
arındırılmış gövde), `created_at`; `UNIQUE(topic, kafka_partition, kafka_offset)`.

## Doğrulama

- Birim testler: sahte bellek içi veritabanı (işlem, geri alma ve UNIQUE kısıtını taklit eder) ve kafka-clients'in `MockConsumer`'ı ile
  çekirdek kurallar. Mutasyon denemeleri: `docs/test-results/07-isleme-mutasyon-denemeleri.md`.
- Gerçek Kafka ve gerçek PostgreSQL ile, gerçek tablolardan yalıtılmış geçici veritabanında duman denemeleri:
  `docs/test-results/08-isleme-duman-denemeleri.md`.
- Gerçek tablolarla kanıt testleri E0-E7 `scripts/u6-kanit-testleri.ps1` ile otomatik, E8 elle yapıldı
  (`docs/test-results/u6-loglar/**/sonuc.txt`, `docs/screenshots/38`-`45d`).

## Bilinen sınırlamalar

1. Eşik değişince eski alarmlar yeniden hesaplanmaz (yukarıda).
2. İşleme hızı ölçülmedi: duman denemesinde tek gözlem vardı (saniyede kabaca 800 yeni satır, aynı sürede mükerrer ve alarm işleri de
   dahil); **bu bir yük testi değildir**. Hedef (~1.000 mesaj/sn) k6 ile 4. raporda ölçülecek. Gerekirse çok satırlı `INSERT` ile hızlandırma
   düşünülür (toplu `executeBatch`, `RETURNING` yüzünden seçilmedi).
3. Eşzamanlı aynı `eventId` yazımı U7 T-D2'de gerçek PostgreSQL ile sınandı (ayrı `iotdb_test`, iki bağlantı): tek satır kaldı. İki işlemci aynı mesajları
   **ters sırada** yazınca 3 kez kilitlenme (`40P01`) oldu; geçici hata sayılıp yeniden denendi, sonuç değişmedi. Testcontainers'a taşınması U10'da.
4. Kapanış (Ctrl+C) yolu birim testle (`ProcessingLoop.stop()`) ve öğrencinin gerçek Ctrl+C çıktısıyla (2000 mesaj işlendikten sonra,
   denge 0) doğrulandı; **akış sürerken** Ctrl+C ayrıca denenmedi.
5. Veritabanı kullanıcısı sahibi `iot`'tur (U9'da en az yetkili role geçilecek).
6. Tek tüketici iş parçacığı ve tek örnek varsayılır (bölüm başına paralel işleme kapsam dışı).
7. `rejected_messages` tekliği `(konu, bölüm, offset)` üzerindedir; **konunun silinip yeniden yaratılmadığını** varsayar. Yaratılırsa offset'ler yeniden
   kullanılır ve yeni reddedilen mesaj tabloya girmez
   (log "zaten kayıtlıydı, EKLENMEDİ" der ve ayrı sayaçta görünür). Ayrıntı: problem notları P13.


> **Not:** 7. sınırlama V5 ile giderildi; engellenen mükerrerler ayrıca kaydediliyor (ADR-0009).
