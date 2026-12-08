# Veri alım servisi mutasyon denemeleri (U5 testlerinin dişli olduğunun kanıtı)

Amaç: testlerin gerçekten kural koruduğunu göstermek. Her denemede **tek bir satır bilerek bozulur**, ingestion-service
testleri çalıştırılır; test kırılırsa kural korunuyor demektir. Bozulan dosya her seferinde özgün içeriğiyle geri yazılır,
sonra `git diff --quiet` ile çalışma dizininin temiz olduğu doğrulanır.

- Komut (her deneme için): `.\mvnw.cmd -B -pl ingestion-service -am test` (yalnızca `tr.edu.sakarya.iot.ingestion.*Test`)
- Mutasyonsuz temel: **72 test, 0 hata, 0 istisna** (BUILD SUCCESS: True)
- Sayılar ve kırılan test adları Maven çıktısından betikle toplanmıştır; sonuç, adlara değil Maven'in bildirdiği sayıya göre belirlenir.
- **M21-M23 bilerek eklendi:** Paho bağlantısı gerektiren, birim testle korunmayan kurallardır. Bunların testi bozmaması beklenir;
  doğrulukları gerçek broker/Kafka ile yapılan duman testleriyle (ADR-0006) gösterilir, bu dosyayla değil.

| No | Korunan kural | Bozulan yer | Çalışan test | Başarısız | İstisna | Kırılan test sayısı | Geri alma sonrası git diff |
| --- | --- | --- | --- | --- | --- | --- | --- |
| M1 | Onaylar mesajların GELİŞ SIRASIYLA gitmeli (MQTT-4.6.0-2) | `OrderedAcker.java`:134 | 72 | 4 | 0 | 4 | boş (temiz) |
| M2 | MQTT onayı Kafka onayından ÖNCE verilmemeli | `Ingestor.java`:90 | 72 | 6 | 0 | 6 | boş (temiz) |
| M3 | Geçersiz mesaj ONAYLANMALI (yoksa her bağlanışta tekrar gelir) | `Ingestor.java`:82 | 72 | 5 | 0 | 5 | boş (temiz) |
| M4 | Kafka hatasında mesaj ONAYLANMAMALI | `Ingestor.java`:100 | 72 | 1 | 0 | 1 | boş (temiz) |
| M5 | Yeniden bağlanınca nesil artmalı (eski bağlantıya ait varış yok sayılsın) | `OrderedAcker.java`:74 | 72 | 6 | 0 | 6 | boş (temiz) |
| M6 | Yeniden bağlanınca onay kuyruğu sıfırlanmalı | `OrderedAcker.java`:72 | 72 | 4 | 0 | 4 | boş (temiz) |
| M7 | Eski bağlantıya ait Kafka hatası yeni bağlantıyı koparmamalı | `Ingestor.java`:118 | 72 | 1 | 0 | 1 | boş (temiz) |
| M8 | Aynı messageId zaten işleniyorsa tekrar işlenmemeli | `OrderedAcker.java`:100 | 72 | 2 | 0 | 2 | boş (temiz) |
| M9 | QoS 0 mesaj sıralı onay kuyruğuna girmemeli | `Ingestor.java`:50 | 72 | 2 | 0 | 2 | boş (temiz) |
| M10 | Boyut üst sınırı (4096 bayt) uygulanmalı | `InboundValidator.java`:49 | 72 | 3 | 0 | 3 | boş (temiz) |
| M11 | Konudaki deviceId gövdedekiyle aynı olmalı | `InboundValidator.java`:78 | 72 | 3 | 0 | 3 | boş (temiz) |
| M12 | Konudaki sensorType gövdedekiyle aynı olmalı | `InboundValidator.java`:82 | 72 | 1 | 0 | 1 | boş (temiz) |
| M13 | Geçersiz UTF-8 reddedilmeli | `InboundValidator.java`:57 | 72 | 1 | 0 | 1 | boş (temiz) |
| M14 | Kafka anahtarı deviceId olmalı | `InboundValidator.java`:91 | 72 | 2 | 0 | 2 | boş (temiz) |
| M15 | Reddedilen mesaj sayılmalı | `Ingestor.java`:78 | 72 | 4 | 0 | 4 | boş (temiz) |
| M16 | Üretici acks=all olmalı | `KafkaReadingSink.java`:42 | 72 | 1 | 0 | 1 | boş (temiz) |
| M17 | Üretici idempotent olmalı | `KafkaReadingSink.java`:43 | 72 | 1 | 0 | 1 | boş (temiz) |
| M18 | MQTT oturumu kalıcı olmalı (cleanSession=false) | `MqttReceiver.java`:67 | 72 | 1 | 0 | 1 | boş (temiz) |
| M19 | Varsayılan boyut sınırı 4096 bayt olmalı | `IngestionConfig.java`:32 | 72 | 2 | 0 | 2 | boş (temiz) |
| M20 | Log metnindeki satır sonları temizlenmeli (log enjeksiyonu) | `LogSanitizer.java`:24 | 72 | 3 | 0 | 3 | boş (temiz) |
| M21 | [birim test dışı] Manuel onay açık olmalı (setManualAcks) | `MqttReceiver.java`:156 | 72 | 0 | 0 | 0 | boş (temiz) |
| M22 | [birim test dışı] Abonelik QoS 1 olmalı | `MqttReceiver.java`:40 | 72 | 0 | 0 | 0 | boş (temiz) |
| M23 | [birim test dışı] Yenileme isteği yalnızca ŞİMDİKİ nesil içindir | `MqttReceiver.java`:176 | 72 | 0 | 0 | 0 | boş (temiz) |

