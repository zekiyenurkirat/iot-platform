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

## Klasörler

`simulator/` ve `ingestion-service/` çalışıyor; `processing-service/`, `query-api/`, `load-tests/` henüz boş (sonraki adımlar).
`docs/adr/` mimari karar kayıtları, `docs/test-results/` rapora girecek test çıktıları.
`db/migration/` Flyway göçleri (veritabanı şeması), `scripts/` yardımcı betikler ve kanıt komutları.
