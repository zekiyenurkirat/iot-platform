# ADR-0001: Altyapı servislerinin seçimi ve yapılandırması

- Durum: Kabul edildi

## Bağlam

Platform üç altyapı servisine ihtiyaç duyar: sensörlerden mesaj alan bir MQTT broker, mesajları
dayanıklı biçimde taşıyan bir olay akışı katmanı ve kalıcı depolama. Geliştirme bir MSI dizüstü
bilgisayarda (Docker'a ayrılan bellek ~8 GB) yapılacağı için servisler hafif olmalıdır.

## Kararlar

### 1. MQTT broker: Eclipse Mosquitto
- **Neden:** IoT için tasarlanmış hafif bir broker (çalışırken ~3 MB bellek). Kurulumu tek yapılandırma dosyası.
- **Alternatifler:** EMQX ve HiveMQ daha ölçeklenebilir (kümeleme) ama çok daha ağır ve bu projenin
  kapsamı için gereksiz karmaşıklık getirir.
- **Not:** `allow_anonymous true` yalnızca geliştirme içindir; güvenlik aşamasında parola dosyası ve ACL eklenecek.

### 2. Olay akışı: Apache Kafka, KRaft modu, tek broker
- **Neden:** Mesajları diske yazıp tüketicinin hızından bağımsız tutar. Böylece işleme servisi yavaşlasa
  veya durup yeniden başlasa mesaj kaybolmaz. Tüketici grubu ile ileride yatay ölçeklenebilir.
- **KRaft:** Kafka'nın kendi yönetim katmanı. ZooKeeper'ı ayrı bir servis olarak çalıştırmaya gerek kalmaz;
  bellek tasarrufu sağlar ve tek komutla kalkmayı kolaylaştırır.
- **Alternatifler:** RabbitMQ (mesaj kuyruğu, tekrar okuma ve olay geçmişi yok), doğrudan MQTT'den
  veritabanına yazmak (arada tampon olmadığı için yük altında kayıp riski).
- **İmaj:** Resmî `apache/kafka` imajı. Bitnami imajları 2025'te ücretli/legacy modele geçtiği için tercih edilmedi.
- **Topic:** `sensor.readings`, 3 partition. Aynı sensörün mesajları aynı partition'a düşsün diye ileride
  `deviceId` mesaj anahtarı olacak; 3 partition, tüketici grubunda en fazla 3 paralel işleyiciye izin verir.
  Replikasyon faktörü tek broker nedeniyle 1 (üretim ortamında 3 olurdu).
- **Otomatik topic oluşturma kapalı:** Yanlış yazılmış bir isimle sessizce yeni topic açılmasını önler.

### 3. Veritabanı: PostgreSQL 16
- **Neden:** `UNIQUE` kısıt ve `INSERT ... ON CONFLICT DO NOTHING` ile mükerrer kayıt önleme (projenin ana iddiası)
  doğrudan veritabanı seviyesinde, atomik olarak çözülür. Flyway ve Spring ile olgun entegrasyonu var.
- **Alternatifler:** TimescaleDB (zaman serisine özel, ama ek kurulum; veri hacmimiz için gereksiz),
  MongoDB (şemasız; benzersizlik ve ilişkisel sorgular için PostgreSQL daha uygun).
- **Port:** Dizüstü bilgisayarda yerel PostgreSQL 15 zaten 5432'de çalıştığı için Docker'daki
  PostgreSQL dışarıya **5433** portundan açıldı (konteyner içinde yine 5432).

### 4. Hepsi Docker Compose ile
- **Neden:** `docker compose up -d` ile tüm altyapı tek komutla, aynı sürümlerle ayağa kalkar; rapor ve savunma
  sırasında tekrarlanabilirlik sağlar.
- **Bellek:** Kafka JVM'i `-Xmx512m` ile sınırlandı.

> **U5 notu:** Host portu artık sabit değil, `.env`'deki `POSTGRES_HOST_PORT` (varsayılan 5433) ve Mosquitto için `MQTT_HOST_PORT`
> (varsayılan 1883) ile belirlenir. Bu makinede `akilli-ev` projesi 5433 ve 1883'ü tuttuğu için `.env`'de 5435 ve 1884 kullanılıyor
> (`docs/karsilasilan-problemler-notlari.md` P10, `docs/degisiklik-yonetimi-notlari.md` DY-7). Konteyner içindeki portlar değişmedi.
