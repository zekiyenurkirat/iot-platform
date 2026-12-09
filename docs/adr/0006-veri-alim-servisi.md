# ADR-0006: Veri alım servisi: MQTT'den Kafka'ya, onay Kafka'dan sonra (U5)

- Durum: Kabul edildi

## Bağlam

Veri alım servisi Mosquitto'dan okur, mesajı doğrular, Kafka'ya (`sensor.readings`) yazar. Projenin kayıpsızlık iddiası
burada başlar: MQTT mesajı **yalnızca Kafka yazımı onaylandıktan sonra** onaylanmalı; aksi halde Kafka'ya yazılamamış
bir mesaj broker tarafından teslim edilmiş sayılır ve kaybolur (2. rapor, Bölüm 4).

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Uygulama türü | Sade Java (Spring'siz), tek çalıştırılabilir jar | Spring Boot | İş tek yönlü ve dar; kritik kısım onay mantığı ve bunu açık yazmak hem test hem sözlü sınav için daha anlaşılır. Spring Integration MQTT'nin kendi onay mantığı, 2. raporda "mesaj onayı üzerinde doğrudan denetim" gerekçesiyle zaten elenmişti. Daha az bağımlılık, daha az bellek (`-Xmx256m`). Simülatörle aynı yaklaşım (ADR-0003). Bedeli: Docker sağlık kontrolü (U11) için gerekirse küçük bir `/health` uç noktası eklenir |
| Onay | Paho `setManualAcks(true)`; onay yalnızca `messageArrivedComplete` ile, Kafka onayından sonra | Otomatik onay (`messageArrived` bitince gider) | Otomatik onayda Kafka yazımı bitmeden onay gider, yazım başarısız olursa mesaj kaybolur |
| Onay sırası | `OrderedAcker`: PUBACK'ler mesajların **geliş sırasıyla** gönderilir; baştaki mesaj bitmeden arkadakiler bekler | Kafka onayı gelen mesajı hemen onaylamak | MQTT 3.1.1 §4.6 [MQTT-4.6.0-2]: istemci PUBACK'leri PUBLISH'leri aldığı sırayla göndermek ZORUNDADIR; Kafka onayları sırasız gelebilir (3 bölüm). Bedeli: baştaki yavaşsa arkadakiler bekler |
| Kafka hatası, Kademe 1 | Kafka istemcisinin kendi yeniden denemesi (idempotent producer, `delivery.timeout.ms`, `max.block.ms`); bu sürede onay verilmez | — | — |
| Kafka hatası, Kademe 2 | Süre dolunca (ya da hemen) bağlantı **ayrı bir iş parçacığında** kesilip yeniden kurulur; broker onaylanmamışları sırayla yeniden yollar (MQTT-4.4.0-1) | A: serviste yeniden gönder; C: süreci kapat | A: baştaki mesaj takılır, bellek ve geri çekilme mantığı gerekir, Kafka saatlerce kapalıysa sonsuz döngü. C: yeniden başlatma yöneticisi (U11) olmadan geliştirmede çalışmaz. Bağlantı `messageArrived` içinden kesilmez (Paho belgesi: kilitlenme riski): yalnızca istek bırakılır |
| Oturum | `cleanSession=false`, sabit `clientId` (`iot-ingestion-1`), abonelik QoS 1, istemci tarafı `MemoryPersistence` | Geçici oturum | Geçici oturumda servis kapalıyken gelen mesajlar kaybolur (MQTT-3.1.2-4/-5 yalnızca kalıcı oturum için saklamayı zorunlu kılar). QoS 1'de istemci tarafında saklanacak durum yoktur (broker onaylanmamışı yeniden yollar) |
| Bağlantı nesli | Her bağlantı bir nesil numarası taşır; yeniden bağlanışta kuyruk sıfırlanır; eski nesle ait varış, tamamlama ve hata yok sayılır; onay yalnızca kendi neslinin bağlantı nesnesine gider | Yok | Eski bağlantıdan geç gelen bir Kafka onayı, yeni bağlantıda aynı numarayı taşıyan başka bir mesajı yanlışlıkla onaylayabilirdi |
| Yeniden bağlanma | Paho'nun otomatik yeniden bağlanması KAPALI; kendi döngümüz (1, 2, 4 ... en çok 30 sn bekleme), her denemede yeni istemci | Paho `automaticReconnect` | Nesil ve onay kuyruğu yönetimi için bağlantı yaşam döngüsünü kendimiz yönetmeliyiz |
| Geçersiz mesaj | Loglanır (nedenler + kısaltılmış, temizlenmiş gövde), `reddedilen` sayılır ve **onaylanır**; Kafka'ya yazılmaz | Onaylamamak | Onaylanmazsa broker her bağlanışta aynı mesajı yeniden yollar (zehirli mesaj döngüsü) |
| Doğrulama sırası | (1) boyut ≤ 4096 bayt, (2) UTF-8, (3) konu biçimi `sensors/{deviceId}/{sensorType}`, (4) şema (`common`), (5) konu–gövde tutarlılığı | Yalnızca şema | Büyük mesaj ayrıştırılmaz bile (bellek harcatmaz). Konu–gövde tutarsızlığı: bir cihaz başka cihaz adına veri yazamasın (U9'daki erişim listesiyle ikinci savunma). Her ikisi de 2. raporda yok, yeni karar |
| Log güvenliği | Dışarıdan gelen metin kontrol karakterlerinden arındırılır ve en çok 120 karakter yazılır | Mesajın tamamını yazmak | Log enjeksiyonu ve log şişmesi |
| QoS 0 | En iyi çabayla işlenir (sıralı onay kuyruğuna girmez, yenileme istenmez) | Reddetmek | QoS 0'ın onayı yoktur; yayıncı QoS 1 kullanmalı (simülatör kullanır) |
| Kafka yazımı | Konu `sensor.readings`, anahtar `deviceId`, değer doğrulanmış JSON metni (alındığı gibi), `acks=all`, `enable.idempotence=true` | Anahtarsız yazım | Aynı cihazın mesajları aynı bölümde ve sırayla kalır |
| Sayaçlar | `IngestionStats` (bellekte): alınan, Kafka'ya yazılan, reddedilen, Kafka hatası, bekleyen; ayrıca gönderilen onay, yeniden bağlanma, yok sayılan | Veritabanı / Actuator | Basit tutma; log satırı (10 sn) ve kapanış özeti ile görülür |
| Ayarlar | Ortam değişkenleri (parola dahil, komut satırından alınmaz) | Komut satırı | Docker'da aynı jar aynı değişkenlerle çalışır |
| Bağlantı ayarı sınıfı | `MqttConnectionSettings` `common` modülüne taşındı | Kopyalamak | Simülatör ve veri alım servisi aynı ayarı kullanır; U9'da TLS tek yerden eklenecek |
| Loglama | `slf4j-simple`, UTC ve ISO-8601 zaman damgası | JUL / Logback | Kafka istemcisi de slf4j kullanır; slf4j-simple olmadan istemcinin logları görünmez |
| Compose | U11'de eklenecek; şimdilik jar olarak çalışır (`scripts/run-ingestion.ps1`) | Şimdi eklemek | `localhost:1883` ve `localhost:9092` zaten açık; aynı jar U11'de konteynerde `kafka:19092` ile çalışır |

### Kafka üretici ayarları

`acks=all`, `enable.idempotence=true`, `max.in.flight.requests.per.connection=5` (Kafka belgesi: idempotence için `acks=all`,
`retries>0`, `max.in.flight ≤ 5` gerekir), `delivery.timeout.ms` (varsayılan 120000, ortam değişkeniyle ayarlanır; `request.timeout.ms`
buna göre en çok 30000 ve `delivery.timeout.ms` − 1000), `linger.ms=5`, `max.block.ms=10000` (Kafka'ya hiç ulaşılamıyorsa
`send()` sonsuza kadar beklemesin).

**Önemli sınır:** idempotent producer yalnızca AYNI producer oturumundaki yeniden denemeleri tekilleştirir. Servis yeniden
başlayınca (yeni producer kimliği) ya da MQTT mesajı yeniden iletilince oluşan mükerrerleri **tekilleştirmez**; onları işleme
servisinde `UNIQUE(event_id)` tekilleştirir. "Idempotent producer mükerrer sorununu çözer" denemez.

## Mosquitto ayarları ve gerekçeleri (`mosquitto/mosquitto.conf`)

Mosquitto belgesine göre varsayılanlar kalıcılık kapalı (veri yalnızca bellekte), `max_inflight_messages` 20, `max_queued_messages`
1000, `autosave_interval` 1800 sn. Üçü de bu proje için yetersizdir.

| Ayar | Değer | Gerekçe |
| --- | --- | --- |
| `persistence`, `persistence_location` | `true`, `/mosquitto/data/` (`mosquittodata` diski) | Oturumlar, abonelikler ve çevrimdışı kuyruklar broker yeniden başlayınca kaybolmasın |
| `autosave_interval` | 10 sn | Varsayılan 30 dk; broker çökerse son 30 dakikalık durum kaybolurdu. Düzgün kapanışta (SIGTERM) her zaman yazılır |
| `max_inflight_messages` | 500 | Onay, Kafka yazımından sonra verildiği için broker onaysız mesajları "uçuşta" sayar. Pencere W, hedef hız R, onay gecikmesi L için W ≥ R × L (Little yasası): 1000 msg/sn × 0,1 sn = 100. Varsayılan 20, hızı 200 msg/sn'ye sınırlardı. 500, L = 0,5 sn'ye kadar yeter. Yeniden bağlanınca tekrar gelebilecek mesaj sayısını da en çok 500 ile sınırlar. Gerçek hız ölçülmedi (yük testi) |
| `max_queued_messages` | 100000 | Servis kapalıyken biriken kuyruk, uçuştakilerin ÜSTÜNDE. Varsayılan 1000: hedef hızda (1000 msg/sn) 1 saniyelik kesinti bile taşırır; sınır aşılınca mesajlar **sessizce düşer** (belge). 100000 = hedef hızda yaklaşık 100 sn |
| `max_queued_bytes` | 64 MB | Bellek ve disk güvencesi (istemci başına); ~200 bayt × 100000 ≈ 20 MB |

## Ölçümler (gerçek Mosquitto ve Kafka ile, yalıtılmış deneme konusu `smoke.readings`)

Duman testleri `sensor.readings` yerine ayrı bir Kafka konusuna yazdı (`KAFKA_TOPIC=smoke.readings`), `KAFKA_DELIVERY_TIMEOUT_MS=15000`
ile; böylece asıl konu boş kaldı. Servis `scripts/run-ingestion.ps1` ile, Ctrl+C ile durduruldu.

| Deney | Sonuç |
| --- | --- |
| S1: 30 benzersiz mesaj | Alınan 30, Kafka'ya yazılan 30, onay 30. Kafka'da 30 benzersiz `eventId`, 3 farklı anahtar (cihaz), mükerrer 0. `sensor.readings` boş |
| S2: 4 geçersiz mesaj (bozuk JSON, bilinmeyen alan, konu–gövde uyuşmazlığı, 5000 bayt) | 4 `REDDEDİLDİ` logu, her biri beklenen nedenle (`Geçersiz JSON`, `Bilinmeyen alan: ekstra`, `konudaki deviceId ('sensor-999') ... uyuşmuyor`, `payload en fazla 4096 bayt (gelen: 5000)`); hepsi onaylandı; Kafka sayısı değişmedi |
| S3: Ctrl+C | Kapanış özeti tam, `bekleyen 0`, `TEMİZ KAPANIŞ`, çıkış kodu 0 |
| S4 (K-C): servis kapalıyken 25 mesaj, sonra servisi aç | Alınan 25, yazılan 25, **reddedilen 0** (önceden reddedilip onaylanan 12 mesaj yeniden gelmedi); Kafka'da 55 benzersiz, mükerrer 0 |
| S5 (K-E): Kafka durdurulup 10 mesaj gönderildi, sonra başlatıldı | Kafka kapalıyken hiçbir mesaj onaylanmadı, `Kafka hatası` sayıldı, bağlantı yenilendi (nesil 3 → 4 → 5), broker yeniden iletti; Kafka açılınca hepsi yazıldı: 65 benzersiz, mükerrer 0, `bekleyen 0` |
| S6 (K-F): servis kapalıyken 15 mesaj, `docker compose restart mosquitto`, servisi aç | 15 mesaj broker yeniden başlamasına rağmen kaybolmadı: 80 benzersiz, mükerrer 0 |
| S7: servis çalışırken broker yeniden başlatıldı | Servis 1 sn ve 2 sn beklemeyle yeniden bağlandı, yeni 10 mesaj alındı: 90 benzersiz |
| Hacim: 600 mesaj, simülatör hızı 200/sn (ölçülen ortalama 169,8) | Hepsi yazıldı ve onaylandı, `bekleyen 0`, mükerrer 0: 690 benzersiz. **Hız iddia edilmez**, yalnızca doğruluk |
| Aynı bağlantıda yeniden gönderim sondası | Onay vermeyen Paho istemcisi (geçici oturum, `probe/#`, 90 sn): mesaj **tek kez** geldi (`dup=false`), ~85 sn içinde aynı bağlantıda yeniden gönderilmedi (Mosquitto 2.1.4; tek mesaj, tek deneme) |
| Kafka istemcisi 4.2.2 ile broker 3.9.1 | Uyumlu çalıştı (KIP-896: 4.0 istemcileri 2.1 ve üstü brokerlarla konuşur) |
| `messageArrivedComplete`'in geri çağrı dışı iş parçacığından çağrılması | Çalıştı: onaylar `ack-gonderici` iş parçacığından gitti; servis yeniden başlayınca onaylanmış mesajlar yeniden gelmedi (S4). Paho belgesi bunu açıkça yazmıyor, bu bir ölçümdür |
| Birim testler | `ingestion-service` 72 test; tüm modüller: `common` 69, `simulator` 105, `ingestion-service` 72 (toplam 246) |

Mutasyon denemeleri (kuralları bilerek bozup testlerin kırıldığını gösterme): `docs/test-results/06-ingestion-mutasyon-denemeleri.md`.
Birim testle denenebilen 20 mutasyonun **20'si de** en az bir testi kırdı (toplam 53 kırılan test); her denemeden sonra `git diff` boştu.
**Birim testle korunmayan üç kural** (Paho bağlantısı gerektirir) bilerek denendi ve hiçbir testi kırmadı: `setManualAcks(true)`, abonelik QoS 1 ve yenileme isteğinin yalnızca şimdiki nesil için işlenmesi. **En önemlisi manuel onaydır**: kapatılırsa birim testler yine geçer. Bu kural duman testleriyle (S4 ve S5: onay verilmeseydi/erken verilseydi sonuçlar bozulurdu) ve kullanıcının çalıştıracağı K-C ve K-E kanıtlarıyla korunur; otomatik test (Testcontainers ile Mosquitto) U10'da yazılacak.

## Sınırlamalar ve bilinen riskler

- **Sayaçlar bellekte**, servis yeniden başlayınca sıfırlanır. Kayıpsızlık kanıtı sayaçlara değil veritabanındaki satır sayısına dayanır.
- **Tek servis örneği.** Aynı `clientId` ile ikinci örnek bağlanırsa broker ilkini atar. MQTT 3.1.1'de paylaşımlı abonelik yok; yatay ölçekleme Kafka tarafında yapılır.
- **Kademe 2 Kafka'ya mükerrer yazabilir.** Yeniden bağlanınca tüm onaylanmamışlar yeniden gelir; bazıları daha önce Kafka'ya yazılmış olabilir. İşleme servisi `UNIQUE(event_id)` ile tek satıra indirir. S5'te mükerrer oluşmadı (yazımlar zaten başarısız olmuştu), ama oluşabilir.
- **Baştaki yavaşsa arkadakiler bekler** (sıralı onay). Pencere (500) bunu sınırlar.
- **Kafka'ya hiç ulaşılamıyorsa** `send()` en çok 10 sn (`max.block.ms`) bekler, başarısız olur ve bağlantı yenilenir; yaklaşık 11 sn'lik döngüler ve her saniye bir `NetworkClient` uyarısı oluşur. Kayıp yok, ama gürültülü.
- **Verim ölçülmedi.** 1000 msg/sn hedefi yük testinde ölçülecek; 500'lük pencere ve 100000'lik kuyruk aritmetikle seçildi.
- **Kuyruk taşması denenmedi.** `max_queued_messages` aşılınca mesajların düşeceği Mosquitto belgesine dayanır, bizim ölçümümüz değildir.
- **Sert çökme (kill -9) denenmedi.** `autosave_interval 10` ile broker çökerse en çok son ~10 sn kaybolabilir; düzgün kapanışta kayıp yok (S6, `docker compose restart`).
- **Aynı bağlantıda yeniden gönderim yalnızca bir koşulda ölçüldü** (bir mesaj, ~85 sn, Mosquitto 2.1.4).
- **Paho'nun sırasız onaya tepkisi** denenmedi; zaten sıralı gönderiyoruz.
- **Kimlik doğrulama ve TLS yok** (anonim bağlantı, düz metin); U9'da eklenecek.
- **QoS 0 yayıncı** mesajı en iyi çabayla işlenir, kayıpsızlık garantisi yoktur.

### Windows'ta Kafka istemcisi için gereken ayar

Kafka istemcisi Java NIO `Selector` açar. Windows'ta JDK 21 bunun için geçici klasörde bir Unix domain socket kurar; bu makinede
`TEMP` klasörü (`AppData\Local\Temp`) ile bağlantı `Unable to establish loopback connection / Invalid argument: connect` hatasıyla
başarısız oldu, proje içindeki bir klasörle çalıştı. `scripts/run-ingestion.ps1` bu yüzden `-Djdk.net.unixdomain.tmpdir=<proje>\.tmp`
verir. Nedeni (neden o klasör) bilinmiyor; ayrıntı ve ölçümler: `docs/karsilasilan-problemler-notlari.md` P8. U6 ve sonrasında
Kafka tüketicisi, Spring Boot ve Testcontainers aynı sorunla karşılaşabilir; IDE ve Maven çalıştırmalarında aynı özellik gerekir.

## Kaynaklar (belgelerden doğrulandı)

- Paho `MqttAsyncClient.setManualAcks` / `messageArrivedComplete`: https://eclipse.dev/paho/files/javadoc/org/eclipse/paho/client/mqttv3/MqttAsyncClient.html
- Paho `MqttCallback.messageArrived` (istisna fırlatırsa istemci kapanır, yeniden bağlanınca QoS 1 yeniden iletilir; geri çağrı içinde bağlantı kesilmez): https://eclipse.dev/paho/files/javadoc/org/eclipse/paho/client/mqttv3/MqttCallback.html
- OASIS MQTT 3.1.1: §3.1.2 [MQTT-3.1.2-4/-5] (kalıcı oturum), §4.3.2 (QoS 1), §4.4 [MQTT-4.4.0-1] (yeniden iletim), §4.6 [MQTT-4.6.0-2] (PUBACK sırası): https://docs.oasis-open.org/mqtt/mqtt/v3.1.1/os/mqtt-v3.1.1-os.html
- Mosquitto `mosquitto.conf`: https://mosquitto.org/man/mosquitto-conf-5.html
- Kafka producer ayarları (`enable.idempotence`, `delivery.timeout.ms`, `max.block.ms`): https://kafka.apache.org/41/generated/producer_config.html
- KIP-896 (4.0 istemcileri için taban Kafka 2.1): https://cwiki.apache.org/confluence/display/KAFKA/KIP-896%3A+Remove+old+client+protocol+API+versions+in+Kafka+4.0
