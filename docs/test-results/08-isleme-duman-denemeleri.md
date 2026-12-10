# İşleme servisi duman denemeleri (U6 geliştirme sırasında, yalıtılmış ortamda)

Bu dosya, işleme servisinin **gerçek Kafka ve gerçek PostgreSQL ile** geliştirme sırasında yapılan denemelerinin kaydıdır. Bunlar
**nihai kanıt değildir**: nihai kanıtlar öğrencinin kendi terminalinde, gerçek tablolarla alacağı çıktılardır
(`docs/screenshots`). Buradaki amaç, kodun gerçek bileşenlerle çalıştığını ve kanıt komutlarının beklenen sonucu vereceğini
önceden görmektir. Sayılar komut çıktılarından alınmıştır; yorumlar ayrı yazılmıştır.

## Ortam ve yalıtım

- **Gerçek tablolara dokunulmadı.** Denemeler ayrı bir geçici PostgreSQL 16 konteynerinde (`iot-smoke-pg`, host portu 5436, veritabanı
  `smokedb`, kendi ağı) yapıldı; şeması gerçek Flyway göçleriyle (V1-V4) kuruldu. Gerçek `iot-postgres` veritabanında deneme sonunda da
  `readings=0`, `flyway_schema_history` 3 satır (V4 henüz uygulanmamış).
- **Gerçek konu ve grup kullanılmadı.** Mesajlar ayrı bir `smoke.u6` konusuna (3 bölüm) yazıldı, tüketici grupları
  `iot-processing-smoke` ve `iot-processing-smoke-b` idi. `sensor.readings` (375 mesaj) ve gerçek `iot-processing` grubu değişmedi
  (grup listesinde yalnızca deneme grupları vardı).
- Servis, `scripts/run-processing.ps1` betiğiyle, `-Xmx256m` ile, jar olarak çalıştırıldı. Mesajlar `scripts`'te olmayan, deneme için
  yazılmış bir üretici betiğiyle (sabit tohumlu, belirli sayıda benzersiz/mükerrer/eşik dışı) ve `kafka-console-producer` ile gönderildi.
- Denemeler geliştirme sırasındaki komut ortamında yapıldı; öğrencinin terminalinde ayrıca tekrarlanmadı.
- **Yapılamayanlar:** servis yalnızca **sert** durduruldu (süreç sonlandırma); gerçek Ctrl+C ile temiz kapanışın özet çıktısı bu
  denemelerde alınmadı (öğrenci alacak). Aynı `eventId`'nin iki işlemde **gerçekten aynı anda** yazılması gösterilemedi (D8).

## Sonuçlar