## Ayrıntılar

### M1. Onaylar mesajların GELİŞ SIRASIYLA gitmeli (MQTT-4.6.0-2)

`OrderedAcker.java` satır 134:

- Önce: `break;`
- Sonra (bozuk): `continue;`

Kırılan testler:

- `IngestorTest.Kafka_onaylari_ters_sirada_gelse_bile_MQTT_onaylari_gelis_sirasiyla_gider`
- `IngestorTest.gecersiz_mesajin_onayi_oncesindeki_gecerli_mesaj_bitene_kadar_BEKLER`
- `OrderedAckerTest.ters_sirada_tamamlananlar_basi_bekler_sonra_GELIS_SIRASIYLA_onaylanir`
- `OrderedAckerTest.yalnizca_ortadaki_biterse_hicbiri_onaylanmaz`

### M2. MQTT onayı Kafka onayından ÖNCE verilmemeli

`Ingestor.java` satır 90:

- Önce: `future = sink.send(accepted.key(), accepted.value());`
- Sonra (bozuk): `future = sink.send(accepted.key(), accepted.value()); complete(finalTicket);`

Kırılan testler:

- `IngestorTest.ESKI_baglantidan_gec_gelen_Kafka_basarisi_yeni_baglantidaki_ayni_numarali_mesaji_onaylamaz`
- `IngestorTest.Kafka_hatasinda_mesaj_ONAYLANMAZ_ve_baglanti_yenilenmesi_istenir`
- `IngestorTest.Kafka_onaylari_ters_sirada_gelse_bile_MQTT_onaylari_gelis_sirasiyla_gider`
- `IngestorTest.ayni_messageId_zaten_isleniyorsa_ikinci_kez_Kafkaya_yazilmaz`
- `IngestorTest.gecerli_mesaj_Kafkaya_deviceId_anahtariyla_yazilir_ve_Kafka_onaylamadan_ONAYLANMAZ`
- `IngestorTest.gecersiz_mesajin_onayi_oncesindeki_gecerli_mesaj_bitene_kadar_BEKLER`

### M3. Geçersiz mesaj ONAYLANMALI (yoksa her bağlanışta tekrar gelir)

`Ingestor.java` satır 82:

- Önce: `complete(ticket);`
- Sonra (bozuk): `/* mutasyon: onay yok */`

Kırılan testler:

- `IngestorTest.bilinmeyen_alanli_mesaj_reddedilir_ve_onaylanir`
- `IngestorTest.cok_buyuk_mesaj_reddedilir_ve_onaylanir`
- `IngestorTest.gecersiz_mesaj_Kafkaya_yazilmaz_loglanir_sayilir_ve_ONAYLANIR`
- `IngestorTest.gecersiz_mesajin_onayi_oncesindeki_gecerli_mesaj_bitene_kadar_BEKLER`
- `IngestorTest.konu_ile_govde_uyusmazsa_reddedilir_ve_onaylanir`

### M4. Kafka hatasında mesaj ONAYLANMAMALI

`Ingestor.java` satır 100:

- Önce: `onKafkaFailure(finalTicket, error);`
- Sonra (bozuk): `complete(finalTicket); onKafkaFailure(finalTicket, error);`

Kırılan testler:

- `IngestorTest.Kafka_hatasinda_mesaj_ONAYLANMAZ_ve_baglanti_yenilenmesi_istenir`

### M5. Yeniden bağlanınca nesil artmalı (eski bağlantıya ait varış yok sayılsın)

`OrderedAcker.java` satır 74:

- Önce: `generation++;`
- Sonra (bozuk): `generation += 0;`

Kırılan testler:

