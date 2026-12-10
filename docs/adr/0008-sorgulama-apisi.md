# ADR-0008: Sorgulama API'si: Spring Boot, HS256 JWT, rol bazlı yetki (U8)

- Durum: Kabul edildi

## Bağlam

Kullanıcılar (ve U8b'de eklenecek web arayüzü) okumaları, alarmları ve eşikleri REST API üzerinden görür; eşiği yalnızca
yönetici değiştirir. Başarı kriteri: yetkisiz istekler reddedilir. 2. rapor yedi uç nokta, `ADMIN` / `VIEWER` rolleri ve JWT
tanımlar.

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Çatı | Spring Boot 4.1 (webmvc, security, jdbc, validation) | Sade Java HTTP sunucusu | Güvenlik filtreleri, doğrulama ve hata yanıtları hazır ve sınanmış; kendi güvenlik kodumuzu yazmak risklidir. Diğer servisler sade Java'dır (ADR-0007); API'de çatının getirisi gerçek |
| Veri erişimi | `JdbcClient` ve açık SQL | JPA / Hibernate | Birkaç sorgu var; SQL görünür kalır, eşleme sürprizi ve ek bağımlılık olmaz |
| Belirteç | Spring Security **resource server** + Nimbus, **HS256**, anahtar `JWT_SECRET` (en az 32 bayt, yoksa uygulama başlamaz) | jjwt ve elle yazılmış filtre; RS256 | Doğrulama kodunu elle yazmamak. RS256, belirteci üreten ile doğrulayan **ayrı** servisler olduğunda anlamlıdır; burada ikisi aynı servis, tek anahtar yeterli |
| Doğrulanan alanlar | İmza, algoritma (HS256 sabit), yayıncı (`iss`), süre (`exp`, 60 sn saat payı); rol `role` talebinden | Algoritmayı belirteçten okumak | Belirtecin kendi söylediği algoritmaya güvenmek bilinen bir açıktır |
| Süre | 60 dakika (`JWT_TTL_MINUTES`); yenileme belirteci yok | Yenileme belirteci, iptal listesi | Bu ölçek için fazla kod; sınırlama olarak yazıldı |
| Parola | `users` tablosundaki BCrypt özeti (maliyet 10, V3'te pgcrypto ile üretilir) `BCryptPasswordEncoder` ile karşılaştırılır | Spring'in bellek içi kullanıcıları | Kullanıcılar veritabanında (2. rapor ER modeli) |
| Kullanıcı yoksa | Aynı maliyette **sahte özetle bir karşılaştırma yapılır**; yanlış parola ile aynı 401 gövdesi döner | Hemen 401 dönmek | Hemen dönülürse yanıt belirgin kısalır ve hangi kullanıcı adlarının var olduğu süreden anlaşılır |
| Yetki | `PUT /api/thresholds/**` yalnızca `ADMIN`; diğer `/api/**` `ADMIN` ya da `VIEWER`; belirteçsiz açık yollar **yalnızca giriş ve Swagger**; geri kalan her yol kapalı (`/logout` kapatıldı, `/error` yalnızca sunucunun kendi hata yönlendirmesine açık, `/.well-known/**` ayrı bir kapalı zincirde) | Yalnızca denetleyicilerde ek açıklama | Tek yerde, varsayılanı "reddet" olan kural; yeni uç nokta unutulursa açık kalmaz |
| CSRF | Kapalı | Açık | Kimlik çerezle değil `Authorization` başlığıyla taşınır; tarayıcı bunu kendiliğinden eklemez |
| CORS | Yalnızca `CORS_ALLOWED_ORIGINS` (varsayılan `http://localhost:5173`); `*` reddedilir | Her kaynağa izin | Arayüzün adresi bilinir |
| Sayfalama | `page` / `size` (varsayılan 20, en çok 100); "son N" için `limit` (varsayılan 50, en çok 200); sınır aşımı **400** | Sessizce üst sınıra indirmek | İstemci, istediğinden az veri aldığını fark etmeyebilir. Üst sınır olmazsa tek istek bütün tabloyu belleğe alırdı |
| İki "son" kavramı | `/api/readings`: **son kaydedilen** okumalar (`id` sırası). `/api/devices/{id}/latest` ve sayfalı liste: **ölçüm zamanı** sırası | Tek sıralama | `id` birincil anahtardır, sıralaması ucuzdur ve arayüzde "yeni ne geldi" sorusunu yanıtlar; geç gelen bir okuma ölçüm zamanında eski olabilir, bu yüzden ikisi ayrı adlandırıldı |
| Hata biçimi | `application/problem+json` (RFC 9457); iç hata ayrıntısı dönmez | Özel JSON | Standart biçim, Spring'de hazır |
| Dinlenen adres | `server.address` varsayılanı **127.0.0.1**; `SERVER_ADDRESS` ile değiştirilir | Spring Boot varsayılanı (bütün arayüzler) | U9'a kadar trafik şifresiz; ortak ağda parola ve belirteç başkalarının erişimine açılmamalı. U11'de konteyner içinde `0.0.0.0` verilecek |
| Veritabanı yok | Bağlantı kurulamaması ya da kopması **503** (`DatabaseUnavailableHandler`); SQL ve veri hataları 500 kalır | Varsayılan 500 | Sorun istekte ya da kodda değil, bağımlı serviste; istemci "sonra yeniden dene" bilgisini alır |
| API belgesi | springdoc (Swagger UI), `Authorize` ile belirteç; `SWAGGER_ENABLED=false` ile kapanır | Yalnızca README | Uç noktaları tarayıcıdan denemek ve göstermek için |
| Eşik güncelleme | Veritabanına yazılır; işleme servisi bir sonraki toplu işlemde okur (ADR-0007) | İşleme servisine bildirim | Ek haberleşme gerekmez. Eski alarmlar yeniden hesaplanmaz |

## Doğrulama

- Birim / web katmanı testleri (veritabanı sahte): belirteçsiz, imzası bozuk, süresi dolmuş, başka anahtarlı ve başka yayıncılı
  belirteç 401; dinlenen adresin yalnızca 127.0.0.1 olması (gerçek sunucu, ağ adresinden bağlantı reddi); `VIEWER` ile eşik güncelleme 403; sınır aşımı ve geçersiz girdi 400; olmayan kayıt 404; olmayan kullanıcıda
  BCrypt karşılaştırması ve yanıt süresi; CORS; Swagger'ın kapatılması; belirteçsiz açık yollar (gerçek sunucu).
- Mutasyon denemeleri (kural bilerek bozuldu, test yakaladı): sahte karşılaştırmanın kaldırılması, sahte özetin maliyetinin
  düşürülmesi, `ADMIN` kuralının kaldırılması, yayıncı denetiminin kaldırılması, sayfa üst sınırının kaldırılması,
  `min >= max` denetiminin kaldırılması (6/6 yakalandı). Ayrıca `server.address` satırının silinmesi
  `ListenAddressTest` ve `ListenAddressOverrideTest` tarafından yakalandı.
- Gerçek PostgreSQL ile uçtan uca test (`QueryApiPostgresTest`, yalnızca `iotdb_test`): pgcrypto özeti ile Spring BCrypt uyumu,
  gerçek SQL sorguları.
- Çalışan API'ye karşı betik: `scripts/u8-api-testleri.ps1` (sonuç: `docs/test-results/u8-loglar/sonuc.txt`).

## Bilinen sınırlamalar

1. U9'a kadar **HTTP**: parola ve belirteç şifresiz taşınır; bu yüzden API yalnızca 127.0.0.1'i dinler. HTTPS U9'da.
2. `SERVER_ADDRESS` ile ağa açılırsa HTTPS olmadan açılmış olur (betik uyarır).
3. Girişte deneme sınırı / hesap kilitleme yok. U9'da eklenecek: art arda yanlış girişte geçici engel.
4. Belirteç iptali ve çıkış yok; süre dolana kadar geçerlidir.
5. Veritabanı kullanıcısı sahibi `iot`'tur (en az yetkili rol U9'da).
6. Sayfa numaralı sayfalamada veri akarken sayfalar kayabilir; `totalItems` için her istekte `count(*)` çalışır
   (büyük tabloda maliyeti ölçülmedi).
7. Swagger UI varsayılan olarak açıktır; gerçek kurulumda kapatılmalıdır.

> **U9 notu:** 1, 2, 3 ve 5 numaralı sınırlamalar giderildi ya da değişti: API yalnızca HTTPS'tir, girişte deneme sınırı
> vardır ve servisler en az yetkili rollerle bağlanır (ADR-0011).

## Çatının kendiliğinden açtığı yollar

İlk kurulumda "geri kalan her yol kapalı" sanılıyordu; gerçek sunucuda ölçülünce üç yolun belirteçsiz yanıt verdiği görüldü ve
kapatıldı:

| Yol | Belirteçsiz yanıt | Neden açıktı | Çözüm |
| --- | --- | --- | --- |
| `/.well-known/oauth-protected-resource` | 200 (RFC 9728 koruma bilgisi; içinde bu projede doğru olmayan bir alan) | Spring Security 7 kaynak sunucusuyla kendiliğinden yayımlar; kapatma ayarı yok | `/.well-known/**` kaynak sunucusu olmayan ayrı zincirde, her istek 401; `WWW-Authenticate` başlığından `resource_metadata` çıkarılır |
| `/error` | 500 gövdesi | Hata sayfası için yol herkese açılmıştı | Yol yerine yalnızca `ERROR` yönlendirmesi açık |
| `/logout` | 302 | Spring Security'nin varsayılan çıkış süzgeci | Kapatıldı (oturum yok) |

`OpenPathsTest` gerçek sunucuda belirteçsiz yolları dener; düzeltmeden önce bu üç madde yüzünden kalmıştı. Tarayıcının CORS ön
denetim (`OPTIONS`) isteği izinli kaynaktan belirteçsiz yanıtlanır; bu tasarım gereğidir ve veri döndürmez.
