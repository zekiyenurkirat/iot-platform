# OWASP ZAP Güvenlik Taraması — Bulgular

Araç: OWASP ZAP 2.17.1 (`zaproxy/zap-stable`, API taraması). Hedef: yalnızca tarama projesindeki sorgulama API'si
(`https://localhost:8443`). Betik: `scripts/u11c-zap-taramasi.ps1`. Raporların her birinde taranan tek site budur.

## Koşular

| Koşu | Kimlik | API tanımı | Giriş deneme sınırı | Süre | FAIL | WARN | Geçen kural |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `anonim` | yok | yayımlanan | 1.000.000 (yalnızca test) | 32 sn | 0 | 0 | 114 |
| `viewer` | VIEWER | yayımlanan | 5 (gerçek) | 22 sn | 0 | 0 | 114 |
| `admin` | ADMIN | yayımlanan | 5 (gerçek) | 26 sn | 0 | 0 | 114 |
| `viewer-ornekli` | VIEWER | geçerli örnek değerli | 5 (gerçek) | 26 sn | 0 | 1 | 114 |
| `admin-ornekli` | ADMIN | geçerli örnek değerli | 5 (gerçek) | 26 sn | 0 | 1 | 114 |

Süre, tek bir tarayıcı koşusunun süresidir; ortamın açılıp kapanmasını kapsamaz.

**Neden iki tur:** İlk üç koşuda ZAP'in kendi ürettiği değerler girdi denetiminde kaldı; `viewer` ve `admin`
koşularında `/api/readings`, `/api/alarms` ve `/api/duplicates` hiç 200 döndürmedi (yalnızca 400/404). Yani sorgular
sınanmamıştı. İkinci turda API tanımının geçici bir kopyasına her parametre için geçerli bir örnek değer eklendi
(`-Ornekli`); servis değişmedi. İlk turun "0 uyarı" sonucu bu yüzden tek başına yeterli değildir.

## Erişim logunda yanıt dağılımı (ZAP istekleri)

| Koşu | İstek | 200 | 400 | 401 | 403 | 404 | 405 | 429 | 500 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `anonim` | 2639 | 1 | 37 | 2600 | 0 | 1 | 0 | 0 | 0 |
| `viewer` | 2633 | 4 | 1550 | 90 | 543 | 333 | 1 | 112 | 0 |
| `admin` | 2641 | 15 | 2033 | 90 | 55 | 335 | 1 | 112 | 0 |
| `viewer-ornekli` | 2700 | 202 | 1446 | 90 | 530 | 313 | 1 | 115 | 3 |
| `admin-ornekli` | 2716 | 222 | 1936 | 90 | 34 | 315 | 1 | 115 | 3 |

- `anonim` koşuda tek 200 yanıtı API tanımının kendisidir (`/v3/api-docs`); korumalı uçların hiçbiri veri döndürmedi.
- `GET /api/rejected-messages` VIEWER ile 247 kez 403, ADMIN ile 200/400 döndü (rol ayrımı).
- `PUT /api/thresholds/{sensorType}` VIEWER ile 239 kez 403 döndü.
- Belirteçli koşularda giriş ucunda 90 kez 401, ardından 429 döndü (deneme sınırı devrede).

## Bulgular

| No | Bulgu | ZAP düzeyi | Sınıf | Açıklama |
| --- | --- | --- | --- | --- |
| B1 | `deviceId=%00` (boş bayt) verilince `/api/readings`, `/api/alarms`, `/api/duplicates` 500 döndürüyordu | Düşük (güven: yüksek) | **Düzeltildi** | Aşağıda |
| B2 | Sunucu istemci hatası kodu döndürdü (400/401/403/404/405/429) | Bilgi | Yanlış alarm | Bu yanıtlar beklenen davranıştır: girdi, kimlik ve yetki denetimleri isteği reddediyor |
| B3 | Kimlik doğrulama isteği tespit edildi | Bilgi | Yanlış alarm | Açık değil; ZAP giriş ucunu tanıdığını bildiriyor |

### B1 — boş bayt 500 yanıtına yol açıyor

- **Neden:** PostgreSQL metin alanında boş baytı kabul etmez (`invalid byte sequence for encoding "UTF8": 0x00`).
  API bu karakteri sorgudan önce reddetmediği için veritabanı hatası 500'e dönüşüyor.
- **Belirteçsiz yol (ZAP bulmadı, elle denendi):** `POST /api/auth/login` isteğinde kullanıcı adında boş bayt olunca
  yine 500 dönüyor. Hata sırasında deneme sayacı geri alındığı için (`AuthController.java`, `attempts.release`) bu istek
  deneme sınırına takılmıyor; koddan çıkarılan bir sonuçtur, art arda istekle sınanmadı.
