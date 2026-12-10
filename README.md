# IoT Veri Toplama ve İzleme Platformu

BSM401 Bilgisayar Mühendisliği Tasarımı projesi. Ayrıntılı bilgi için `docs/` klasörüne bakın.

## Başlatma

Gereksinim: Docker Desktop ve Git for Windows (openssl için). Servisleri bilgisayarda ayrıca çalıştırmak ya da testler
için JDK 21 (`JAVA_HOME`) de gerekir.

### Bir kereye özgü hazırlık

**1. Ayar dosyası** (`.env`, depoya girmez):

```powershell
Copy-Item .env.example .env
```

`.env` içindeki `DEGISTIR` yazan yerlere parola yazın (yalnızca harf ve rakam, en az 12 karakter). Eksik parolaları
rastgele üretip eklemek için: `.\scripts\env-u9-ekle.ps1` (değerleri ekrana yazmaz).

**2. Sertifikalar** (projenin kendi CA'sı; `certs\` klasörü depoya girmez):

```powershell
.\scripts\generate-certs.ps1
```

Yenilemek için önce brokeri durdurun (`docker compose stop mosquitto`), sonra `-Yenile` verin; eski dosyalar silinmez,
`certs\eski-<sıra>\` altına taşınır.

**3. CA'yı Windows güven deposuna ekleyin** (tarayıcının HTTPS API'ye bağlanması için). Windows onay penceresi açar;
parmak izini `certs\ca.crt` ile karşılaştırın. CA, ad kısıtlamasıyla **yalnızca `localhost`, `mosquitto` ve `127.0.0.1`**
için sertifika verebilir:

```powershell
certutil -user -addstore Root certs\ca.crt
```

Proje bitince **kaldırın**:

```powershell
certutil -user -delstore Root "IoT Platform Yerel CA 2"
```

### Tek komutla ayağa kaldırma

```powershell
docker compose up -d
```

İlk çalıştırmada imajlar derlenir (birkaç dakika; temel imajlar ve paketler iner). Kod değişince `--build` ekleyin.

| Servis | Bağlantı (yalnızca bu bilgisayardan) |
| --- | --- |
| Web arayüzü | `http://localhost:<WEB_HOST_PORT>` (örnek 5173) |
| Sorgulama API'si (**HTTPS**) | `https://127.0.0.1:<API_HOST_PORT>` (örnek 8443); Swagger: `/swagger-ui/index.html` |
| Mosquitto (MQTT, **TLS**) | `localhost:<MQTT_HOST_PORT>` (örnek 8883); kullanıcı adı ve parola zorunlu |
| Kafka | `localhost:9092` (Docker ağı içinden `kafka:19092`); şifresiz |
| PostgreSQL | `localhost:<POSTGRES_HOST_PORT>` (örnek 5435); parola zorunlu, bağlantı şifresiz |
| Veri alım ve işleme servisleri | port yayımlamaz |

Portların varsayılanı **yoktur**: `.env`'de eksikse compose açık bir hatayla durur. Bütün portlar `127.0.0.1`'e bağlıdır.

Bir kez çalışıp kapanan işler (`Exited (0)` normaldir): `kafka-init`, `db-roles`, `flyway`. Durdurmak için
`docker compose down` (veri korunur). `docker compose down -v` bütün verileri **siler**.

**Sanal sensör verisi** (simülatör compose'da, istenince çalışır; veritabanına gerçek satır ekler):

```powershell
docker compose run --rm simulator --count=1000 --rate=20 --duplicate-rate=0.1
```

İşleme servisini çoğaltmak: `docker compose up -d --scale processing=3`.

**Kabul testi** (yığın açıkken; uçtan uca bölümü 500 satır ekler, `-SatirEklemeden` ile atlanır):

```powershell
.\scripts\u11-compose-testleri.ps1
```

### Servisleri bilgisayarda çalıştırmak (geliştirme ve U6-U8 betikleri)

Compose'daki kopyalar açıkken ikinci bir kopya başlatılamaz (aynı MQTT kimliği, aynı tüketici grubu); betikler bunu
söyleyip durur. Önce ilgili servisi durdurun:

```powershell
docker compose stop ingestion processing query-api
```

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

API `https://127.0.0.1:8443`, Swagger UI `https://127.0.0.1:8443/swagger-ui/index.html`. **Yalnızca HTTPS**; veritabanına
en az yetkili `iot_api` rolüyle bağlanır. Betik parolaları `.env`'den, anahtar deposunu `certs\`'ten okur ve yalnızca java
sürecine verir. `JWT_SECRET` en az 32 karakter olmalı. Swagger'ı kapatmak için `SWAGGER_ENABLED=false`.

API varsayılan olarak **yalnızca 127.0.0.1**'i dinler. 8443 başka bir programdaysa betik söyler ve başlamaz;
`$env:SERVER_PORT = '8444'` verip diğer betiklere `-Adres https://127.0.0.1:8444` ekleyin.

Aynı kullanıcı adıyla art arda **5 yanlış** girişten sonra 60 saniye **429** döner (`LOGIN_MAX_FAILURES`,
`LOGIN_LOCK_SECONDS`).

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

## Güvenlik testleri (U9)

Yığın ve API açıkken, CA güven deposundayken (veri silmez, satır eklemez; `viewer`'ı yaklaşık 1 dakika engeller):

```powershell
.\scripts\u9-guvenlik-testleri.ps1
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

## Otomatik testler (U10)

Docker Desktop açık olmalı. Testler kendi tek kullanımlık PostgreSQL, Kafka ve Mosquitto kapsayıcılarını açar
(Testcontainers); yığındaki veritabanına ve brokera bağlanmaz.

```powershell
.\mvnw.cmd -B test
```

Yalnızca birim testler (Docker gerekmez):

```powershell
.\mvnw.cmd -B test "-DexcludedGroups=entegrasyon"
```

Test kapsayıcıları yalnızca `127.0.0.1`'e bağlanır ve testler bitince silinir. Testcontainers'ın temizlik yardımcısı
Ryuk **kapalıdır** (kök `pom.xml`; neden: ADR-0012). Testi IDE'den çalıştırırken çalıştırma yapılandırmasına
`TESTCONTAINERS_RYUK_DISABLED=true` ortam değişkenini ekleyin; eklemezseniz test, kapsayıcı açmadan bunu söyleyip durur.

**Test zorla kesilirse** (pencere kapatma, görevi sonlandırma) test kapsayıcıları çalışır durumda kalabilir. Yalnızca
`org.testcontainers=true` etiketli olanları listeleyin:

```powershell
docker ps -a --filter "label=org.testcontainers=true" --format "table {{.Names}}\t{{.Image}}\t{{.Status}}"
```

Silin (liste boşsa hiçbir şey yapmaz):

```powershell
docker ps -aq --filter "label=org.testcontainers=true" | ForEach-Object { docker rm -f $_ }
```

`iot-platform` ve `akilli-ev` kapsayıcıları bu etiketi taşımaz, komut onlara dokunmaz. Bilgisayardaki **başka** bir
projenin o anda çalışan Testcontainers testleri de aynı etiketi taşır; öyle bir test sürüyorsa bitmesini bekleyin.

## Klasörler

`simulator/`, `ingestion-service/`, `processing-service/` ve `query-api/` çalışıyor; `load-tests/` henüz boş (sonraki adım).
`docs/adr/` mimari karar kayıtları, `docs/test-results/` rapora girecek test çıktıları.
`web-ui/` izleme paneli (TypeScript + Vite).
`db/migration/` Flyway göçleri (veritabanı şeması), `scripts/` yardımcı betikler ve kanıt komutları.