- `IngestorTest.ESKI_baglantiya_ait_Kafka_hatasi_yeni_baglantiyi_yenileme_istegi_uretmez`
- `IngestorTest.eski_nesilden_gelen_mesaj_yok_sayilir_Kafkaya_yazilmaz`
- `OrderedAckerTest.ESKI_baglantidan_gec_gelen_tamamlama_yeni_baglantidaki_AYNI_numarali_mesaji_onaylamaz`
- `OrderedAckerTest.eski_baglantiya_ait_varis_yok_sayilir`
- `OrderedAckerTest.onay_siraya_konduktan_sonra_baglanti_yenilenirse_onay_gonderilmez`
- `OrderedAckerTest.yeniden_baglaninca_kuyruk_sifirlanir_ve_atilanlar_sayilir`

### M6. Yeniden bağlanınca onay kuyruğu sıfırlanmalı

`OrderedAcker.java` satır 72:

- Önce: `queue.clear();`
- Sonra (bozuk): `/* mutasyon: kuyruk temizlenmiyor */`

Kırılan testler:

- `IngestorTest.ESKI_baglantidan_gec_gelen_Kafka_basarisi_yeni_baglantidaki_ayni_numarali_mesaji_onaylamaz`
- `IngestorTest.ESKI_baglantiya_ait_Kafka_hatasi_yeni_baglantiyi_yenileme_istegi_uretmez`
- `OrderedAckerTest.ESKI_baglantidan_gec_gelen_tamamlama_yeni_baglantidaki_AYNI_numarali_mesaji_onaylamaz`
- `OrderedAckerTest.yeniden_baglaninca_kuyruk_sifirlanir_ve_atilanlar_sayilir`

### M7. Eski bağlantıya ait Kafka hatası yeni bağlantıyı koparmamalı

`Ingestor.java` satır 118:

- Önce: `if (!acker.isCurrent(ticket)) {`
- Sonra (bozuk): `if (false) {`

Kırılan testler:

- `IngestorTest.ESKI_baglantiya_ait_Kafka_hatasi_yeni_baglantiyi_yenileme_istegi_uretmez`

### M8. Aynı messageId zaten işleniyorsa tekrar işlenmemeli

`OrderedAcker.java` satır 100:

- Önce: `if (existing != null) {`
- Sonra (bozuk): `if (false) {`

Kırılan testler:

- `IngestorTest.ayni_messageId_zaten_isleniyorsa_ikinci_kez_Kafkaya_yazilmaz`
- `OrderedAckerTest.ayni_messageId_zaten_isleniyorsa_yeni_kayit_acilmaz`

### M9. QoS 0 mesaj sıralı onay kuyruğuna girmemeli

`Ingestor.java` satır 50:

- Önce: `if (qos > 0) {`
- Sonra (bozuk): `if (true) {`

Kırılan testler:

- `IngestorTest.qos0_Kafka_hatasi_sayilir_ama_baglanti_yenilenmez`
- `IngestorTest.qos0_gecerli_mesaj_Kafkaya_yazilir_ama_onay_uretilmez`

### M10. Boyut üst sınırı (4096 bayt) uygulanmalı

`InboundValidator.java` satır 49:

- Önce: `if (payload.length > maxPayloadBytes) {`
- Sonra (bozuk): `if (false) {`

Kırılan testler:

- `InboundValidatorTest.sinirdan_1_bayt_fazla_ise_boyut_nedeniyle_reddedilir_ve_ayristirilmaz`
- `InboundValidatorTest.turkce_karakterli_gecerli_mesaj_bayt_sayimi_UTF8_ile_yapilir`
- `InboundValidatorTest.varsayilan_sinir_4096_dir`

### M11. Konudaki deviceId gövdedekiyle aynı olmalı

`InboundValidator.java` satır 78:

- Önce: `if (!reading.deviceId().equals(parts[1])) {`
- Sonra (bozuk): `if (false) {`

Kırılan testler:

- `InboundValidatorTest.konudaki_deviceId_govdedekiyle_uyusmazsa_reddedilir`
- `InboundValidatorTest.konudaki_kontrol_karakterleri_neden_metnine_oldugu_gibi_girmez`
- `IngestorTest.konu_ile_govde_uyusmazsa_reddedilir_ve_onaylanir`

### M12. Konudaki sensorType gövdedekiyle aynı olmalı

`InboundValidator.java` satır 82:

- Önce: `if (!reading.sensorType().name().equals(parts[2])) {`
- Sonra (bozuk): `if (false) {`

Kırılan testler:

- `InboundValidatorTest.konudaki_sensorType_govdedekiyle_uyusmazsa_reddedilir`

### M13. Geçersiz UTF-8 reddedilmeli

`InboundValidator.java` satır 57:

- Önce: `.onMalformedInput(CodingErrorAction.REPORT)`
- Sonra (bozuk): `.onMalformedInput(CodingErrorAction.REPLACE)`

