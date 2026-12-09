# İşleme servisi mutasyon denemeleri (U6 testlerinin dişli olduğunun kanıtı)

Amaç: testlerin gerçekten kural koruduğunu göstermek. Her denemede **tek bir kural bilerek bozulur** (bazı kurallar birden fazla satır gerektirir), processing-service testleri çalıştırılır; test kırılırsa kural korunuyor demektir. Bozulan dosya her seferinde özgün içeriğiyle geri yazılır, sonra `git diff --quiet` ile dosyanın temiz olduğu doğrulanır.

- Komut (her deneme için): `.\mvnw.cmd -B -pl processing-service -am test`
- Mutasyonsuz temel: **63 test, 0 hata, 0 istisna**
- Sayılar ve kırılan test adları Maven çıktısından betikle toplanmıştır; sonuç, adlara değil Maven'in bildirdiği sayıya göre belirlenir.
- **[birim test dışı] işaretli denemeler bilerek eklendi:** gerçek JDBC bağlantısı gerektiren, birim testle korunmayan kurallardır. Bunların testi bozmaması beklenir; doğrulukları gerçek PostgreSQL ile yapılan duman denemeleriyle gösterilir (`08-isleme-duman-denemeleri.md`), Testcontainers ile otomatik testi U10'da yazılacaktır.

**Özet.** Birim testle denenebilen 29 bozmadan **28'i** en az bir testi kırdı (M13 ve M22'de testler "başarısız" değil "hata/istisna" ile
kırıldı). **M10 testi kırmadı ve bu bir test eksikliği değil, kanıtlanmış bir _eşdeğer mutanttır_** (ayrıntı aşağıda, M10 bölümü): önbelleğe geri
alınmış bir cihazı erken yazan satır (`BatchProcessor.java`:138), hata yolundaki `knownDevices.clear()` (:77 ve :96) tarafından her zaman
silinir; dışarıdan gözlenebilir bir fark yoktur. İki katman **birlikte** bozulunca (M9 + M10) `geri_alinan_islemdeki_cihaz_onbellege_girmez`
testi kırılır. M30-M32 bilerek birim test dışıdır (aşağıya bakın). M31'in ilk denemesi satırı silmişti ve derleme hatası verdi; derlenebilir
biçimde (`commit()` yerine zararsız bir çağrı) yenilendi.

