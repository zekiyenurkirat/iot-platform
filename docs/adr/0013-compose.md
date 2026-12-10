# ADR-0013: Bütün sistem Docker Compose'da (U11)

- Durum: Kabul edildi

## Bağlam

2. rapor N7: bütün sistem tek komutla (`docker compose up`) ayağa kalkmalı; N6: her JVM sınırlı, sistem Docker'ın
kullanabildiği yaklaşık 7,6 GiB belleğe sığmalı. U10 sonunda yalnızca altyapı compose'daydı; uygulamalar bilgisayarda
betiklerle çalışıyordu.

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Java imajları | Tek çok aşamalı `Dockerfile`: Maven ile derleme, `eclipse-temurin:21-jre` ile çalışma; root olmayan kullanıcı | Bilgisayarda derlenmiş jar'ı kopyalamak | `up` öncesi ayrı komut gerekirdi (N7) |
| İmaja ne girer | `.dockerignore` izin listesi | Dışlama listesi | `.env` ya da `certs/` unutulursa imaja girerdi |
| Web arayüzü | Vite çıktısı `nginx` ile; API'ye vekillik yok | API'nin statik dosya sunması; ters vekil | API'ye yeni açık yol; ek yapılandırma |
| Adresler | Arayüz `http://localhost:<WEB_HOST_PORT>`, API `https://127.0.0.1:<API_HOST_PORT>`; CORS yalnızca arayüz kaynağı, CSP `connect-src` yalnızca `https://127.0.0.1:*` | Tek köken (vekil) | Yukarıdaki |
| Portlar | Hepsi `.env`'den, yalnızca `127.0.0.1`; varsayılan yok | Sabit port | Kural: yanlış projeye bağlanma (P10) |
| Sertifika | Yeni CA `IoT Platform Yerel CA 2`; ad kısıtı `localhost`, `mosquitto`, `127.0.0.1`. `mosquitto` yalnızca broker sertifikasında | Ağ ad alanını paylaşıp `localhost` kullanmak | Kırılgan; Kafka'ya erişim de karışırdı |
| İşleme servisi | Sabit `container_name` yok | Sabit ad | `--scale processing=3` yapılamazdı (U11b) |
| Simülatör | `sim` profilinde compose servisi: `docker compose run --rm simulator ...` | Bilgisayarda çalıştırmak | U11b'de gecikme için tek saat |
| Bellek | JVM `-Xmx256m`; sınırlar: mosquitto 128 MB, kafka 1 GB, postgres 512 MB, alım ve işleme 384 MB, API 512 MB, arayüz 64 MB, simülatör 384 MB | Sınır koymamak | N6 |
| Gizli değerler | `.env` → yalnızca ilgili servisin ortamı; sertifika dosyaları salt okunur bağlanır | Docker secrets (Swarm) | Tek makine için fazla |

## Doğrulama

`scripts/u11-compose-testleri.ps1` (sonuçlar `docs/test-results/u11-loglar/`):

- Mevcut verili yığında 39/39 (satır eklemeden); boş disklerle ayrı projede (`-p iot-temiz`) 40/40: 6 göç sıfırdan,
  simülatörden 500 benzersiz → 500 satır, 46 mükerrer kaydı.
- Boşta ölçülen toplam bellek 756-801 MiB (yük altında ölçülmedi).
- İmajlarda yalnızca `app.jar`.
- U9 güvenlik testleri compose'daki servislerle ve yeni CA ile 42/42.

İlk çalıştırmada (`sonuc.txt`) 6 kontrol betik hatasından kaldı: kapsayıcılar compose projesine bakılmadan aranıyordu.

## Bilinen sınırlamalar

1. "Tek komut" bir kereye özgü hazırlığı (`.env`, `generate-certs.ps1`, CA'nın güven deposuna eklenmesi) içermez.
2. Parolalar kapsayıcı ortam değişkenidir: Docker'a erişebilen biri `docker inspect` ile okuyabilir.
3. Alım ve işleme servislerinin sağlık denetimi yok (HTTP ucu yok); `restart: unless-stopped` ve loglar.
4. Temiz ortam denemesinde imajlar önceden derlenmişti; derleme ayrı olarak ölçüldü (yaklaşık 6 dk, bir kez).
5. `mosquitto` adı bilgisayardan çözülmez; bilgisayardaki betikler `localhost` ile bağlanır.
