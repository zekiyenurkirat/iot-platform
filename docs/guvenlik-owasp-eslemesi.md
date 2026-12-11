# Güvenlik testlerinin OWASP API Security Top 10 (2023) eşlemesi

Testler geliştirici tarafından yazılmış betiklerle uygulanan doğrulama senaryolarıdır; **bağımsız sızma testi değildir**.
T1-T6, 2. ara raporun Tablo 4.7 numaralarıdır ve eşlemeleri oradakiyle aynıdır.

| Test (nerede) | Ne sınıyor | OWASP 2023 | Not |
| --- | --- | --- | --- |
| T1 belirteçsiz istek (U8 betiği; U10 `AuthorizationPostgresTest`) | 7 korumalı yol 401 | API2 Broken Authentication | |
| T2 süresi dolmuş ya da değiştirilmiş belirteç (U8) | 401 | API2 | |
| Giriş: yanlış parola ve olmayan kullanıcı (U8) | aynı yanıt, benzer süre | API2 | kullanıcı varlığı sızmıyor |
| Deneme sınırı (U9 bölüm L) | 5 yanlıştan sonra 429 | API2 | API4 ile de ilişkili |
| T3 `VIEWER` ile eşik güncelleme; reddedilenler (U8, U10) | 403 | API5 Broken Function Level Authorization | |
| T4 sınır üstü sayfa boyutu (U8) | 400 | API4 Unrestricted Resource Consumption | |
| CORS: başka kaynak (U8) | 403 | API8 Security Misconfiguration | |
| Açık yollar: yalnızca giriş ve Swagger (U8 testleri) | `/.well-known` kapalı | API9 Improper Inventory Management | Swagger bilerek açık |
| Yalnızca HTTPS (T6; U9 bölüm T) | HTTP yanıt vermez | API8 | |
| Portlar yalnızca `127.0.0.1` (U9 bölüm N; U11) | ağdan erişilemez | API8 | altyapı yapılandırması |
| MQTT: anonim, yanlış parola, TLS'siz, konu yetkisi (T5, T6; U9 bölüm M) | reddedilir | API8 | MQTT bir HTTP API'si değildir; 2. rapordaki gibi benzetimle |
| CA ad kısıtlaması (U9 bölüm S) | başka ad reddedilir | API8 | taşıma güvenliği yapılandırması |
| Eksik ayarla başlamama (U9 bölüm K) | açık hata | API8 | |
| Gizli değerlerin çıktıda ve imajda olmaması (U9, U11) | 0 isabet | API8 | |
| Veritabanı rolleri (U9 bölüm D) | `permission denied` | doğrudan maddesi yok | derinlemesine savunma |
| Bozuk girdi: boş bayt, denetim karakteri, çok uzun değer (`ValidationTest`, `HostileInputPostgresTest`) | 400; 5xx yok | API8 | ZAP bulgusu B1'in testi |
| Parola 72 baytı aşamaz; deneme sayılır (`ValidationTest`, `LoginLockTest`) | 400 | API2 | BCrypt sınırı |
| OWASP ZAP API taraması, anonim ve iki rol (U11c) | FAIL 0, WARN 0 (düzeltmeden sonra) | API8 (genel tarama) | `test-results/u11c-zap/bulgular.md` |

## Test edilmeyen ya da uygulanmayan maddeler

| Madde | Durum |
| --- | --- |
| API1 Broken Object Level Authorization | Nesne bazlı sahiplik yok: giriş yapmış her kullanıcı bütün cihazları görür (tasarım). Ayrı test yok. |
| API3 Broken Object Property Level Authorization | Hiçbir uç nokta kullanıcı kaydı ya da parola özeti döndürmez; buna özel bir test yazılmadı. |
| API6 Unrestricted Access to Sensitive Business Flows | Uygulanmaz: kötüye kullanılacak bir iş akışı (satın alma, kayıt) yok. |
| API7 Server Side Request Forgery | Uygulanmaz: API kullanıcıdan adres alıp istek yapmaz. |
| API10 Unsafe Consumption of APIs | Uygulanmaz: API üçüncü taraf API kullanmaz. |
