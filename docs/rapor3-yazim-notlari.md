# 3. ara rapor yazım notları

Bu dosya, 3. ara rapor yazılırken dikkat edilecek noktaları toplar. 1. ve 2. rapor SABİS'e yüklendiği için **değiştirilmez**;
düzeltmeler 3. raporun güncel metin ve şekillerinde yapılır. Raporlara yalnızca gerçekten yapılmış ve kanıtı olan şeyler yazılır.

## Gantt şeması: İP numaraları

- **Sorun:** 1. ve 2. raporun Gantt şemasında `İP10` numarası **iki satırda** geçiyor: `İP10 Ara raporlar (1-4)` ve
  `İP10 Final raporu ve savunma` (`docs/raporlar/rapor1.py` 310–311. satırlar, `docs/raporlar/rapor2.py` 485–486. satırlar).
  1. raporun metni de çalışmanın "on iş paketine" ayrıldığını söylüyor (`rapor1.py` 292. satır).
- **3. raporda yapılacak:** Güncel Gantt'ta final satırı `İP11 Final raporu ve savunma` olur ve iş paketi sayısı **11** yazılır
  (`İP10 Ara raporlar (1-4)` kalır). Tablodaki paketler: İP1 Altyapı kurulumu, İP2 Analiz ve tasarım, İP3 Sensör simülatörü,
  İP4 Veri alım servisi, İP5 İşleme servisi ve veritabanı, İP6 Sorgulama API'si ve JWT, İP7 Birim/entegrasyon testleri,
  İP8 Güvenlik testleri, İP9 Yük testi, İP10 Ara raporlar (1-4), İP11 Final raporu ve savunma.
- **Değişiklik Yönetimi'ne de girer:** 1. ve 2. rapordaki numaralandırma hatası, 3. raporda düzeltildi.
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
| CLAUDE.md U5 kanıtı | `37-u5-kcc-ham-kafka-console-consumer.png` | ham `kafka-console-consumer` (`--max-messages 5`, `print.key=true`): anahtar `sensor-003`, JSON değer, `Processed a total of 5 messages` |

## Eksik kanıtlar (raporda iddia edilmez ya da tamamlanır)

- **K-E, K-F:** `docker compose stop kafka`, `docker compose start kafka` ve `docker compose restart mosquitto` komutlarının
  kendi çıktıları ve bu aşamalardaki simülatör çalıştırmaları ekran görüntüsü olarak yok; olaylar yalnızca servis loglarından
  ve sayılardan çıkarılıyor. [YAPILACAK: istenirse bu komutların görüntüsü eklenir.]
- **33 numaralı görüntü** üstten kırpık: `Kafka yazımı başarısız, mesaj ONAYLANMADI` satırı görünmüyor, yalnızca ardından gelen
  `Bağlantı yenileniyor` görünüyor. Bu satırın görüntüsü **bulunamadı**; kanıt olarak sayaçlar kullanılır (`kafka_hatası=1`,
  `bekleyen=1`, `gönderilen_onay=100`: onay verilmedi) ve `Bağlantı yenileniyor`. Satırın kendisi yalnızca geliştirme sırasındaki
  duman denemesinde görüldü (ADR-0006, S5); raporda bu satır alıntılanmaz, öğrencinin kanıtına dayanılır.
- **CLAUDE.md'deki "kafka-console-consumer çıktısı":** tamamlandı, doğrudan komutun çıktısı `37-...` olarak eklendi.
- **Birim testle korunmayan kurallar:** `setManualAcks(true)`, abonelik QoS 1 ve yenileme isteğinin nesil kontrolü (ADR-0006,
  `docs/test-results/06-ingestion-mutasyon-denemeleri.md` M21-M23). Duman testleri ve K-C, K-E kanıtları bunları gösterir; otomatik
  test U10'da (Testcontainers) yazılacak.
