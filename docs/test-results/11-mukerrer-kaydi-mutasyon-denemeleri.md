# Mükerrer kaydı (V5) mutasyon denemeleri

Amaç: testlerin gerçekten bir şey yakaladığını göstermek. Her denemede kod **bilerek bozuldu**, `processing-service` ve
`query-api` testleri (`common` ile) yeniden çalıştırıldı, sonra dosya eski haline getirildi. Veritabanı testleri geçici bir
PostgreSQL kapsayıcısında (`iot-v5-deneme`) çalıştı; `iotdb` ve `iotdb_test`'e dokunulmadı.

Bozulmamış kod: 249 test, 0 hata, 0 atlanan.

| No | Bozulan kural | Kalan test | Yakalayan testler |
| --- | --- | --- | --- |
| M1 | Engellenen mükerrer kaydedilmez | 10 | `BatchProcessorTest` (7), `MukerrerKaydiPostgresTest` (3) |
| M2 | Yeniden okuma kararında Kafka zamanı karşılaştırılmaz (P13) | 2 | `JdbcReadingStoreTest`, `MukerrerKaydiPostgresTest` |
| M3 | Okuma satırına Kafka konumu yazılmaz | 2 | `MukerrerKaydiPostgresTest` (2) |
| M4 | Reddedilen satırına Kafka zamanı yazılmaz | 2 | `MukerrerKaydiPostgresTest`, `PostgresEszamanlilikTest` |
| M5 | Mükerrer listesinin varsayılanı `HEPSI` olur | 2 | `DuplicateStatsRejectedTest`, `QueryApiPostgresTest` |
| M6 | Ana "engellenen mükerrer" sayısı bütün nedenleri toplar | 2 | `DuplicateStatsRejectedTest`, `QueryApiPostgresTest` |
| M7 | Reddedilen mesajlar `VIEWER`'a da açılır | 1 | `DuplicateStatsRejectedTest` |

7 denemenin 7'si yakalandı.

**Not:** M3 ve M4 yalnızca gerçek veritabanı testleriyle yakalanıyor; bu testler `U7_TEST_DB_NAME` verilmeden çalıştırılırsa
`Skipped` görünür ve bu iki hata sahte veritabanıyla yapılan testlerden geçer.
