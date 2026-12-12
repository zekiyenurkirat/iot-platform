# U12 kabul testi sonuçları

Senaryolar 2. raporun Tablo 3.3'ündeki UC3-UC7 satırlarıdır (UC1 ve UC2 simülatör senaryoları önceki adımlarda sınandı).
Test demo verisinde yapılır; **veri değiştiren tek adım UC7'deki eşik güncellemesidir** ve aynı testte eski değere döndürülür.
`Gerçekleşen` sütunu öğrencinin bildirdiği sonuçlardır; ekran görüntüleri ve veritabanı/log denetimiyle asistan tarafından karşılaştırılmıştır (aşağıdaki "Karşılaştırma" ve "Test sonrası denetim" bölümleri).
Ekran görüntüleri `docs/screenshots/` klasöründe `NN-u12-...` adlarıyla durur.

## Başlangıç durumu (testten önce, salt okunur sorguyla)

| Ne | Değer |
| --- | --- |
| `readings`, `alarms`, `duplicate_events`, `rejected_messages` satır sayısı | 26095, 375, 24048, 4 |
| Eşikler (`thresholds`) | TEMPERATURE 10-50, HUMIDITY 20-80, VIBRATION 0-10 |
| Cihaz sayısı | 10 (`sensor-001` ... `sensor-010`) |
| `sensor-001` için aralık sorgusunun beklenen sonucu | 60 kayıt (veritabanından sayıldı) |
| `sensor-001` son değeri | 23,01 (ölçüm zamanı `2026-12-10T21:02:22.179Z`) |
| `sensor-001` alarm sayısı | 44 |

## Sonuç tablosu

