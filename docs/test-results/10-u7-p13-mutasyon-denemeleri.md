# U7: P13 düzeltmesinin mutasyon denemeleri

Amaç: "tabloya eklenmeyen ret ayrı sayılır ve 'yazıldı' denmez" kuralının testlerle korunduğunu göstermek. Her denemede tek bir kural bilerek bozulur,
`mvnw -B -pl processing-service -am test` çalıştırılır (mutasyonsuz temel: **66 test, 0 hata**); dosya geri yazılır ve `git diff --quiet` ile temizliği doğrulanır.

| No | Bozulan kural | Çalışan | Başarısız | Kırılan testler |
| --- | --- | --- | --- | --- |
| R1 | Ekleme sonucu yok sayılır, her ret "yazıldı" kabul edilir | 66 | 3 | `ayni_bozuk_mesaj_yeniden_okunursa...`, `tabloya_eklenmeyen_ret_icin_log_yazildi_demez`, `veri_hatasi_yolunda_da_eklenmeyen_ret_ayri_sayilir` |
| R2 | Log her durumda "yazıldı" der | 66 | 2 | `tabloya_eklenmeyen_ret_icin_log_yazildi_demez`, `veri_hatasi_yolunda_da_eklenmeyen_ret_ayri_sayilir` |
| R3 | Eklenmeyen ret `reddedilen` sayacına katılır | 66 | 2 | `ayni_bozuk_mesaj_yeniden_okunursa...`, `veri_hatasi_yolunda_da_eklenmeyen_ret_ayri_sayilir` |
| R4 | Veri hatası yolu sonucu yok sayar | 66 | 1 | `veri_hatasi_yolunda_da_eklenmeyen_ret_ayri_sayilir` |
| R5 | Ayrı sayaç artırılmaz | 66 | 4 | iki `BatchProcessorTest` ve iki `ProcessingMainTest` testi |
| R6 | Kapanış özetindeki denge yeni sayacı düşmez | 66 | 1 | `ProcessingMainTest.ozet_dengeyi_ve_sonucu_yazar` |
| R7 | JDBC eklemesi her zaman "eklendi" döndürür (`executeUpdate() >= 0`); birim testle yakalanamaz | 66 | 0 | yok (birim test) |

**R7 gerçek PostgreSQL ile ayrıca denendi** (T-D2 testi, ayrı `iotdb_test` veritabanı, `U7_TEST_DB_*` ortam değişkenleri):

| Durum | Çalışan | Başarısız | Hatalı | Atlanan | Kırılan test |
| --- | --- | --- | --- | --- | --- |
| Bozma yok (temel) | 4 | 0 | 0 | 0 | yok |
| R7 (`executeUpdate() >= 0`) | 4 | 1 | 0 | 0 | `PostgresEszamanlilikTest.ayni_reddedilen_mesaj_ikinci_kez_eklenmez_ve_bu_bildirilir` |

Yani JDBC'nin "çakışmada eklenmedi" bilgisi yalnızca gerçek veritabanıyla çalışan testle korunur; `U7_TEST_DB_NAME` olmadan o test atlanır.
