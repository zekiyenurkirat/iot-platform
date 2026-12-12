# U12b: UC7 arayüzden (eşik güncelleme)

U12'de Swagger ile yapılan UC7, bu kez web panelinden yapılır. Veri değiştiren tek işlem eşik güncellemesidir ve aynı
testte eski değere döndürülür. 55 değeri yürürlükteyken simülatör **çalıştırılmaz**. `VIEWER` ile 403 arayüzden
üretilemez (düzenleme kutusu yoktur); onun kanıtı U12'deki 108 numaralı görüntüdür.

Başlangıç (testten önce, salt okunur sorguyla): `readings` 26695, `alarms` 407, `duplicate_events` 24048,
`rejected_messages` 4; TEMPERATURE 10-50, HUMIDITY 20-80, VIBRATION 0-10.

| No | Kullanıcı | Adım | Beklenen | Gerçekleşen |
| --- | --- | --- | --- | --- |
| 116 | `viewer` | Panel, "Eşikler" sekmesi | Üç eşik, birim ve son güncellenme; kutu ve düğme yok; "yalnızca yönetici değiştirebilir" | |
| 117 | `admin` | "Eşikler" sekmesi (değiştirmeden) | Kutular ve "Kaydet"; Nem 20-80, Sıcaklık 10-50, Titreşim 0-10 | |
| 118 | `admin` | Sıcaklık alt eşik 60, "Kaydet" (sonra alt eşiği 10 yapın) | "Alt eşik üst eşikten küçük olmalı."; onay penceresi açılmaz | |
| 119 | `admin` | Üst eşik 55, "Kaydet" | Onay penceresi: "TEMPERATURE 10–50 → 10–55 olarak değiştirilsin mi?" | |
| 120 | `admin` | Onayda "Tamam" | "Sıcaklık eşiği kaydedildi: 10–55"; tabloda 55, güncellenme zamanı yeni | |
| 121 | `admin` | Üst eşik 50, "Kaydet" | Onay penceresi: "TEMPERATURE 10–55 → 10–50 olarak değiştirilsin mi?" | |
| 122 | `admin` | Onayda "Tamam" | "Sıcaklık eşiği kaydedildi: 10–50"; tabloda 50 | |
| 123 | (terminal) | `query-api` logu | İki satır: `10–50 → 10–55` ve `10–55 → 10–50`, `kullanıcı=admin` | |

## Test sonrası denetim (asistan doldurur)

| Ne | Beklenen | Gerçekleşen |
| --- | --- | --- |
| Satır sayıları (4 tablo) | 26695, 407, 24048, 4 | [YAPILACAK: test sonrası sorgu] |
| Eşikler | 10-50, 20-80, 0-10 | [YAPILACAK: test sonrası sorgu] |
| Log satırları | İki güncelleme, `admin` | [YAPILACAK: log sorgusu] |