- **Etki:** Yanıt yalnızca zaman, durum, hata adı ve yol içeriyor; iç ayrıntı sızmıyor. Veri değişmiyor. Sorgular
  parametreli olduğu için SQL enjeksiyonu değil. Sonuç: girdi doğrulama eksikliği ve sunucu logunda gereksiz hata kaydı.
- **Doğrulama (düzeltmeden önce):** Demo API'sinde okuma istekleriyle yinelendi: üç uç ve giriş 500; satır sayıları
  değişmedi. `/api/devices/%00/latest` 400 döndürüyordu (Tomcat yol içindeki boş baytı kendisi reddediyor).

### B1 düzeltmesi ve sonrası

- **Çözüm:** `deviceId` alan beş uçta ortak modüldeki cihaz adı kuralı (`[A-Za-z0-9_-]{1,64}`); girişte kullanıcı
  adında denetim karakteri yasağı. İkisi de 400 döner; giriş denemesi sayaçta sayılır.
- **Aynı sorunun başka yerde olup olmadığı:** `HostileInputPostgresTest`, metin alan bütün girdilere (yol, sorgu,
  gövde) boş bayt, denetim karakteri, eşsiz vekil karakter ve 100-5000 karakter gönderir. Düzeltmeden önce yalnızca
  dört girdi 500 verdi (üç `deviceId` ve `username`); sonrasında hiçbiri 5xx vermiyor.
- **Testler:** `mvn test` 473/473 (atlanan yok); U8 API betiği 63/63; U9 güvenlik betiği 42/42.

| Koşu | WARN önce → sonra | 500 önce → sonra | 200 önce → sonra | 400 önce → sonra | 404 önce → sonra |
| --- | --- | --- | --- | --- | --- |
| `anonim` | 0 → 0 | 0 → 0 | 1 → 1 | 37 → 37 | 1 → 1 |
| `viewer-ornekli` | 1 → 0 | 3 → 0 | 202 → 83 | 1446 → 1802 | 313 → 79 |
| `admin-ornekli` | 1 → 0 | 3 → 0 | 222 → 103 | 1936 → 2292 | 315 → 81 |

Sonraki koşuların adları `-sonra` ekiyle: `anonim-sonra`, `viewer-ornekli-sonra`, `admin-ornekli-sonra`
(`ozet-sonra.txt`; betik `-Sonra`). Her biri FAIL 0, WARN 0, geçen kural 114; süre 33 sn, 25 sn, 25 sn.

200 ve 404 sayılarının azalmasının nedeni: ZAP'in bozduğu `deviceId` değerleri artık sorguya ulaşmadan biçim
denetiminde 400 alıyor. Önceki turda bu değerler sorguya ulaşmış ve enjeksiyon bulgusu çıkmamıştı.

## Yöntem ve sınırlamalar

- **Geliştirici taraması:** Bu, geliştiricinin kendi yaptığı otomatik bir taramadır; bağımsız bir sızma testi değildir.
  İş mantığı açıkları ve elle yapılan saldırı senaryoları kapsanmaz.
- **Yalnızca sorgulama API'si:** Mosquitto, Kafka, PostgreSQL ve web arayüzü ZAP ile taranmadı.
- **Yalıtım:** Tarama ayrı bir compose projesinde, Docker iç ağında yapıldı. API kapsayıcısında varsayılan yol yoktu ve
  bilgisayara port yayımlanmadı; bu yüzden tarayıcı başka bir hedefe ulaşamazdı. ZAP `-silent` ile çalıştırıldı.
- **Deneme sınırı:** Yalnızca anonim koşuda, yalnızca test ortamında yükseltildi (enjeksiyon denemeleri parola
  denetimine ulaşsın diye). Gerçek sınır U9'daki güvenlik testinde sınandı; belirteçli koşularda da gerçek değerdeydi.
- **Sertifika:** ZAP, tarama aracı olarak sunucu sertifikasını doğrulamaz. Projenin kendi istemcileri doğrulamaya
  devam eder.
- **Belirteç:** ZAP'e `ZAP_AUTH_HEADER_VALUE` ortam değişkeniyle verildi; tarama sürerken `docker inspect` ile
  görülebilir. Ekrana, loga ve rapora yazılmadı; kopyalanan dosyalar belirteç, parola ve anahtar için tarandı.
- **Erişim logu:** Yalnızca tarama projesinde açıktı; yöntem, yol, durum ve istemci türünü yazar.
- **Test verisi:** Tarama diskleri hazırlık denemesiyle birlikte her turda simülatörden 300 mesaj aldı; demo verisi
  bağlanmadı.
