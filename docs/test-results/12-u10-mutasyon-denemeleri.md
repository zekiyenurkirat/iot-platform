# U10: entegrasyon testlerinin bozma denemeleri

Amaç: testlerin gerçekten bir kuralı koruduğunu göstermek. Her denemede tek bir satır bilerek bozuldu, ilgili test sınıfı
çalıştırıldı, dosya geri alındı (`git status` ile temiz olduğu doğrulandı).

| No | Bozulan kural | Test sınıfı | Çalışan | Başarısız | Kırılan test |
| --- | --- | --- | --- | --- | --- |
| R7 | Reddedilen mesaj eklemesi her zaman "eklendi" der (`executeUpdate() >= 0`) | `PostgresEszamanlilikTest` | 4 | 1 | `ayni_reddedilen_mesaj_ikinci_kez_eklenmez_ve_bu_bildirilir` |
| M-onay | `setManualAcks(false)` | `GercekBrokerTest` | 4 | 2 | `kafka_onaylamadan_mqtt_onayi_verilmez...`, `kafka_yazimi_basarisiz_olunca...` |
| M-yetki | `/api/rejected-messages` için `hasRole("ADMIN")` yerine `authenticated()` | `AuthorizationPostgresTest` | 3 | 1 | `viewer_okur_ama_esik_degistiremez_ve_reddedilenleri_goremez` |
| M-erken-onay | `Ingestor`: MQTT onayı Kafka yazımından önce verilir | `GercekBrokerTest` (tek test) | 1 | 1 | `kafka_onaylamadan_mqtt_onayi_verilmez...`; geri alınınca 1/1 geçti |

Not: R7 daha önce yalnızca elle verilen veritabanı ayarıyla yakalanıyordu (U7); artık her `mvn test`'te yakalanır.
Manuel onayın kapatılması U5'te hiçbir testi kırmıyordu (ADR-0006).