| No | Korunan kural | Bozulan yer | Çalışan test | Başarısız | İstisna | Kırılan test sayısı | Geri alma sonrası git diff |
| --- | --- | --- | --- | --- | --- | --- | --- |
| M1 | Mükerrer (satır gelmeyen) mesaj 'kaydedilen' sayılmamalı | `BatchProcessor.java`:148 | 63 | 3 | 0 | 3 | boş (temiz) |
| M2 | Mükerrer mesaj ikinci bir alarm ÜRETMEMELİ (alarm yalnızca yeni satır için) | `BatchProcessor.java`:147 | 63 | 1 | 0 | 1 | boş (temiz) |
| M3 | Üst eşiğe TAM eşit değer alarm üretmemeli | `ThresholdEvaluator.java`:20 | 63 | 2 | 0 | 2 | boş (temiz) |
| M4 | Alt eşiğe TAM eşit değer alarm üretmemeli | `ThresholdEvaluator.java`:23 | 63 | 2 | 0 | 2 | boş (temiz) |
| M5 | Eşikler HER toplu işlemin başında yeniden okunmalı (PUT sonrası yeni eşik geçerli olsun) | `BatchProcessor.java`:114 | 63 | 1 | 0 | 1 | boş (temiz) |
| M6 | Yeni cihaz veritabanına KAYDEDİLMELİ (devices tablosu) | `BatchProcessor.java`:132 | 63 | 6 | 0 | 6 | boş (temiz) |
| M7 | Kayıtlı tiple çelişen cihaz mesajı REDDEDİLMELİ (veritabanı kontrolü) | `BatchProcessor.java`:133 | 63 | 1 | 0 | 1 | boş (temiz) |
| M8 | Önbellekteki cihazla tip çelişkisi REDDEDİLMELİ | `BatchProcessor.java`:139 | 63 | 2 | 0 | 2 | boş (temiz) |
| M9 | Hatadan sonra cihaz önbelleği TEMİZLENMELİ | `BatchProcessor.java`:76 | 63 | 1 | 0 | 1 | boş (temiz) |
| M10 | **[eşdeğer mutant]** Geri alınan işlemdeki cihaz önbelleğe GİRMEMELİ (yalnızca COMMIT'ten sonra) | `BatchProcessor.java`:138 | 63 | 0 | 0 | 0 | boş (temiz) |
| M11 | Bozuk mesaj rejected_messages'a YAZILMALI (sessizce kaybolmamalı) | `BatchProcessor.java`:124 | 63 | 3 | 0 | 3 | boş (temiz) |
| M12 | Reddedilen mesaj SAYILMALI | `BatchProcessor.java`:168 | 63 | 6 | 0 | 6 | boş (temiz) |
| M13 | Veri hatasında grup geri alınıp KAYIT KAYIT ayrıştırılmalı | `BatchProcessor.java`:78 | 63 | 0 | 2 | 2 | boş (temiz) |
| M14 | Kurtarılamaz (FATAL) hatada kayıt kayıt ayrıştırma DENENMEMELİ | `BatchProcessor.java`:78 | 63 | 5 | 0 | 5 | boş (temiz) |
| M15 | Her satır KENDİ yazılma anını almalı (toplu işlem başlangıç anı değil; N9) | `BatchProcessor.java`:4 | 63 | 1 | 0 | 1 | boş (temiz) |
| M16 | Offset veritabanı yazımından ÖNCE kaydedilmemeli | `ProcessingLoop.java`:86 | 63 | 7 | 0 | 7 | boş (temiz) |
| M17 | Durdurma isteğinde İŞLENMEMİŞ grubun offset'i kaydedilmemeli | `ProcessingLoop.java`:87 | 63 | 1 | 0 | 1 | boş (temiz) |
| M18 | Kaydedilen offset 'son offset + 1' olmalı | `ProcessingLoop.java`:148 | 63 | 5 | 0 | 5 | boş (temiz) |
| M19 | Bölümdeki EN BÜYÜK offset kaydedilmeli | `ProcessingLoop.java`:149 | 63 | 2 | 0 | 2 | boş (temiz) |
| M20 | Geçici hatada bölümler DURDURULMALI (grup üyeliği canlı kalsın) | `ProcessingLoop.java`:123 | 63 | 1 | 0 | 1 | boş (temiz) |
| M21 | Veritabanı gelince bölümler DEVAM ETTİRİLMELİ | `ProcessingLoop.java`:108 | 63 | 1 | 0 | 1 | boş (temiz) |
| M22 | Geçici Kafka offset-kayıt hatası servisi DURDURMAMALI | `ProcessingLoop.java`:159 | 63 | 0 | 1 | 1 | boş (temiz) |
| M23 | Offset otomatik kaydı KAPALI olmalı | `ProcessingMain.java`:124 | 63 | 1 | 0 | 1 | boş (temiz) |
| M24 | İlk çalıştırmada 'earliest' (birikmiş mesajlar da işlensin) varsayılan olmalı | `ProcessingConfig.java`:82 | 63 | 2 | 0 | 2 | boş (temiz) |
| M25 | Kısıt ihlali (23xxx) kayda özgü (DATA) sayılmalı | `JdbcReadingStore.java`:190 | 63 | 1 | 0 | 1 | boş (temiz) |
| M26 | Bilinmeyen hata kodu veri kaybetmemek için GEÇİCİ sayılmalı | `JdbcReadingStore.java`:188 | 63 | 2 | 0 | 2 | boş (temiz) |
| M27 | Zaman UTC (+00:00) olarak yazılmalı | `JdbcReadingStore.java`:177 | 63 | 1 | 0 | 1 | boş (temiz) |
| M28 | Okuma SQL'i event_id üzerinde ON CONFLICT DO NOTHING kullanmalı (mükerrer önleme) | `JdbcReadingStore.java`:39 | 63 | 1 | 0 | 1 | boş (temiz) |
| M29 | Geçersiz UTF-8 reddedilmeli (sessizce '?' olmamalı) | `RecordDecoder.java`:42 | 63 | 1 | 0 | 1 | boş (temiz) |
| M30 | [birim test dışı] İşlem otomatik COMMIT kapalı olmalı (setAutoCommit(false)) | `JdbcReadingStore.java`:132 | 63 | 0 | 0 | 0 | boş (temiz) |
| M31 | [birim test dışı] İş bitince COMMIT çağrılmalı | `JdbcReadingStore.java`:95 | 63 | 0 | 0 | 0 | boş (temiz) |
| M32 | [birim test dışı] Geçici hatada bağlantı kapatılıp yeniden kurulmalı | `JdbcReadingStore.java`:100 | 63 | 0 | 0 | 0 | boş (temiz) |

## Ayrıntılar

### M1. Mükerrer (satır gelmeyen) mesaj 'kaydedilen' sayılmamalı

`BatchProcessor.java` satır 148:

- Önce: `duplicates++;   // ON CONFLICT satır vermedi: bu eventId zaten kayıtlı → alarm da üretilmez ⏎                 continue;`
- Sonra (bozuk): `duplicates++; ⏎                 saved++; ⏎                 continue;`

Kırılan testler:

- `BatchProcessorTest.ayni_event_id_ayni_grupta_iki_kez_gelirse_tek_satir_olur`
- `BatchProcessorTest.ayni_event_id_sonraki_grupta_gelirse_de_tek_satir_olur`
- `BatchProcessorTest.karisik_yukte_sayac_degismezi_korunur`

### M2. Mükerrer mesaj ikinci bir alarm ÜRETMEMELİ (alarm yalnızca yeni satır için)

`BatchProcessor.java` satır 147:

- Önce: `if (id.isEmpty()) { ⏎                 duplicates++;   // ON CONFLICT satır vermedi: bu eventId zaten kayıtlı → alarm da üretilmez ⏎                 continue; ⏎             } ⏎             saved++;`
- Sonra (bozuk): `if (id.isEmpty()) { ⏎                 duplicates++; ⏎             } else { ⏎                 saved++; ⏎             }`

- Önce: `tx.insertAlarm(id.getAsLong(), alarm.get(), clock.instant())`
- Sonra (bozuk): `tx.insertAlarm(id.orElse(-1L), alarm.get(), clock.instant())`

Kırılan testler:

- `BatchProcessorTest.esik_disindaki_mesaj_mukerrer_gelirse_ikinci_alarm_uretilmez`

### M3. Üst eşiğe TAM eşit değer alarm üretmemeli

`ThresholdEvaluator.java` satır 20:

- Önce: `if (value > threshold.max())`
- Sonra (bozuk): `if (value >= threshold.max())`

Kırılan testler:

- `BatchProcessorTest.sinirdaki_deger_alarm_uretmez_hemen_otesi_uretir`
- `ThresholdEvaluatorTest.sinir_degerlerinin_kendisi_alarm_uretmez`

### M4. Alt eşiğe TAM eşit değer alarm üretmemeli

`ThresholdEvaluator.java` satır 23:

- Önce: `if (value < threshold.min())`
- Sonra (bozuk): `if (value <= threshold.min())`

Kırılan testler:

- `BatchProcessorTest.sinirdaki_deger_alarm_uretmez_hemen_otesi_uretir`
- `ThresholdEvaluatorTest.sinir_degerlerinin_kendisi_alarm_uretmez`

### M5. Eşikler HER toplu işlemin başında yeniden okunmalı (PUT sonrası yeni eşik geçerli olsun)

`BatchProcessor.java` satır 114:

- Önce: `Map<SensorType, Threshold> thresholds = tx.thresholds();   // her toplu işlemin başında taze okunur`
- Sonra (bozuk): `Map<SensorType, Threshold> thresholds = cachedThresholds != null ? cachedThresholds : (cachedThresholds = tx.thresholds());`

- Önce: `private final Map<String, SensorType> knownDevices = new HashMap<>();`
- Sonra (bozuk): `private Map<SensorType, Threshold> cachedThresholds; ⏎     private final Map<String, SensorType> knownDevices = new HashMap<>();`

Kırılan testler:

- `BatchProcessorTest.esikler_her_toplu_islemin_basinda_yeniden_okunur`

### M6. Yeni cihaz veritabanına KAYDEDİLMELİ (devices tablosu)

`BatchProcessor.java` satır 132:

- Önce: `DeviceCheck check = tx.ensureDevice(reading);`
- Sonra (bozuk): `DeviceCheck check = new DeviceCheck(true, reading.sensorType().name());`

Kırılan testler:

- `BatchProcessorTest.benzersiz_mesajlar_satir_olur_ve_cihaz_kaydedilir`
- `BatchProcessorTest.bilinen_cihaz_icin_her_mesajda_veritabanina_gidilmez`
- `BatchProcessorTest.cihaz_tipi_kayitli_tiple_celisirse_mesaj_reddedilir`
- `BatchProcessorTest.geri_alinan_islemdeki_cihaz_onbellege_girmez`
- `BatchProcessorTest.hatadan_sonra_cihaz_onbellegi_temizlenir_ve_cihaz_yeniden_kaydedilir`
- `BatchProcessorTest.onbellekteki_cihazla_tip_celismesi_veritabanina_gitmeden_yakalanir`

### M7. Kayıtlı tiple çelişen cihaz mesajı REDDEDİLMELİ (veritabanı kontrolü)

`BatchProcessor.java` satır 133:

- Önce: `if (!check.accepted()) {`
- Sonra (bozuk): `if (false) {`

Kırılan testler:

- `BatchProcessorTest.cihaz_tipi_kayitli_tiple_celisirse_mesaj_reddedilir`

### M8. Önbellekteki cihazla tip çelişkisi REDDEDİLMELİ

`BatchProcessor.java` satır 139:

- Önce: `} else if (knownType != reading.sensorType()) {`
- Sonra (bozuk): `} else if (false) {`

Kırılan testler:

- `BatchProcessorTest.ayni_grupta_ayni_cihaz_iki_farkli_tiple_gelirse_ikincisi_reddedilir`
- `BatchProcessorTest.onbellekteki_cihazla_tip_celismesi_veritabanina_gitmeden_yakalanir`

### M9. Hatadan sonra cihaz önbelleği TEMİZLENMELİ

`BatchProcessor.java` satır 76:

- Önce: `} catch (StoreException e) { ⏎             knownDevices.clear(); ⏎             stats.error(); ⏎             if (e.kind() != StoreException.Kind.DATA) { ⏎                 throw e; ⏎             } ⏎    `
- Sonra (bozuk): `} catch (StoreException e) { ⏎             stats.error(); ⏎             if (e.kind() != StoreException.Kind.DATA) { ⏎                 throw e; ⏎             } ⏎             LOG.warn(`

Kırılan testler:

- `BatchProcessorTest.hatadan_sonra_cihaz_onbellegi_temizlenir_ve_cihaz_yeniden_kaydedilir`

### M10. [eşdeğer mutant] Geri alınan işlemdeki cihaz önbelleğe GİRMEMELİ (yalnızca COMMIT'ten sonra)

`BatchProcessor.java` satır 138 (`handle` içinde, COMMIT'ten ÖNCE):

- Önce: `newDevices.put(reading.deviceId(), reading.sensorType());`
- Sonra (bozuk): aynı satırın ardına `knownDevices.put(reading.deviceId(), reading.sensorType());` (önbelleğe COMMIT'ten önce yazılır)

Hiçbir test kırılmadı. **Neden?** Önbelleğe tek meşru yazım `apply()` içindedir (satır 182, yalnızca COMMIT'ten sonra). Bozma, önbelleği COMMIT'ten
önce de kirletir; ama COMMIT'in başarısız olduğu her yol `StoreException` ile `process()`'e (satır 77) ya da `processSingly()`'e (satır 96)
döner ve oradaki `knownDevices.clear()` önbelleği boşaltır. Yani kirlenmiş durum, kod başka hiçbir şey okumadan önce silinir. `StoreException`
dışındaki bir istisna ise (`RuntimeException`) servisi düşürür; önbellek zaten kaybolur. **Gözlenebilir bir davranış farkı yoktur:** eşdeğer mutanttır.

Kanıt: iki katman ayrı ayrı ve birlikte bozuldu (`mvnw -pl processing-service -am test`, 64 test):

| Bozma | Başarısız | Kırılan test |
| --- | --- | --- |
| yalnız M10 (erken yazma) | 0 | (yok: temizlik maskeler) |
| yalnız M9 (temizlik kaldırıldı) | 1 | `BatchProcessorTest.hatadan_sonra_cihaz_onbellegi_temizlenir_ve_cihaz_yeniden_kaydedilir` |
| M9 + M10 birlikte | 2 | `BatchProcessorTest.geri_alinan_islemdeki_cihaz_onbellege_girmez` ve yukarıdaki |

Yani `geri_alinan_islemdeki_cihaz_onbellege_girmez` testi **dişlidir**: koruyan tek katman kaldığında kırılır. Tek başına M10'u yakalayan ayrı bir
test yazmak mümkün değildir, çünkü ikinci katmanı dışarıdan devre dışı bırakamayız. Bu iki katman bilerek korunur (derinlemesine savunma).

### M11. Bozuk mesaj rejected_messages'a YAZILMALI (sessizce kaybolmamalı)

`BatchProcessor.java` satır 124:

- Önce: `rejected += reject(tx, item.record(), item.decoded().reason(), rejectionLogs); ⏎                 continue;`
- Sonra (bozuk): `continue;`

Kırılan testler:

- `BatchProcessorTest.ayni_bozuk_mesaj_yeniden_okunursa_rejected_messages_te_tek_satir_kalir`
- `BatchProcessorTest.bozuk_mesaj_rejected_messages_a_yazilir_digerleri_kaydedilir`
- `BatchProcessorTest.karisik_yukte_sayac_degismezi_korunur`

### M12. Reddedilen mesaj SAYILMALI

`BatchProcessor.java` satır 168:

- Önce: `rejectionLogs.add(rejectionLog(record, reason)); ⏎         return 1;`
- Sonra (bozuk): `rejectionLogs.add(rejectionLog(record, reason)); ⏎         return 0;`

Kırılan testler:

- `BatchProcessorTest.ayni_bozuk_mesaj_yeniden_okunursa_rejected_messages_te_tek_satir_kalir`
- `BatchProcessorTest.ayni_grupta_ayni_cihaz_iki_farkli_tiple_gelirse_ikincisi_reddedilir`
- `BatchProcessorTest.bozuk_mesaj_rejected_messages_a_yazilir_digerleri_kaydedilir`
- `BatchProcessorTest.cihaz_tipi_kayitli_tiple_celisirse_mesaj_reddedilir`
- `BatchProcessorTest.karisik_yukte_sayac_degismezi_korunur`
- `BatchProcessorTest.onbellekteki_cihazla_tip_celismesi_veritabanina_gitmeden_yakalanir`

### M13. Veri hatasında grup geri alınıp KAYIT KAYIT ayrıştırılmalı

`BatchProcessor.java` satır 78:

- Önce: `stats.error(); ⏎             if (e.kind() != StoreException.Kind.DATA) { ⏎                 throw e; ⏎             } ⏎             LOG.warn(`
- Sonra (bozuk): `stats.error(); ⏎             if (true) { ⏎                 throw e; ⏎             } ⏎             LOG.warn(`

Kırılan testler:

- `BatchProcessorTest.veri_hatasi_olan_grup_yarim_kalmaz_ilk_deneme_tamamen_geri_alinir`
- `BatchProcessorTest.veri_hatasi_olursa_grup_geri_alinir_kayitlar_tek_tek_islenir_ve_sorunlu_kayit_reddedilir`

### M14. Kurtarılamaz (FATAL) hatada kayıt kayıt ayrıştırma DENENMEMELİ

`BatchProcessor.java` satır 78:

- Önce: `stats.error(); ⏎             if (e.kind() != StoreException.Kind.DATA) { ⏎                 throw e; ⏎             } ⏎             LOG.warn(`
- Sonra (bozuk): `stats.error(); ⏎             if (false) { ⏎                 throw e; ⏎             } ⏎             LOG.warn(`

Kırılan testler:

- `BatchProcessorTest.gecici_hata_istisna_olarak_yukari_gider_hicbir_sey_kaydedilmez_ve_sayac_artmaz`
- `BatchProcessorTest.gecici_hatadan_sonra_ayni_grup_yeniden_denenince_bir_kez_sayilir`
- `BatchProcessorTest.geri_alinan_islemdeki_cihaz_onbellege_girmez`
- `BatchProcessorTest.hatadan_sonra_cihaz_onbellegi_temizlenir_ve_cihaz_yeniden_kaydedilir`
- `BatchProcessorTest.kurtarilamaz_hata_yukari_gider_ve_hicbir_sey_kaydedilmez`

### M15. Her satır KENDİ yazılma anını almalı (toplu işlem başlangıç anı değil; N9)

`BatchProcessor.java` satır 4:

- Önce: `import java.time.Clock;`
- Sonra (bozuk): `import java.time.Clock; ⏎ import java.time.Instant;`

- Önce: `Map<String, SensorType> newDevices = new HashMap<>(); ⏎         List<String> rejectionLogs`
- Sonra (bozuk): `Instant batchTime = clock.instant(); ⏎         Map<String, SensorType> newDevices = new HashMap<>(); ⏎         List<String> rejectionLogs`

- Önce: `tx.insertReading(reading, clock.instant());`
- Sonra (bozuk): `tx.insertReading(reading, batchTime);`

Kırılan testler:

- `BatchProcessorTest.her_satir_kendi_yazilma_anini_alir_toplu_islemin_baslangic_ani_degil`

### M16. Offset veritabanı yazımından ÖNCE kaydedilmemeli

`ProcessingLoop.java` satır 86:

- Önce: `if (!processWithRetry(batch)) {`
- Sonra (bozuk): `commitOffsets(polled); ⏎                 if (!processWithRetry(batch)) {`

Kırılan testler:

- `ProcessingLoopTest.bekleme_sirasinda_durdurma_istenirse_islenmemis_grubun_offseti_kaydedilmez`
- `ProcessingLoopTest.gecici_veritabani_hatasinda_offset_kaydedilmez_bolumler_durdurulur_sonra_ayni_grup_islenir`
- `ProcessingLoopTest.kurtarilamaz_hata_servisi_durdurur_ve_offset_kaydedilmez`
- `ProcessingLoopTest.offset_kaydi_basarisiz_olursa_servis_durmaz_sonraki_basarili_kayit_kapsar`
- `ProcessingLoopTest.offset_kaydi_sirasinda_uyandirma_gelirse_bir_kez_daha_denenir`
- `ProcessingLoopTest.offset_yalnizca_veritabani_yazimi_bittikten_sonra_kaydedilir`
- `ProcessingLoopTest.zaman_asimi_gibi_gecici_kafka_hatasi_servisi_durdurmaz`

### M17. Durdurma isteğinde İŞLENMEMİŞ grubun offset'i kaydedilmemeli

`ProcessingLoop.java` satır 87:

- Önce: `break;   // durdurma istendi; grup işlenmedi, offset ilerletilmeyecek (yeniden okunacak)`
- Sonra (bozuk): `commitOffsets(polled); ⏎                     break;`

Kırılan testler:

- `ProcessingLoopTest.bekleme_sirasinda_durdurma_istenirse_islenmemis_grubun_offseti_kaydedilmez`

### M18. Kaydedilen offset 'son offset + 1' olmalı

`ProcessingLoop.java` satır 148:

- Önce: `new OffsetAndMetadata(r.offset() + 1)`
- Sonra (bozuk): `new OffsetAndMetadata(r.offset())`

Kırılan testler:

- `ProcessingLoopTest.gecici_veritabani_hatasinda_offset_kaydedilmez_bolumler_durdurulur_sonra_ayni_grup_islenir`
- `ProcessingLoopTest.kaydedilen_offset_her_bolum_icin_son_offset_arti_bir_dir`
- `ProcessingLoopTest.offset_kaydi_basarisiz_olursa_servis_durmaz_sonraki_basarili_kayit_kapsar`
- `ProcessingLoopTest.offset_kaydi_sirasinda_uyandirma_gelirse_bir_kez_daha_denenir`
- `ProcessingLoopTest.offset_yalnizca_veritabani_yazimi_bittikten_sonra_kaydedilir`

### M19. Bölümdeki EN BÜYÜK offset kaydedilmeli

`ProcessingLoop.java` satır 149:

- Önce: `(a, b) -> a.offset() >= b.offset() ? a : b`
- Sonra (bozuk): `(a, b) -> a.offset() >= b.offset() ? b : a`

Kırılan testler:

- `ProcessingLoopTest.gecici_veritabani_hatasinda_offset_kaydedilmez_bolumler_durdurulur_sonra_ayni_grup_islenir`
- `ProcessingLoopTest.kaydedilen_offset_her_bolum_icin_son_offset_arti_bir_dir`

### M20. Geçici hatada bölümler DURDURULMALI (grup üyeliği canlı kalsın)

`ProcessingLoop.java` satır 123:

- Önce: `consumer.pause(consumer.assignment());`
- Sonra (bozuk): `(satır silindi)`

Kırılan testler:

- `ProcessingLoopTest.gecici_veritabani_hatasinda_offset_kaydedilmez_bolumler_durdurulur_sonra_ayni_grup_islenir`

### M21. Veritabanı gelince bölümler DEVAM ETTİRİLMELİ

`ProcessingLoop.java` satır 108:

- Önce: `consumer.resume(consumer.assignment());`
- Sonra (bozuk): `(satır silindi)`

Kırılan testler:

- `ProcessingLoopTest.gecici_veritabani_hatasinda_offset_kaydedilmez_bolumler_durdurulur_sonra_ayni_grup_islenir`

### M22. Geçici Kafka offset-kayıt hatası servisi DURDURMAMALI

`ProcessingLoop.java` satır 159:

- Önce: `catch (CommitFailedException | RetriableException e) {`
- Sonra (bozuk): `catch (CommitFailedException e) {`

Kırılan testler:

- `ProcessingLoopTest.zaman_asimi_gibi_gecici_kafka_hatasi_servisi_durdurmaz`

### M23. Offset otomatik kaydı KAPALI olmalı

`ProcessingMain.java` satır 124:

- Önce: `p.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");`
- Sonra (bozuk): `p.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "true");`

Kırılan testler:

- `ProcessingMainTest.offset_otomatik_kaydi_kapali_ve_baslangic_ayari_yapilandirmadan_gelir`

### M24. İlk çalıştırmada 'earliest' (birikmiş mesajlar da işlensin) varsayılan olmalı

`ProcessingConfig.java` satır 82:

- Önce: `text(env, "PROCESSING_OFFSET_RESET", "earliest")`
- Sonra (bozuk): `text(env, "PROCESSING_OFFSET_RESET", "latest")`

Kırılan testler:

- `ProcessingConfigTest.varsayilanlar_yerel_docker_yigina_uyar`
- `ProcessingMainTest.offset_otomatik_kaydi_kapali_ve_baslangic_ayari_yapilandirmadan_gelir`

### M25. Kısıt ihlali (23xxx) kayda özgü (DATA) sayılmalı

`JdbcReadingStore.java` satır 190:

- Önce: `if (state.startsWith("22") || state.startsWith("23")) {`
- Sonra (bozuk): `if (state.startsWith("22")) {`

Kırılan testler:

- `JdbcReadingStoreTest.kayda_ozgu_veri_hatalari_data_sayilir`

### M26. Bilinmeyen hata kodu veri kaybetmemek için GEÇİCİ sayılmalı

`JdbcReadingStore.java` satır 188:

- Önce: `StoreException.Kind kind = StoreException.Kind.TRANSIENT; ⏎         if (state != null) {`
- Sonra (bozuk): `StoreException.Kind kind = StoreException.Kind.DATA; ⏎         if (state != null) {`

Kırılan testler:

- `JdbcReadingStoreTest.baglanti_ve_sunucu_hatalari_gecici_sayilir`
- `JdbcReadingStoreTest.bilinmeyen_ya_da_bos_durum_kodu_veri_kaybetmemek_icin_gecici_sayilir`

### M27. Zaman UTC (+00:00) olarak yazılmalı

`JdbcReadingStore.java` satır 177:

- Önce: `OffsetDateTime.ofInstant(instant, ZoneOffset.UTC)`
- Sonra (bozuk): `OffsetDateTime.ofInstant(instant, ZoneOffset.ofHours(3))`

Kırılan testler:

- `JdbcReadingStoreTest.instant_utc_offsetdatetime_a_cevrilir_ve_ani_degistirmez`

### M28. Okuma SQL'i event_id üzerinde ON CONFLICT DO NOTHING kullanmalı (mükerrer önleme)

`JdbcReadingStore.java` satır 39:

- Önce: `"ON CONFLICT (event_id) DO NOTHING RETURNING id"`
- Sonra (bozuk): `"RETURNING id"`

Kırılan testler:

- `JdbcReadingStoreTest.mukerrer_onleme_sql_i_event_id_uzerinde_on_conflict_do_nothing_returning_kullanir`

### M29. Geçersiz UTF-8 reddedilmeli (sessizce '?' olmamalı)

`RecordDecoder.java` satır 42:

- Önce: `.onMalformedInput(CodingErrorAction.REPORT)`
- Sonra (bozuk): `.onMalformedInput(CodingErrorAction.REPLACE)`

Kırılan testler:

- `RecordDecoderTest.gecersiz_utf8_reddedilir`

### M30. [birim test dışı] İşlem otomatik COMMIT kapalı olmalı (setAutoCommit(false))

`JdbcReadingStore.java` satır 132:

- Önce: `c.setAutoCommit(false);`
- Sonra (bozuk): `(satır silindi)`

Hiçbir test kırılmadı.


### M31. [birim test dışı] İş bitince COMMIT çağrılmalı

`JdbcReadingStore.java` satır 95:

- Önce: `connection.commit();`
- Sonra (bozuk): `connection.getAutoCommit();` (ilk denemede satır silinmişti; bu derleme hatası verdi, geçersiz deneme sayıldı ve bu biçimde yenilendi)

Hiçbir test kırılmadı.

### M32. [birim test dışı] Geçici hatada bağlantı kapatılıp yeniden kurulmalı

`JdbcReadingStore.java` satır 100:

- Önce: `if (e.kind() == StoreException.Kind.TRANSIENT) { ⏎                 closeQuietly();   // bağlantının durumu belirsiz: sıfırdan kur ⏎             }`
- Sonra (bozuk): `(satır silindi)`

Hiçbir test kırılmadı.

