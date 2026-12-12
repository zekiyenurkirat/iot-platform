# Değişiklik Günlüğü

Sürümler Git etiketleridir. Tasarımdan sapmaların gerekçeleri `docs/adr/` ve `docs/degisiklik-yonetimi-notlari.md` içindedir.

## v0.13

### Eklendi
- `GET /api/alarm-events`: art arda gelen eşik dışı okumaları "olay" olarak özetler (yalnızca okuma; göç yok).
- Web panelinde "Alarm olayları" sekmesi (AKTİF / TEMİZLENDİ); yalnızca sekme açıkken sorgulanır.
- `scripts/demo.ps1 -Olay` ve `-Temizle`.
- ADR-0015, DY-23.
- ZAP yineleme taraması (`docs/test-results/u12c-zap/`): yeni uçta bulgu yok.

### Sınırlar
- Alarm olayları en son 5000 alarm kaydından hesaplanır (16,5 milyon okumada en çok 320 ms; sınırsız 51-62 sn).
- `mvn test` 515 test, arayüz testleri 66, U8 API 77/77, U9 42/42.

### Düzeltildi
- Kabul testinde bulunan kusur: geçersiz girdide 400 açıklaması İngilizce ve genel ("Validation failure") idi; artık
  Türkçe ve yanlış alanı söyler.
- Kabul testi 125-133b (`docs/test-results/u12c-alarm-olaylari/`).

## v0.12

### Eklendi
- Web panelinde "Eşikler" sekmesi: `VIEWER` görür, `ADMIN` onay vererek değiştirir; arayüz testleri 41'den 62'ye.
- `scripts/demo.ps1`: demo simülatörünü tek komutla çalıştırır, çalıştırdığı komutu ekrana yazar (`-Yardim`).
- DY-22.

### Değişti
- "Eşik güncellendi" log satırı eski ve yeni sınırları yazar (`TEMPERATURE 10–50 → 10–55, kullanıcı=admin`).
- `mvn test` 482 test (eşik logu ve eşzamanlı güncelleme testi eklendi).

### Düzeltildi
- Kabul testinde bulunan kusur: eşik onay penceresi açıkken önceki hata mesajı ekranda kalıyordu.
- UC7 arayüzden yapıldı (görüntüler 116-123); kusurun düzeltildiği 124 ile doğrulandı.

## v0.11

### Eklendi
- U12 kabul testi: 2. raporun Tablo 3.3'ündeki UC3-UC7 yedi senaryo olarak sınandı, yedisi de beklenen sonucu verdi.
  Sonuçlar `docs/test-results/u12-kabul/kabul-sonuc.md`, görüntüler 99-113.
- Alarm demosu (600 okuma, 32 alarm) veritabanından doğrulandı, görüntüler 114-115.
- U12 sözlü sınav notları.

## v0.10

### Eklendi
- U11b yük ve ölçeklenebilirlik ölçümü: `load-tests/u11b-yuk.ps1` (ayrı compose projesinde, demo verisine dokunmadan),
  `load-tests/u11b-grafik.py`, `docker-compose.yuk.yml` (COMMIT zamanı kaydı).
- Sonuçlar `docs/test-results/u11b-yuk/`: `ozet.md`, `ozet.csv`, `degerlendirme.md`, grafikler. 1000 mesaj/sn karşılandı
  (kayıp 0, çift 0); 3000 mesaj/sn'ye kadar tek işleme örneğiyle hız tutturuldu; 3 örnekle boşaltma yaklaşık 2,4 kat hızlı.
- DY-21, P27, P28.

## v0.9.1

### Düzeltildi
- 72 baytı aşan parolada BCrypt yalnızca ilk 72 baytı karşılaştırıyordu; giriş artık 400 döner.
- Web arayüzü girişte 400 için "sunucu hatası" yerine nedeni yazar; parola kutusu sınırı 73 karakter.

### Eklendi
- `flyway` açılışında kullanıcı parolaları için 72 bayt denetimi.
- U11c ZAP görüntüleri (96-98).

## v0.9

### Eklendi
- OWASP ZAP güvenlik taraması (`u11c-zap-taramasi.ps1`, `docker-compose.zap.yml`), sonuçlar ve bulgular (U11c).
- Bozuk girdi testleri (gerçek PostgreSQL ile).

### Düzeltildi
- `deviceId` ve kullanıcı adında boş bayt 500 döndürüyordu; artık 400.

### Değişti
- `deviceId` alan uçlar cihaz adı kuralına uymayan değeri (boş dahil) 400 ile reddeder.

## v0.8

### Eklendi
- Bütün uygulama compose'da: alım, işleme, API, web arayüzü (nginx) ve simülatör; tek komutla başlatma (U11).
- Kapsayıcı bellek sınırları; `u11-compose-testleri.ps1`; `API_HOST_PORT`, `WEB_HOST_PORT`.

### Değişti
- Yeni CA `IoT Platform Yerel CA 2` (ad kısıtında `mosquitto`); eskisi güven deposundan kaldırılmalı.
- Betikler compose'daki uygulama servisleri çalışırken ikinci kopya başlatmaz.