| Senaryo | Adımlar | Beklenen | Gerçekleşen | Ekran görüntüsü no |
| --- | --- | --- | --- | --- |
| UC3 Giriş yap, geçerli bilgi (`viewer`, `admin`) | Panelde `viewer` ve `admin` ile giriş; Swagger'da `POST /api/auth/login` (`viewer`, doğru parola) | Panel açılır (`admin`te 4. sekme "Reddedilenler" de görünür); 200 ve süreli JWT | Beklenenle aynı. `viewer` ve `admin` panele girdi; `admin`te 4. sekme "Reddedilenler" var. Swagger'da 200, `role` VIEWER, `expiresIn` 3600 (jeton görüntüde kapatıldı) | 99, 100, 102 |
| UC3 Giriş yap, hatalı bilgi | Swagger'da `POST /api/auth/login`, yanlış parola (yalnızca bir deneme) | 401 | Beklenenle aynı. 401, "Kullanıcı adı veya parola hatalı" | 101 |
| UC4 Zaman aralığına göre okumaları sorgula (`viewer`) | `GET /api/devices/sensor-001/readings`, `from=2026-12-10T21:00:00Z`, `to=2026-12-10T21:03:00Z`, `size=20` | 200; `totalItems` 60; 20 kayıt, hepsi aralıkta | Beklenenle aynı. 200, `totalItems` 60, `page` 0, `size` 20; kayıtlar aralıkta, en yeni önce | 103a, 103b |
| UC5 Cihaz listesini ve son değeri sorgula (`viewer`) | `GET /api/devices`; `GET /api/devices/sensor-001/latest` | 200, 10 cihaz; son değer 23,01 (`2026-12-10T21:02:22.179Z`) | Beklenenle aynı. 10 cihaz (`sensor-001` ... `sensor-010`); son değer 23,01, `measuredAt` `2026-12-10T21:02:22.179Z` (103a'daki ilk kayıtla aynı `eventId`) | 104a, 104b, 105 |
| UC6 Alarmları listele (`viewer`) | Panelde "Alarm" kartı ve "Alarmlar" sekmesi; `GET /api/alarms?deviceId=sensor-001` | Kart 375, alarm satırları görünür; `totalItems` 44 | Beklenenle aynı. Kart 375, "Sayfa 1 / 19 (toplam 375)", Türkçe açıklamalar; `sensor-001` için `totalItems` 44 | 106, 107a, 107b |
| UC7 Eşik güncelle, yetkisiz (`viewer`) | `PUT /api/thresholds/TEMPERATURE`, gövde `{"minValue":10,"maxValue":50}` (mevcut değer) | 403 | Beklenenle aynı. 403, "Bu işlem için yetkiniz yok"; eşik değişmedi (`updatedAt` aynı kaldı) | 108 |
| UC7 Eşik güncelle ve geri al (`admin`) | `GET /api/thresholds`; `PUT` `{"minValue":10,"maxValue":55}`; `GET`; `PUT` `{"minValue":10,"maxValue":50}`; `GET` | Önce 10-50; güncelleme 200 ve 10-55; geri alma 200; sonda 10-50 | Beklenenle aynı. İlk `GET` 10-50 (bu `GET` `viewer` jetonuyla alındı; eşik okuma `VIEWER`a da açık); `PUT` 200, 10-55 (`admin`); `GET` 10-55; geri alma `PUT` 200, 10-50; son `GET` 10-50 (110'dan sonrası `admin` jetonuyla; ayrıntı aşağıda) | 109, 110, 111, 112, 113 |

### Kimin jetonuyla alındı

| Görüntü | İstek | Kullanıcı |
| --- | --- | --- |
| 109 | `GET /api/thresholds` | `viewer` (öğrenci bildirdi) |
| 110, 112 | `PUT /api/thresholds/TEMPERATURE` | `admin` (`query-api` logu da `kullanıcı=admin` diyor) |
| 111, 113 | `GET /api/thresholds` | `admin` (öğrenci bildirdi) |

Öğrencinin bildirdiği ek bilgi: 110'daki ilk denemede, Swagger'da hâlâ `viewer` jetonu seçiliyken 403 alındı; ardından "Authorize"da `admin`e geçilip istek yinelendi. Bu ilk 403'ün görüntüsü alınmadı. Veritabanı ve log bununla çelişmiyor: eşiği yalnızca `admin` kaynaklı iki güncelleme değiştirdi, `viewer` kaynaklı güncelleme satırı yok. Yalnızca 109 `viewer` jetonuyla, 110 (ikinci deneme), 111, 112 ve 113 `admin` jetonuyla alındı.

## Karşılaştırma: görüntüler, veritabanı ve log

Görüntülerdeki değerler, aynı yanıtların veritabanındaki karşılıklarıyla ve `query-api` loguyla çapraz kontrol edildi.

| Ne | Görüntüde | Veritabanında / logda |
| --- | --- | --- |
| UC4 aralıktaki kayıt sayısı | `totalItems` 60 (103b) | `sensor-001`, `[21:00:00Z, 21:03:00Z)` aralığında 60 satır |
| UC4 sayfadaki 20 kaydın sınırı | İlk kayıt `21:02:22.179Z` (103a), son kayıt `21:02:10.328Z` (103b) | En yeni 20 kaydın en eskisi `21:02:10.328Z`; 20 kaydın tamamı aralıkta |
| UC5 son değer | 23,01, `21:02:22.179Z` (105) | `sensor-001` son okuması 23,01, `21:02:22.179Z` |
| UC5 cihaz sayısı | `sensor-001` ... `sensor-010` (104a, 104b; yanıt gövdesi ortası görüntüde görünmüyor) | `devices` tablosunda 10 satır |
| UC6 alarm sayısı | Kart 375, sayfa 1/19 (106); `sensor-001` için 44 (107b) | `alarms` 375 satır; `sensor-001` için 44 |
| UC7 güncelleme zamanı | `updatedAt` 20:53:49.722Z (110) ve 20:57:18.347Z (112) | Log: 20:53:49.730Z ve 20:57:18.351Z (aynı iki istek) |

Gözlemler:
- Panel açıklamaları Türkçe ("Üst eşik 50 üzerinde"), API yanıtındaki `message` alanı ise ASCII yazılmıştır ("deger 79.99 ust esik 50.0 uzerinde"). İkisi aynı alarm kaydından gelir; Türkçe metni panel üretir. Bu bir kusur değil, kayıt biçimidir.
- Engellenen mükerrer kartı 2.576; altındaki ayrıntı (12.530 ve 8.942) ile toplamı 24048'dir ve `duplicate_events` satır sayısıyla örtüşür.

## Test sonrası denetim

Salt okunur sorgularla, alarm demosu çalıştırılmadan önce yapıldı.

| Ne | Beklenen | Gerçekleşen |
| --- | --- | --- |
| Satır sayıları (4 tablo) | 26095, 375, 24048, 4 | 26095, 375, 24048, 4 (aynı) |
| Son okumanın ölçüm zamanı | Değişmemeli | `2026-12-10 21:02:22.679+00` (veri eklenmedi) |
| Eşikler | TEMPERATURE 10-50, HUMIDITY 20-80, VIBRATION 0-10 | TEMPERATURE 10-50, HUMIDITY 20-80, VIBRATION 0-10 (aynı) |
| `query-api` logunda "Eşik güncellendi" | İki satır (55'e ve 50'ye), kullanıcı `admin` | İki satır: `TEMPERATURE min=10.0 max=55.0 kullanıcı=admin` ve `TEMPERATURE min=10.0 max=50.0 kullanıcı=admin` |
| `viewer`ın 403 aldığı istek eşiği değiştirdi mi | Hayır | Hayır; logda `viewer` kaynaklı güncelleme satırı yok |
| Kapsayıcılar | Hepsi çalışıyor | 7 kapsayıcının hepsi `Up` (query-api, mosquitto, postgres, kafka `healthy`) |

**Eşik değeri geri döndü, ama `updated_at` damgası döndürülemez.** TEMPERATURE satırının `updated_at` değeri testten önce `2026-12-10T13:01:00.350030Z` idi (109), testten sonra `2026-12-11T20:57:18.347765Z`. Değerler (10 ve 50) eski haline döndü; zaman damgası ise yazma anını gösterdiği için eski değerine dönmez. HUMIDITY ve VIBRATION satırlarının damgaları değişmedi. Bu beklenen davranıştır ve izlenebilirlik açısından olumludur: eşiğin ne zaman değiştirildiği kayıtlı kalır.

## Sonuç

UC3-UC7'nin yedi senaryosunun yedisi beklenen sonucu verdi. Yetkisiz istekler reddedildi (401, 403), yetkili `admin` eşiği güncelledi ve geri aldı, veri tablolarına başka hiçbir değişiklik olmadı.

Sınırlar:
- Kabul testi demo verisinde, tek makinede, el ile yapıldı; yük altında değil. Yük sonuçları U11b'dedir.
- UC4 ve UC5'te yalnızca bir cihazın (`sensor-001`) sorguları sınandı; cihaz listesinin tamamı veritabanıyla sayı olarak doğrulandı.
- Test dışında kalan senaryolar (UC1 ve UC2) önceki adımlarda sınanmıştır.

## Alarm demosu (kabul testinden sonra)

Kabul testinin parçası değildir; alarm üretimini göstermek için ayrıca, öğrenci tarafından çalıştırıldı.

```
docker compose run --rm simulator --count=600 --rate=20 --anomaly-rate=0.05 --duplicate-rate=0
```

Simülatör özeti (görüntü 114): 600 benzersiz gönderildi, 0 mükerrer, 600 `PUBACK`, hata 0, onaysız 0, süre 31,10 sn, ortalama 19,3 mesaj/sn, sonuç `TAMAM`.

| Ne | Demo öncesi | Demo sonrası (veritabanı) | Panelde (görüntü 115) |
| --- | --- | --- | --- |
| `readings` | 26095 | 26695 (+600) | 26.695 (+600) |
| `alarms` | 375 | 407 (+32) | 407 (+32), "Sayfa 1 / 21" |
| `duplicate_events` | 24048 | 24048 (+0) | "Engellenen mükerrer" +0 |
| `rejected_messages` | 4 | 4 (+0) | 4 (+0) |
| Eşikler | 10-50, 20-80, 0-10 | Değişmedi | |

Veritabanı doğrulaması (salt okunur):
- Yeni 600 okumanın 600'ü ayrı `eventId` taşıyor, 10 cihazdan geliyor.
- Yeni okumalardan eşik dışında kalan 32'dir ve 32 alarm kaydı vardır; her biri ayrı bir okumaya bağlıdır (`uq_alarms_reading_id`). Eşik dışı olup alarmsız kalan okuma yoktur.
- Türlere göre: nem 14 (90,79-99,42 %), sıcaklık 11 (60,92-79,89 °C), titreşim 7 (21,42-28,44 mm/s). Toplam 32.
- Oran 32/600 = %5,3 (ayar %5; simülatör rastgele seçtiği için tam 30 olması beklenmez).