Kırılan testler:

- `InboundValidatorTest.gecersiz_utf8_reddedilir`

### M14. Kafka anahtarı deviceId olmalı

`InboundValidator.java` satır 91:

- Önce: `return new Accepted(result.reading().deviceId(), text);`
- Sonra (bozuk): `return new Accepted(topic, text);`

Kırılan testler:

- `InboundValidatorTest.gecerli_mesaj_kabul_edilir_anahtar_deviceId_deger_alindigi_gibi`
- `IngestorTest.gecerli_mesaj_Kafkaya_deviceId_anahtariyla_yazilir_ve_Kafka_onaylamadan_ONAYLANMAZ`

### M15. Reddedilen mesaj sayılmalı

`Ingestor.java` satır 78:

- Önce: `stats.rejected();`
- Sonra (bozuk): `/* mutasyon: sayaç artmıyor */`

Kırılan testler:

- `IngestorTest.bilinmeyen_alanli_mesaj_reddedilir_ve_onaylanir`
- `IngestorTest.cok_buyuk_mesaj_reddedilir_ve_onaylanir`
- `IngestorTest.gecersiz_mesaj_Kafkaya_yazilmaz_loglanir_sayilir_ve_ONAYLANIR`
- `IngestorTest.konu_ile_govde_uyusmazsa_reddedilir_ve_onaylanir`

### M16. Üretici acks=all olmalı

`KafkaReadingSink.java` satır 42:

- Önce: `p.put(ProducerConfig.ACKS_CONFIG, "all");`
- Sonra (bozuk): `p.put(ProducerConfig.ACKS_CONFIG, "1");`

Kırılan testler:

- `KafkaReadingSinkTest.uretici_ayarlari_acks_all_ve_idempotence_acik`

### M17. Üretici idempotent olmalı

`KafkaReadingSink.java` satır 43:

- Önce: `p.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "true");`
- Sonra (bozuk): `p.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "false");`

Kırılan testler:

- `KafkaReadingSinkTest.uretici_ayarlari_acks_all_ve_idempotence_acik`

### M18. MQTT oturumu kalıcı olmalı (cleanSession=false)

`MqttReceiver.java` satır 67:

- Önce: `options.setCleanSession(false);`
- Sonra (bozuk): `options.setCleanSession(true);`

Kırılan testler:

- `MqttReceiverTest.kalici_oturum_ve_mqtt_3_1_1_ve_otomatik_yeniden_baglanma_kapali`

### M19. Varsayılan boyut sınırı 4096 bayt olmalı

`IngestionConfig.java` satır 32:

- Önce: `public static final int DEFAULT_MAX_PAYLOAD_BYTES = 4096;`
- Sonra (bozuk): `public static final int DEFAULT_MAX_PAYLOAD_BYTES = 40960;`

Kırılan testler:

- `InboundValidatorTest.varsayilan_sinir_4096_dir`
- `IngestionConfigTest.hicbir_degisken_yokken_varsayilanlar_kullanilir`

### M20. Log metnindeki satır sonları temizlenmeli (log enjeksiyonu)

`LogSanitizer.java` satır 24:

- Önce: `sb.appendCodePoint(control ? ' ' : cp);`
- Sonra (bozuk): `sb.appendCodePoint(cp);`

Kırılan testler:

- `InboundValidatorTest.konudaki_kontrol_karakterleri_neden_metnine_oldugu_gibi_girmez`
- `LogSanitizerTest.satir_sonlari_ve_kontrol_karakterleri_bosluga_cevrilir`
- `LogSanitizerTest.unicode_satir_ayiricilari_da_temizlenir`

### M21. [birim test dışı] Manuel onay açık olmalı (setManualAcks)

`MqttReceiver.java` satır 156:

- Önce: `client.setManualAcks(true);`
- Sonra (bozuk): `/* mutasyon: otomatik onay */`

Sonuç: **hiçbir test kırılmadı** (bu kural birim testle korunmuyor).

### M22. [birim test dışı] Abonelik QoS 1 olmalı

`MqttReceiver.java` satır 40:

- Önce: `private static final int SUBSCRIBE_QOS = 1;`
- Sonra (bozuk): `private static final int SUBSCRIBE_QOS = 0;`

Sonuç: **hiçbir test kırılmadı** (bu kural birim testle korunmuyor).

### M23. [birim test dışı] Yenileme isteği yalnızca ŞİMDİKİ nesil içindir

`MqttReceiver.java` satır 176:

- Önce: `if (requested != null && requested == generation) {`
- Sonra (bozuk): `if (requested != null) {`

Sonuç: **hiçbir test kırılmadı** (bu kural birim testle korunmuyor).