## v0.7

### Eklendi
- Testcontainers ile entegrasyon testleri: şema, mükerrer akışı, eşzamanlı iki servis, gerçek brokerla alım servisi ve
  simülatör, gerçek veritabanıyla 401/403 (U10).
- `test-support` modülü.

### Değişti
- Veritabanı testleri `iotdb_test` yerine tek kullanımlık kapsayıcıda çalışır; atlanan test kalmadı.
- `mvn test` artık Docker ister.
- Testcontainers'ın Ryuk yardımcısı kapalı (portu ağa açıktı).

## v0.6

### Eklendi
- TLS: yerel CA (yalnızca localhost ve 127.0.0.1), MQTT 8883 (kullanıcı adı/parola, konu yetkisi), HTTPS API 8443 (U9).
- Girişte deneme sınırı: 5 yanlış denemede 60 sn 429.
- En az yetkili veritabanı rolleri (`iot_flyway`, `iot_processing`, `iot_api`) ve V6 yetkileri.
- `generate-certs.ps1`, `env-u9-ekle.ps1`, `u9-guvenlik-testleri.ps1`.

### Değişti
- Port varsayılanları kaldırıldı; yayımlanan portlar yalnızca 127.0.0.1. Şifresiz 1883 ve HTTP kapatıldı.
- Kapsayıcıların boş klasörleri bellekte bağlanır; `down`/`up` artık adsız disk bırakmaz.
- `u9-guvenlik-testleri.ps1` ve `u8-api-testleri.ps1`: `-IlkKalandaDur`.

## v0.5

### Eklendi
- Web izleme paneli (`web-ui/`, sade TypeScript + Vite): giriş, özet kartları, son kaydedilen okumalar, alarmlar, engellenen mükerrerler, reddedilenler (yalnızca ADMIN), otomatik
  yenileme ve kesinti uyarısı (U8b).

## v0.4

### Eklendi
- Sorgulama API'si: JWT girişi, ADMIN/VIEWER rolleri, cihaz, okuma, alarm ve eşik uç noktaları, Swagger UI, CORS (U8); API varsayılan olarak yalnızca 127.0.0.1'i dinler.
- Veritabanına ulaşılamıyorsa API 500 değil 503 döner.
- Belirteçsiz açık yollar yalnızca giriş ve Swagger (`/.well-known`, `/error`, `/logout` kapatıldı).
- Engellenen mükerrerlerin kaydı (`duplicate_events`, V5) ve `GET /api/duplicates`, `/api/stats`, `/api/rejected-messages`.
- Betikler: `run-query-api.ps1`, `u8-giris.ps1`, `parola-ayarla.ps1`, `u8-api-testleri.ps1`.

### Düzeltildi
- Konu yeniden yaratılınca yeni reddedilen mesajın tabloya girmemesi (P13): teklik anahtarında Kafka kayıt zamanı.

## v0.3

### Eklendi
- U7 ön testleri için `scripts/u7-on-testler.ps1` ve gerçek PostgreSQL ile eşzamanlı mükerrer testi.

### Değişti
- Kanıt betiklerinin ortak işlevleri `scripts/kanit-ortak.ps1` dosyasında.

### Düzeltildi
- Tabloya eklenmeyen reddedilen mesaj "yazıldı" diye loglanmıyor; ayrı sayaçta görünüyor (P13).

## v0.2

### Eklendi
- Sensör simülatörü: ayarlanabilir sensör sayısı, hız, mükerrer ve anomali oranı; MQTT 3.1.1, QoS 1 (U3).
- Veritabanı şeması Flyway ile: eşikler, cihazlar, okumalar (`event_id` UNIQUE), alarmlar, kullanıcılar (U4).
- Veri alım servisi: MQTT → doğrulama → Kafka; MQTT onayı Kafka onayından sonra, idempotent producer (U5).
- İşleme servisi: Kafka → PostgreSQL; `ON CONFLICT DO NOTHING` ile mükerrer önleme, eşik alarmı, offset veritabanı COMMIT'inden sonra (U6).
- `rejected_messages` tablosu (V4): işlenemeyen mesajlar nedeniyle birlikte saklanır (U6).
- U6 kanıt testlerini otomatik yapan `scripts/u6-kanit-testleri.ps1`.

### Değişti
- `MqttConnectionSettings`, `Backoff` ve `LogSanitizer` ortak modüle taşındı.
- PostgreSQL ve Mosquitto host portları `.env` ile ayarlanabilir (başka bir projeyle port çakışması).

### Düzeltildi
- `unit` alanında kontrol karakteri (ör. NUL) doğrulamadan geçiyor, veritabanı reddediyordu; artık doğrulamada reddedilir.

## v0.1

### Eklendi
- Docker Compose altyapısı (Mosquitto, Kafka, PostgreSQL).
- Maven çok modüllü iskelet, ortak mesaj modeli ve şema doğrulaması (U2).
