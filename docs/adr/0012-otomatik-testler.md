# ADR-0012: Otomatik testler: Testcontainers ile entegrasyon (U10)

- Durum: Kabul edildi (Ryuk portu için karar açık, aşağıda)

## Bağlam

U9 sonunda 448 testin 11'i atlanıyordu: veritabanı testleri yalnızca elle verilen ayarla, ayrı bir `iotdb_test`
veritabanında çalışıyordu. Gerçek Kafka ve Mosquitto ile otomatik test yoktu; manuel onay kapatılsa birim testler yine
geçiyordu (ADR-0006).

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Gerçek bağımlılıklar | Testcontainers 2.0.5: PostgreSQL 16, Kafka 3.9.1, Mosquitto 2 (compose ile aynı imajlar) | Açık yığına bağlanmak; H2 gibi sahte veritabanı | Yığındaki veriyi kirletir; `ON CONFLICT`, kilitlenme ve ACL davranışı sahtede yok |
| Ortak kurulum | `test-support` modülü (yalnızca test kapsamında) | İki üç modüle kopyalamak | Tekrar |
| Şema | Gerçek `db/roller.sql` ve `db/migration`, Flyway kütüphanesi 12.4.0 | Flyway kapsayıcısı | Daha yavaş; sürüm aynı |
| Broker | Gerçek `mosquitto.conf` ve `acl`; sertifikalar her çalıştırmada `keytool` ile üretilir | Depoya test anahtarı koymak | Özel anahtar depoya girmez |
| Çalıştırma | `mvn test` içinde; `entegrasyon` etiketi (`-DexcludedGroups=entegrasyon` ile dışarıda) | `mvn verify` (failsafe) | Adım ölçütü `mvn test` özeti |
| Docker yoksa | Testler atlanmaz (`disabledWithoutDocker` kullanılmaz) | Atlamak | Atlanan test geçmiş sayılır sanılabilir |
| Ağ ve disk | Test portları `127.0.0.1`, veriler bellekte | Testcontainers varsayılanı (bütün arayüzler) | Kimliksiz Kafka ağa açılırdı |

## Doğrulama

- `mvn test`: 463 test, 0 hata, 0 atlanan (öncesi 448, 11 atlanan).
- Süre (tek ölçüm, imajlar inmişken): 56 sn → 128 sn. Yalnızca birim testler: 437 test, 49 sn, kapsayıcı açılmaz.
- Test öncesi ve sonrası `akilli-ev` ve `iot-platform` kapsayıcıları (kimlik, durum, başlama zamanı), adlı diskler,
  toplam disk sayısı ve `iotdb` satır sayıları aynı; test kapsayıcısı kalmadı.
- Bozma denemeleri: `docs/test-results/12-u10-mutasyon-denemeleri.md`.

## Ryuk (temizlik yardımcısı)

- Java kütüphanesinin Ryuk'a gönderdiği süzgeç yalnızca kendi oturumunun etiketidir (`org.testcontainers.sessionId`);
  Ryuk'un logunda görüldü.
- **Ryuk'un portu testler sürerken bütün ağ arayüzlerinde açıktır ve kimlik sormaz:** bilgisayarın ağ adresinden
  bağlanıp hiçbir şeye uymayan bir süzgeç gönderildi, `ACK` alındı. Aynı yoldan başka bir süzgeç gönderen, o süzgece uyan
  kapsayıcı ve diskleri sildirebilir. Başka bir cihazdan erişim (Windows güvenlik duvarı etkisi) denenmedi.
- `TESTCONTAINERS_RYUK_DISABLED=true` ile bir test sınıfı çalıştırıldı: kapsayıcılar JVM kapanırken silindi, kalan yok.
  JVM zorla öldürülürse silinmeyeceği için bu yol denenmiş sayılmaz. **Karar açık.**

## Bilinen sınırlamalar

1. Docker kapalıyken testlerin kaldığı denenmedi: kütüphane geçersiz `DOCKER_HOST`'a rağmen Docker'ı buluyor; Docker
   Desktop'ı kapatmak `akilli-ev`'i de durdurur.
2. Testcontainers kullanıcı klasörüne `.testcontainers.properties` yazar.
3. Broker kuyruk taşması, brokerın sert çökmesi ve yük davranışı test edilmedi.
4. Y4'te iki servisten hangisinin yazacağı zamanlamaya bağlıdır; test yalnızca toplamı ve satır sayısını sınar.
