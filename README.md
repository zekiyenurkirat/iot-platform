# IoT Veri Toplama ve İzleme Platformu

BSM401 Bilgisayar Mühendisliği Tasarımı projesi. Ayrıntılı bilgi için `docs/` klasörüne bakın.

## Altyapıyı başlatma

Gereksinim: Docker Desktop.

```powershell
docker compose up -d
docker compose ps -a
```

| Servis | Bağlantı (bilgisayardan) |
| --- | --- |
| Mosquitto (MQTT) | `localhost:1883` |
| Kafka | `localhost:9092` (Docker ağı içinden `kafka:19092`) |
| PostgreSQL | `localhost:5433`, veritabanı `iotdb`, kullanıcı `iot` |

`kafka-init` servisi `sensor.readings` topic'ini oluşturup kapanır; `Exited (0)` görmek normaldir.

Durdurmak için `docker compose down`, veritabanı verisini de silmek için `docker compose down -v`.

## Klasörler

`simulator/`, `ingestion-service/`, `processing-service/`, `query-api/`, `load-tests/` henüz boş (sonraki adımlar).
`docs/adr/` mimari karar kayıtları, `docs/test-results/` rapora girecek test çıktıları.
