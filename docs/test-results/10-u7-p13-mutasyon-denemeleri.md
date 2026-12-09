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
| R7 | **[birim test dışı]** JDBC eklemesi her zaman "eklendi" döndürür (`executeUpdate() >= 0`) | 66 | 0 | yok |

R7 bilerek birim test dışıdır: gerçek veritabanının "çakışmada 0 satır etkilendi" davranışına bağlıdır. Gerçek PostgreSQL ile doğrulanması U7 kanıtlarında
ya da U10'daki Testcontainers testlerinde yapılacaktır; **bu dosya onu göstermez**.