| No | Deneme | Girdi | Sonuç (ölçülen) |
| --- | --- | --- | --- |
| D1 | İlk açılış, birikmiş mesajlar, mükerrer (bitişik ve gecikmeli), eşik dışı | 400 satır: 300 benzersiz + 100 mükerrer (40 bitişik, 60 gecikmeli); 30 benzersiz mesaj eşik dışı | Servis sayaçları: `alınan=400 kaydedilen=300 mükerrer=100 alarm=30 reddedilen=0 hata=0 toplu_işlem=1 offset_kaydı=1`. Veritabanı: `readings=300`, `benzersiz_event_id=300`, `devices=6`, `alarms=30`; mükerrer satır 0; eşik dışı okuma 30 = alarm 30; eşik içi okumaya alarm 0; bir okumaya birden fazla alarm yok. Kafka: üç bölümde de LAG 0 |
| D2 | Satır başına `received_at` (N9) | D1'deki 300 satır | 300 satırda 298 farklı `received_at`; `received_at − measured_at` en küçük 24,289 sn, en büyük 24,851 sn (grup 0,56 sn'ye yayıldı). İki çift aynı mikrosaniyeye düştü (PostgreSQL `timestamptz` mikrosaniye tutar). Gruptaki tüm satırlar aynı değeri almadı |
| D3 | Canlıyken bozuk girdiler ve yeniden gönderim | 154 satır: 100 benzersiz, 50 mükerrer, 4 bozuk (JSON değil; bozuk bayt içeren JSON; `sensor-001` için çelişen tip; birimi NUL karakterli), ve D1'den ilk 50 mesajın yeniden gönderimi | Toplam sayaçlar: `alınan=604 kaydedilen=400 mükerrer=200 alarm=50 reddedilen=4 hata=2 toplu_işlem=3 geri_dönüş=1`. `readings=400` (=beklenen), `alarms=50`, `rejected_messages=4`. Ret nedenleri: geçersiz JSON; bozuk bayt içeren JSON ("Geçersiz JSON ... 0xfffd": `kafka-console-producer` geçersiz baytı kendisi `U+FFFD` karakterine çevirdi, bu yüzden servise **gerçek geçersiz UTF-8 ulaşmadı**; o kural yalnızca birim testle denendi); `cihaz sensor-001 kayitli tipi TEMPERATURE, mesajdaki tip HUMIDITY`; `veritabani hatasi: ... SQLState=22021 ... invalid byte sequence for encoding` (NUL). Toplu işlem veri hatasıyla geri alındı, kayıtlar tek tek işlendi, sağlam 150 mesaj kaydedildi |
| D4 | Eşiğin her toplu işlemde taze okunması | 20 mesaj değer 45 (üst eşik 50), sonra yalnızca deneme veritabanında üst eşik 40 yapıldı, 20 mesaj daha değer 45 | Eşik 50 iken `alarms` 50'de kaldı; eşik 40 iken 70 oldu (+20). İlk 20 okuma (değer 45) hâlâ alarmsız: **geriye dönük alarm üretilmedi**. Eşik 50'ye geri alındı |
| D5 | **Çökme:** işlem sırasında sert sonlandırma, sonra yeniden başlatma | 22.000 satır: 20.000 benzersiz + 2.000 mükerrer, 2.000 eşik dışı | Servis öldürüldüğünde veritabanında 14.062 satır, grupta toplam LAG 7.593 (bölüm 1: 4.864, bölüm 2: 2.729, bölüm 0: 0). Yeniden başlatma sonrası `readings=20.440` (=440 + 20.000), `benzersiz=20.440` (kayıp yok, çift satır yok), `alarms=2.070` (=70 + 2.000). Yeniden başlatılan servis: `alınan=7.593 kaydedilen=6.378 mükerrer=1.215` (14.062 + 6.378 = 20.440). **Not:** yeniden okunan 7.593 mesaj, öldürme anındaki LAG'a eşit; yani bu denemede "veritabanına yazıldı ama offset kaydedilmedi" penceresi denk gelmedi ve yeniden işleme (replay) görülmedi. Bu durum yalnızca birim testle (aynı eventId sonraki grupta) gösterildi |
| D6 | **Veritabanı kesintisi** | 16.200 satır (15.000 benzersiz + 1.200 mükerrer); işlem sürerken geçici veritabanı `docker stop` ile durduruldu ve ≥20 sn sonra `docker start` | Kapalıyken LAG 15.437 (offset ilerlemedi). Servis logu: `Veritabanı geçici hata verdi; offset ilerletilmedi, 4000 ms sonra aynı 500 kayıt yeniden denenecek ... [SQLState=08001]`, ardından 8000 ms, 16000 ms. Veritabanı gelince LAG 0. `readings=35.440` (=20.440 + 15.000), `benzersiz=35.440`, `alarms=3.599` (=2.070 + 1.529). Servis düşmedi, hata/Exception satırı yok |
| D7 | Kalıcı offset ve bellek | D6 sonrası servis sert öldürülüp yeniden başlatıldı | Yeniden başlatma sonrası ilk sayaç satırı `alınan=0 ... offset_kaydı=0`; `readings` 35.440'ta kaldı (kayıtlı offset'ten devam, yeniden işleme yok). Çalışırken Windows süreç belleği (working set) **141 MB** (`-Xmx256m` yığın sınırıdır; süreç toplamı yığından büyük olur) |
| D8 | İki servis, iki grup, aynı mesajlar, aynı veritabanı | 10.800 satır (10.000 benzersiz + 800 mükerrer); iki grup da aynı mesajları okudu | Grup A: `kaydedilen=10.000 mükerrer=800 alarm=1.008`; grup B: `kaydedilen=0 mükerrer=10.800`. `readings=45.440` (=35.440 + 10.000), `benzersiz=45.440`, `alarms=4.607` (=3.599 + 1.008), çoklu alarm 0, log'da ERROR/Exception yok. **Yorum:** kazanan hep A oldu; bu aynı `eventId`'nin gerçekten eşzamanlı yarışını göstermez (U10'da iş parçacıklı testle yapılacak) |
| D9 | Başlatma korumaları | — | Yanlış parola: `Başlatılamadı: Şema sürümü okunamadı [SQLState=28P01] ... password authentication failed`, çıkış kodu **1**. Parola verilmeden: `DB_PASSWORD zorunlu`, çıkış kodu **2**. Gerçek veritabanına karşı (betik `.env`'den `localhost:5435/iotdb` ayarlarını okudu, yalnızca `SELECT`): `Veritabanı şeması güncel değil (sürüm 3, gereken en az 4). Önce: docker compose up -d`, çıkış kodu **1**; çıktıda parola geçmedi; gerçek veritabanı değişmedi (`readings=0`, `flyway=3`); gerçek Kafka'da işleme grubu oluşmadı |

## Hız hakkında tek gözlem (yük testi DEĞİLDİR)

D5'te yeniden başlatılan servisin yazdığı 6.378 yeni satırın `received_at` değerleri 7,89 sn'ye yayıldı (yaklaşık 800 yeni satır/sn);
aynı sürede 1.215 mükerrer mesaj ve 616 alarm da işlendi. Bu, tek bir gözlemdir: birikmiş mesajlar okunurken, ısınma etkileriyle,
Docker Desktop port yönlendirmesi üzerinden tek bir PostgreSQL'e. Hedef (~1.000 mesaj/sn) için yük testi (k6 ve simülatör) 4. raporda yapılacak;
bu gözlem rapora başarı olarak yazılmaz.

## Denemeler sırasında bulunan konu (sonradan düzeltildi)

D3'te `unit` alanında NUL karakteri olan bir mesaj, o sırada **veri alım servisinin doğrulamasından geçebiliyordu** (`ReadingValidator` `unit` için yalnızca
uzunluğa bakıyordu), ama PostgreSQL metin sütununa NUL yazılamaz (`22021`). İşleme servisi bu mesajı kayıt kayıt ayrıştırıp `rejected_messages`'a yazdı;
yani savunma çalıştı. Bu denemelerden **sonra** `ReadingValidator` düzeltildi: artık böyle bir mesaj veri alım servisinde reddedilir
(`docs/karsilasilan-problemler-notlari.md` P11, `09-dogrulayici-mutasyon-denemeleri.md`). D3 yukarıda, o günkü (düzeltmeden önceki) davranışı kaydeder;
işleme servisinin kendi savunması (veritabanı hatasında ayrıştırma) birim testle (`FakeStore` zehirli kayıt) ve D3 ile hâlâ korunur.
