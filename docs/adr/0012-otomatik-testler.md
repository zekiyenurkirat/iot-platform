# ADR-0012: Otomatik testler: Testcontainers ile entegrasyon (U10)

- Durum: Kabul edildi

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

## Ryuk (temizlik yardımcısı): kapalı

**Karar:** `TESTCONTAINERS_RYUK_DISABLED=true`, kök `pom.xml`'deki surefire ayarında; her `mvn test` aynı davranır.
`test-support` bu değişken yoksa kapsayıcı açmadan durur (IDE'den çalıştırma için koruma).

**Gerekçe:** Ryuk testler sürerken portunu bütün ağ arayüzlerine açar ve kimlik sormaz. Bilgisayarın ağ adresinden
bağlanıp hiçbir şeye uymayan bir süzgeç gönderildi, `ACK` alındı. Ryuk aldığı süzgece uyan kapsayıcı ve diskleri siler;
aynı yoldan gönderilen başka bir süzgeç bu bilgisayardaki başka projelerin verisini hedefleyebilirdi (silme denenmedi,
başka bir cihazdan erişim de denenmedi).

**Alternatifler:** Açık bırakmak (risk); Docker'ın varsayılan yayın adresini `127.0.0.1` yapmak (bütün projeleri etkiler).

**Bedeli:** Temizliği Ryuk yerine JVM'in kapanış kancası yapar. JVM zorla öldürülürse test kapsayıcıları kalır; README'deki
etiket süzgeçli komutla silinir.

**Doğrulama:** Ryuk kapalı tam `mvn test`: 463 test, 0 atlanan, 134 sn; Ryuk kapsayıcısı açılmadı, test kapsayıcısı
kalmadı, `akilli-ev` ve `iot-platform` kapsayıcıları ile adlı diskler aynı. Maven süreci zorla kesildiğinde iki test
kapsayıcısı kaldı; etiket komutu yalnızca onları sildi. Değişken `false` yapıldığında test, kapsayıcı açmadan durdu.

## Bilinen sınırlamalar

1. Docker kapalıyken testlerin kaldığı denenmedi: kütüphane geçersiz `DOCKER_HOST`'a rağmen Docker'ı buluyor; Docker
   Desktop'ı kapatmak `akilli-ev`'i de durdurur.
2. Testcontainers kullanıcı klasörüne `.testcontainers.properties` yazar.
3. Broker kuyruk taşması, brokerın sert çökmesi ve yük davranışı test edilmedi.
4. Y4'te iki servisten hangisinin yazacağı zamanlamaya bağlıdır; test yalnızca toplamı ve satır sayısını sınar.
