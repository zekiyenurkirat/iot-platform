# IoT Veri Toplama ve İzleme Platformu

BSM401 Bilgisayar Mühendisliği Tasarımı projesi. Ayrıntılı bilgi için `docs/` klasörüne bakın.

## Altyapıyı başlatma

Gereksinim: Docker Desktop.

Önce gizli değerler için `.env` dosyasını oluşturun (depoya girmez):

```powershell
Copy-Item .env.example .env
```

`.env` içindeki `DEGISTIR` yazan yerlere parola yazın: yalnızca harf ve rakam, en az 12 karakter.

```powershell
docker compose up -d
docker compose ps -a
```

| Servis | Bağlantı (bilgisayardan) |
| --- | --- |
| Mosquitto (MQTT) | `localhost:1883` (`.env`'deki `MQTT_HOST_PORT` ile değişir) |
| Kafka | `localhost:9092` (Docker ağı içinden `kafka:19092`) |
| PostgreSQL | `localhost:5433` (`.env`'deki `POSTGRES_HOST_PORT` ile değişir), veritabanı `iotdb`, kullanıcı `iot` |

**Port çakışması:** Başka bir proje (ya da yerel bir program) aynı host portunu tutuyorsa konteyner portu sessizce yayımlayamayabilir; `docker compose ps -a` çıktısında `1883/tcp` gibi `->` olmayan bir port görürsünüz ve istemciler yanlış servise bağlanır. `.env`'de `MQTT_HOST_PORT` ve `POSTGRES_HOST_PORT` ile farklı bir port seçin; `scripts\run-ingestion.ps1` ve `scripts\run-simulator.ps1` MQTT portunu `.env`'den kendileri okur.

`kafka-init` servisi `sensor.readings` topic'ini oluşturup kapanır; `flyway` işi veritabanı göçlerini (tablolar, eşikler,
kullanıcılar) uygulayıp kapanır. İkisinde de `Exited (0)` görmek normaldir.

Durdurmak için `docker compose down` (Kafka, PostgreSQL ve Mosquitto verisi korunur). Bu verilerin hepsini **silmek** için
`docker compose down -v`. Veritabanı parolası yalnızca veritabanı ilk oluşturulurken okunur; `.env`'de değiştirirseniz
`down -v` gerekir.

## Veri alım servisi (MQTT → Kafka)

Önce `.\mvnw.cmd -B verify` ile jar'ı üretin, yığın açıkken (`docker compose up -d`) çalıştırın:

```powershell
.\scripts\run-ingestion.ps1
```

Gereksinim: `JAVA_HOME` (JDK 21). Ayarlar ortam değişkenleridir (tümü isteğe bağlı; liste için `--help`). Durdurmak için Ctrl+C: servis bekleyen mesajların Kafka onayını bekler ve özeti yazar. Yardımcı betikler: `scripts\kafka-eventid-say.ps1` (Kafka'daki benzersiz `eventId` sayısı), `scripts\gecersiz-mesaj-gonder.ps1` (dört geçersiz mesaj gönderir).

## İşleme servisi (Kafka → PostgreSQL)

İşleme servisi, veritabanında V5 göçü uygulanmadan **başlamaz** (başlangıçta şema sürümünü denetler).
Yığın açıkken `docker compose up -d` Flyway işini yeniden çalıştırır ve eksik göçleri uygular (V5: sütun ve tablo ekler,
`rejected_messages` teklik kısıtını yeniler; veri silmez, `-v` yok).
Sonra:

```powershell
.\mvnw.cmd -B verify
.\scripts\run-processing.ps1
```

Betik veritabanı portunu, adını, kullanıcısını ve parolasını `.env`'den (`POSTGRES_HOST_PORT`, `POSTGRES_DB`, `POSTGRES_USER`,
`POSTGRES_PASSWORD`) okur ve yalnızca java sürecine verir; parolayı ekrana yazmaz. Açıkça verilen `DB_PORT`, `DB_NAME`, `DB_USER`,
`DB_PASSWORD` ortam değişkenleri önceliklidir. Ayarların tamamı için `.\scripts\run-processing.ps1 --help`. İlk çalıştırmada (grubun
kayıtlı offset'i yokken) Kafka'daki birikmiş mesajların hepsi işlenir; sonraki açılışlarda kayıtlı offset'ten devam edilir. Durdurmak için
Ctrl+C. Kanıt sorguları: `Get-Content scripts\u6-kanit.sql | docker exec -i iot-postgres psql -U iot -d iotdb` (yalnızca okur).

İşleme servisinin kanıt testleri (E0-E7; veri silmez, E7'de `docker compose down` çalışır, `-v` yok) tek betiktedir. Alım servisi açık,
işleme servisi ve simülatör kapalı olmalı:

```powershell
.\scripts\u6-kanit-testleri.ps1 -SadeceOnKontrol
.\scripts\u6-kanit-testleri.ps1
.\scripts\u6-kanit-testleri.ps1 -Testler E5,E7
```

U7 ön testleri (T-A, T-B, T-C, T-D1, T-D2; T-D2 ayrı `iotdb_test` veritabanı ister, yoksa çalıştırılmaz):

```powershell
.\scripts\u7-on-testler.ps1 -SadeceOnKontrol
.\scripts\u7-on-testler.ps1 -Testler TA,TB,TC,TD1
```

## Sorgulama API'si (REST + JWT)

Yığın açıkken (`docker compose up -d`):

```powershell
.\mvnw.cmd -B verify
.\scripts\run-query-api.ps1
```

API `http://127.0.0.1:8080`, Swagger UI `http://127.0.0.1:8080/swagger-ui/index.html`. Betik veritabanı ayarlarını ve
`JWT_SECRET`'ı `.env`'den okur, yalnızca java sürecine verir, yazdırmaz. `JWT_SECRET` en az 32 karakter olmalı (bkz.
`.env.example`). Swagger'ı kapatmak için `SWAGGER_ENABLED=false`.

API varsayılan olarak **yalnızca 127.0.0.1**'i dinler: aynı ağdaki başka cihazlar erişemez (U9'a kadar trafik şifresiz).
Ağdan erişim bilerek istenirse `SERVER_ADDRESS` ortam değişkeni verilir (ör. `0.0.0.0`). 8080 başka bir programdaysa betik
hangi programın tuttuğunu söyler ve başlamaz; `$env:SERVER_PORT = '8081'` verip diğer betiklere
`-Adres http://127.0.0.1:8081` ekleyin.

| Uç nokta | Yetki | Açıklama |
| --- | --- | --- |
| `POST /api/auth/login` | herkes | `{"username":"...","password":"..."}` → belirteç (60 dk) |
| `GET /api/devices` | VIEWER, ADMIN | Cihaz listesi |
| `GET /api/devices/{id}/readings` | VIEWER, ADMIN | `from`, `to`, `page`, `size` (en çok 100) |
| `GET /api/devices/{id}/latest` | VIEWER, ADMIN | Ölçüm zamanı en yeni okuma |
| `GET /api/readings` | VIEWER, ADMIN | Son **kaydedilen** okumalar: `deviceId`, `limit` (en çok 200) |
| `GET /api/alarms` | VIEWER, ADMIN | `deviceId`, `from`, `to`, `page`, `size` |
| `GET /api/thresholds` | VIEWER, ADMIN | Eşikler |
| `PUT /api/thresholds/{sensorType}` | ADMIN | `{"minValue":10,"maxValue":50}` |
| `GET /api/duplicates` | VIEWER, ADMIN | Engellenen mükerrerler: `cause` (varsayılan `TEKRAR_GONDERIM`; `HEPSI`), `deviceId`, `page`, `size` |
| `GET /api/stats` | VIEWER, ADMIN | Toplam sayılar; `blockedDuplicates` yalnızca `TEKRAR_GONDERIM` |
| `GET /api/rejected-messages` | ADMIN | İşleme servisinin reddettiği mesajlar |

Veritabanına ulaşılamıyorsa (ör. kapsayıcılar kapalı) API **503** döner; `docker compose up -d` ile yığını açın.

**"Reddedilen" yalnızca işleme servisinin reddettikleridir** (`rejectedByProcessingService` ve `/api/rejected-messages`).
Veri alım servisinin reddettiği geçersiz MQTT mesajları veritabanına yazılmaz; yalnızca onun logundadır.

Mükerrer nedenleri: `TEKRAR_GONDERIM` aynı `eventId` Kafka'ya ikinci kez yazılmış (sensör yeniden göndermiş ya da MQTT
yeniden teslim etmiş); `YENIDEN_OKUMA` aynı Kafka konumu yeniden işlenmiş; `BILINMIYOR` asıl satır V5'ten önce yazılmış.

### Giriş ve parolalar

İki kullanıcı vardır: `admin` (ADMIN) ve `viewer` (VIEWER). Parolaları `.env`'deki `ADMIN_PASSWORD` ve `VIEWER_PASSWORD`
değerleridir. Veritabanı **ilk kurulurken** Flyway'in V3 göçü bu değerlerin BCrypt özetini `users` tablosuna yazar; parolanın
kendisi veritabanında durmaz. Göç bir kez çalıştığı için `.env`'yi sonradan değiştirmek veritabanındaki parolayı
**değiştirmez**.

Parolayı ekrana yazdırmadan giriş (belirteç panoya kopyalanır; Swagger UI'de **Authorize** → Ctrl+V):

```powershell
.\scripts\u8-giris.ps1 -Kullanici viewer
```

Yeni parola belirlemek (gizli giriş; veritabanındaki özet ve `.env` birlikte güncellenir; 12-72 harf/rakam):

```powershell
.\scripts\parola-ayarla.ps1 -Kullanici viewer
```

Swagger'daki `POST /api/auth/login` gövdesine parola yazmak da mümkündür, ama parola ekranda görünür; ekran görüntüsü alırken
yukarıdaki betiği kullanın. Pano ve Swagger'ın gösterdiği `curl` satırı belirteci içerir; paylaşmayın.

### API testleri

API açıkken, simülatör kapalıyken (V5 uygulanmış olmalı; veri silmez, satır eklemez; yalnızca TEMPERATURE eşiğine mevcut
değerleri geri yazar):

```powershell
.\scripts\u8-api-testleri.ps1
```

Gerçek PostgreSQL ile uçtan uca test (API gerekmez; yalnızca `iotdb_test` veritabanına satır ekler):

```powershell
.\scripts\u8-api-testleri.ps1 -Testler Entegrasyon
```

## Kanıt betiklerinin sonuç klasörleri

`u6-kanit-testleri.ps1` ve `u7-on-testler.ps1` sonuçlarını `docs/test-results/u6-loglar/v5-sonrasi` ve
`u7-loglar/v5-sonrasi` klasörlerine yazar; var olan `sonuc.txt` dosyasının üzerine yazmaz (`sonuc-2.txt`, ...). Üst
klasördeki eski dosyalar U6 ve U7 adımlarının kanıtıdır.

## Web arayüzü (izleme paneli)

Gereksinim: Node.js 24 (ya da 22.22+). Yığın, işleme servisi ve API açıkken:

```powershell
cd web-ui
```

```powershell
npm ci
```

Sunum (derlenmiş sürüm, CSP başlığıyla):

```powershell
npm run build
```

```powershell
npm run preview
```

Geliştirirken `npm run dev`. Adres her ikisinde de **http://localhost:5173** (API yalnızca bu kaynağa CORS izni verir;
`127.0.0.1:5173` ile açılmaz). API başka bir adresteyse derlemeden önce `$env:VITE_API_URL`. Testler: `npm test`.

Giriş `admin` ya da `viewer` ile; "Reddedilenler" sekmesi yalnızca `admin`'de görünür. Panel 3 saniyede bir yenilenir; API ya
da veritabanına ulaşılamazsa üstte uyarı çıkar ve bağlantı gelince kalkar.

**Demo (canlı sayılar):** veri alım servisi, işleme servisi, API ve arayüz açıkken:

```powershell
.\scripts\run-simulator.ps1 --count=3000 --rate=20 --duplicate-rate=0.3 --anomaly-rate=0.05
```

Yaklaşık 150 saniye sürer; veritabanına gerçek satır ekler.

## Klasörler

`simulator/`, `ingestion-service/`, `processing-service/` ve `query-api/` çalışıyor; `load-tests/` henüz boş (sonraki adım).
`docs/adr/` mimari karar kayıtları, `docs/test-results/` rapora girecek test çıktıları.
`web-ui/` izleme paneli (TypeScript + Vite).
`db/migration/` Flyway göçleri (veritabanı şeması), `scripts/` yardımcı betikler ve kanıt komutları.
