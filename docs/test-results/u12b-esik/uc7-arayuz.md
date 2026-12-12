# U12b: UC7 arayüzden (eşik güncelleme)

U12'de Swagger ile yapılan UC7, bu kez web panelinden yapılır. Veri değiştiren tek işlem eşik güncellemesidir ve aynı
testte eski değere döndürülür. 55 değeri yürürlükteyken simülatör **çalıştırılmaz**. `VIEWER` ile 403 arayüzden
üretilemez (düzenleme kutusu yoktur); onun kanıtı U12'deki 108 numaralı görüntüdür.

Başlangıç (testten önce, salt okunur sorguyla): `readings` 26695, `alarms` 407, `duplicate_events` 24048,
`rejected_messages` 4; TEMPERATURE 10-50, HUMIDITY 20-80, VIBRATION 0-10.

| No | Kullanıcı | Adım | Beklenen | Gerçekleşen |
| --- | --- | --- | --- | --- |
| 116 | `viewer` | Panel, "Eşikler" sekmesi | Üç eşik, birim ve son güncellenme; kutu ve düğme yok; "yalnızca yönetici değiştirebilir" | Beklenenle aynı |
| 117 | `admin` | "Eşikler" sekmesi (değiştirmeden) | Kutular ve "Kaydet"; Nem 20-80, Sıcaklık 10-50, Titreşim 0-10 | Beklenenle aynı |
| 118 | `admin` | Sıcaklık alt eşik 60, "Kaydet" (sonra alt eşiği 10 yapın) | "Alt eşik üst eşikten küçük olmalı."; onay penceresi açılmaz | Beklenenle aynı. İstek gitmedi ("son güncellenme" değişmedi, logda satır yok); panel yenilendiği halde 60 silinmedi |
| 119 | `admin` | Üst eşik 55, "Kaydet" | Onay penceresi: "TEMPERATURE 10–50 → 10–55 olarak değiştirilsin mi?" | Onay metni beklenenle aynı. **Kusur:** 118'deki hata mesajı pencerenin arkasında duruyordu (aşağıda) |
| 120 | `admin` | Onayda "Tamam" | "Sıcaklık eşiği kaydedildi: 10–55"; tabloda 55, güncellenme zamanı yeni | Beklenenle aynı (14:37:27) |
| 121 | `admin` | Üst eşik 50, "Kaydet" | Onay penceresi: "TEMPERATURE 10–55 → 10–50 olarak değiştirilsin mi?" | Beklenenle aynı |
| 122 | `admin` | Onayda "Tamam" | "Sıcaklık eşiği kaydedildi: 10–50"; tabloda 50 | Beklenenle aynı (14:39:01) |
| 123 | (terminal) | `query-api` logu | İki satır: `10–50 → 10–55` ve `10–55 → 10–50`, `kullanıcı=admin` | Beklenenle aynı; log saatleri (11:37:27 ve 11:39:01 UTC) arayüzdeki saatlerle aynı an |
| 124 | `admin` | Düzeltmeyi doğrulama: alt 60 → "Kaydet" (hata); alt 10, üst 55 → "Kaydet"; pencere açıkken görüntü al; "İptal" | Pencerenin arkasında hata mesajı **yok**; "İptal" sonrası "Kaydedilmedi."; eşik değişmez | Beklenenle aynı. Onay penceresi açıkken arkada hata mesajı yok (görüntü 124); "İptal" sonrası "Kaydedilmedi."; eşik 10-50'de kaldı ("son güncellenme" 14:39:01) |

`Gerçekleşen` sütunu öğrencinin bildirdiği sonuçlardır; görüntüler (`docs/screenshots/116` ... `124`), veritabanı ve logla karşılaştırılmıştır.

## Kabul testinde bulunan ve düzeltilen kusur

- **Bulgu (119):** geçerli değerlerle "Kaydet"e basılıp onay penceresi açıldığında, önceki denemenin hata mesajı
  ("Alt eşik üst eşikten küçük olmalı.") ekranda duruyordu. Görüntü 121'de aynı şey önceki başarı iletisiyle görülür.
  "Tamam"dan sonra ileti "Kaydediliyor…", "İptal"den sonra "Kaydedilmedi." ile değiştiği için kusur yalnızca pencere
  açıkken görünüyordu. Veriyi etkilemiyordu.
- **Düzeltme:** doğrulama geçince eski ileti silinir ve onay penceresi bir ekran çizimi beklendikten sonra açılır
  (`web-ui/src/views/thresholds.ts`). Bekleme gerekli görüldü, çünkü tarayıcı `confirm` açıkken ekranı yeniden
  çizmeyebilir. Yazarken iletinin kalması bilinçli olarak değiştirilmedi.
- **Test:** `thresholds.test.ts`, "doğrulama geçince önceki uyarı, onay penceresi açılmadan önce silinir". Silme satırı
  kaldırılınca bu test düşer (denendi). Arayüz testleri 62/62. Ekranın gerçekten yeniden çizildiğini bu test ortamı
  gösteremez; bunu 124 numaralı kabul adımı gösterdi.

## Test sonrası denetim (asistan doldurur)

Salt okunur sorgularla yapıldı (116-123 sonrasında).

| Ne | Beklenen | Gerçekleşen |
| --- | --- | --- |
| Satır sayıları (4 tablo) | 26695, 407, 24048, 4 | 26695, 407, 24048, 4 (aynı); son okuma `09:34:42Z`, test sırasında veri gelmedi |
| Eşikler | 10-50, 20-80, 0-10 | 10-50, 20-80, 0-10 (aynı). TEMPERATURE `updated_at` `11:39:01Z` oldu; HUMIDITY ve VIBRATION değişmedi |
| Log satırları | İki güncelleme, `admin` | `TEMPERATURE 10–50 → 10–55, kullanıcı=admin` (11:37:27Z) ve `10–55 → 10–50, kullanıcı=admin` (11:39:01Z) |
