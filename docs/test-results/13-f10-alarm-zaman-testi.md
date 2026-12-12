# F10: alarm listesinin zaman aralığı süzmesi

Gereksinim (2. rapor, F10): "API alarm kayıtlarını zaman aralığına göre listeler."

## Sınanan davranış

`GET /api/alarms` süzmeyi **alarmın oluşma zamanına** (`alarms.created_at`, işleme servisinin alarmı yazdığı an) göre
yapar; okumanın ölçüm zamanına (`measured_at`) göre değil. Aralık **başlangıç dahil, bitiş hariçtir**
(`from <= created_at < to`).

Test: `QueryApiPostgresTest.alarm_listesi_olusma_zamanina_gore_suzulur_from_dahil_to_haric` (gerçek PostgreSQL,
Testcontainers). Bütün okumaların ölçüm zamanı bilerek aralığın dışındadır.

| Alarmın oluşma zamanı | `from` ve `to` | yalnız `from` | yalnız `to` |
| --- | --- | --- | --- |
| `from`'dan 1 ms önce | yok | yok | var |
| tam `from` anında | var | var | var |
| aralığın içinde | var | var | var |
| tam `to` anında | yok | var | yok |
| `to`'dan 1 ms sonra | yok | var | yok |
| **Beklenen ve dönen sayı** | **2** | **4** | **3** |

Her istekte dönen kayıtların kimlikleri, sırası (en yeni önce) ve `totalItems` denetlenir.

## `mvn test` sonucu

| Modül | Test | Hata | Atlanan |
| --- | --- | --- | --- |
| common | 99 | 0 | 0 |
| simulator | 108 | 0 | 0 |
| ingestion-service | 69 | 0 | 0 |
| processing-service | 92 | 0 | 0 |
| query-api | 148 | 0 | 0 |
| **Toplam** | **516** | **0** | **0** |

`BUILD SUCCESS`. Bu testten önce toplam 515 idi (query-api 147).

## Bozma denemeleri

Her denemede `AlarmRepository.java` tek yerden bilerek bozuldu ve yalnızca bu test çalıştırıldı. Sonrasında dosya özgün
içeriğiyle geri yazıldı; `git diff` uygulama kodunda fark göstermedi.

| No | Bozulan kural | Test kırıldı mı |
| --- | --- | --- |
| B1 | Bitiş dahil yapıldı (`<` yerine `<=`) | Evet (1 test, 1 hata) |
| B2 | `from` koşulu kaldırıldı | Evet (1 test, 1 hata) |
| B3 | Başlangıç hariç yapıldı (`>=` yerine `>`) | Evet (1 test, 1 hata) |
| B4 | `from` süzmesi ölçüm zamanına çevrildi (`r.measured_at`) | Evet (1 test, 1 hata) |

## Kapsam

Uygulama kodu değişmedi. `to` süzmesinin ölçüm zamanına çevrilmesi ayrıca denenmedi.
