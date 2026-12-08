# ADR-0005: Kafka verisi kalıcı diskte, sabit küme kimliği (U4)

- Durum: Kabul edildi

## Bağlam

Raporlarda "Kafka mesajları diskte tutar" deniyor. Başlangıçtaki compose'ta Kafka'nın kalıcı diski yoktu: veri
konteynerin içindeki `/tmp/kraft-combined-logs` dizinindeydi ve konteyner silinince (`docker compose down`) giderdi.
PostgreSQL'in `pgdata` diski vardı, Kafka'nın yoktu. Rapordaki cümle, `down` sonrasında da doğru olmalı.

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Kalıcılık | Adlandırılmış volume `kafkadata`, `/var/lib/kafka/data` dizinine bağlı; `KAFKA_LOG_DIRS=/var/lib/kafka/data` | Bind mount (`./kafka-data`) | Windows'ta dosya izin sorunları (Kafka `appuser`, uid 1000) ve depo klasörünü kirletir |
| Hiç volume yok (eski durum) | — | Mevcut durum | Rapordaki "diskte tutar" cümlesiyle çelişir |
| KRaft küme kimliği | Sabit `CLUSTER_ID: YczqAathQE2unjhkJiX0Vw` (`kafka-storage.sh random-uuid` ile üretildi) | İmajın varsayılan kimliği | İmajın varsayılanı herkesle ortak, projeye özel değil; açıkça tanımlı ve belgeli olsun |

Disk üzerindeki `meta.properties` dosyası küme kimliğini taşır. Kimlik değişirse Kafka eski diski tanımaz
(`Invalid cluster.id`). Kimlik gizli değildir. Değiştirmek diski silmeyi gerektirir.

`docker compose down` diskleri korur; `docker compose down -v` hem Kafka hem PostgreSQL verisini **siler**.

## Ölçüm

Ayrı bir deneme topic'ine (`test.kalicilik`; `sensor.readings` kirlenmesin diye) 3 mesaj yazıldı:

| Adım | Sonuç |
| --- | --- |
| `down` öncesi okuma (`--from-beginning`) | `mesaj-1`, `mesaj-2`, `mesaj-3`; `Processed a total of 3 messages` |
| `docker compose down` (`-v` yok) | Konteynerler silindi; `iot-platform_kafkadata` ve `iot-platform_pgdata` diskleri durdu |
| `docker compose up -d` sonrası okuma | Aynı 3 mesaj; `Processed a total of 3 messages` |
| Küme kimliği (`meta.properties`) | `YczqAathQE2unjhkJiX0Vw`, değişmedi |
| `sensor.readings` topic'i | Duruyor (`kafka-init` `--if-not-exists` kullandığı için tekrar çalışması zararsız) |
| PostgreSQL | `down`/`up` sonrası `users` 2, `thresholds` 3, göç sayısı 3; Flyway "yapılacak göç yok" dedi |

Deneme topic'i ölçümden sonra silindi.

## Sınırlamalar

- **"Diskte tutar" mesajlar sonsuza dek kalır demek değildir.** İmajdaki varsayılan saklama süresi 168 saattir
  (`log.retention.hours=168`); süre dolan kayıtlar silinir. Bu ayar değiştirilmedi.
- **Tek broker, replikasyon 1.** Disk kaybolursa (`down -v`, disk arızası) veri kaybolur; yedek kopya yoktur.
- **Eski (diski olmayan) davranış ölçülmedi.** Konteyner silinince verinin gideceği yapılandırmadan bellidir
  (veri konteynerin geçici dizinindeydi) ama o durumda ayrıca mesaj yazıp kaybolduğunu denemedik.
- **Tüketici konumları (offset'ler).** `__consumer_offsets` dizinleri de aynı kalıcı diskte (görüldü), bu yüzden
  işleme servisinin kaldığı yerin yeniden başlatmada korunması beklenir. Bu U6'da bir tüketici grubuyla sınanacak.
