# ADR-0014: OWASP ZAP taraması ve girdi doğrulaması (U11c)

- Durum: Kabul edildi

## Bağlam

2. rapordaki güvenlik senaryoları (T1-T6) beklenen saldırıları sınar. Tasarlanmamış girdileri denemek için otomatik bir
tarama eklendi. Etkin tarama veri değiştirebilir (eşik güncelleme) ve hedefi yanlış verilirse başka bir sisteme
saldırı olur.

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Araç | OWASP ZAP, API taraması (OpenAPI tanımından) | Burp Suite; elle deneme | Ücretli ya da yinelenemez |
| Ortam | Ayrı compose projesi, boş diskler, Docker iç ağı | Demo yığını | Veri değişebilir; yalıtım yok |
| Kimlik | Anonim, `viewer`, `admin` ayrı koşular | Tek koşu | Rol farkı görünmez |
| Girdi | Yayımlanan tanım ve geçerli örnek değerli kopyası | Yalnızca yayımlanan tanım | Sorgu parametreleri sorguya ulaşmıyordu; B1 görünmedi |
| `deviceId` | Ortak modüldeki kural, 400 | Hata işleyicisinde yakalamak | Kök neden girdi denetimi; işleyici başka hataları gizler |
| Kullanıcı adı | Denetleyicide, deneme sayıldıktan sonra | `@Pattern` | Sayaçtan önce reddeder |
| Parola uzunluğu | En çok 72 UTF-8 baytı; denetleyicide, 400 | Karakter sınırı | BCrypt sınırı bayttır |

## Sonuçlar

- Tarama `scripts/u11c-zap-taramasi.ps1` ile yinelenebilir; sonuçlar ve sınırlamalar `docs/test-results/u11c-zap/`.
- Geliştirici taramasıdır, bağımsız sızma testi değildir; yalnızca sorgulama API'si taranır.
- Boş `deviceId=` artık 400'dür (önceden 404 ya da boş liste). Web arayüzü parametreyi yalnızca doluysa gönderir.
