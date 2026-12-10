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

İşleme servisi, veritabanında V4 göçü (`rejected_messages` tablosu) uygulanmadan **başlamaz** (başlangıçta şema sürümünü denetler).
Yığın açıkken `docker compose up -d` Flyway işini yeniden çalıştırır ve V4'ü uygular (yalnızca tablo ekler; veri silmez, `-v` yok).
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

## Klasörler

`simulator/`, `ingestion-service/` ve `processing-service/` çalışıyor; `query-api/`, `load-tests/` henüz boş (sonraki adımlar).
`docs/adr/` mimari karar kayıtları, `docs/test-results/` rapora girecek test çıktıları.
`db/migration/` Flyway göçleri (veritabanı şeması), `scripts/` yardımcı betikler ve kanıt komutları.
