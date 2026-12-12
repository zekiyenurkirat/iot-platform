# U12c: `GET /api/alarm-events` eklendikten sonra ZAP yineleme taraması

Betik: `scripts/u11c-zap-taramasi.ps1 -Sonra -Klasor u12c-zap` (ayrı `iot-zap` projesi, Docker iç ağı, bilgisayara
yayımlanan port 0). Eski U11c sonuçlarının üzerine yazılmadı. Özet: `ozet-sonra.txt`.

| Koşu | FAIL | WARN | Geçen kural | 5xx | `/api/alarm-events` istekleri |
| --- | --- | --- | --- | --- | --- |
| anonim | 0 | 0 | 114 | yok | 473 × 401 |
| `viewer` | 0 | **1** | 113 | yok | 23 × 200, 470 × 400 |
| `admin` | 0 | 0 | 114 | yok | 23 × 200, 470 × 400 |

Yeni uçta uyarı yok ve sunucu hatası yok.

## `viewer` koşusundaki uyarı: "SQL Injection" (40018), yanlış alarm

ZAP `POST /api/auth/login` ucunun `password` alanı için "High" uyarısı verdi: `... AND '1'='1' --` ile
`... OR '1'='1' --` gönderilince yanıtların farklılaştığını gördü. Yeni uçla ilgisi yoktur.

**İncelemenin sonucu: açık yok.**

1. Parola SQL'e hiç girmez: `UserRepository.findByUsername` yalnızca kullanıcı adını **bağlı parametre** olarak gönderir;
   parola Java'da BCrypt ile karşılaştırılır.
2. İki saldırı dizgesi ayrı (var olmayan) kullanıcı adlarıyla çalışan API'ye yeniden gönderildi: ikisi de **401** ve
   aynı gövde.
3. Aynı adla art arda gönderilince ilk 5 istek 401, sonrakiler **429** (giriş deneme sınırı). ZAP'in gördüğü fark bu
   sayaçtır: erişim logunda giriş yanıtları 401 ve 429 öbekleri hâlinde sıralanıyor. `viewer` koşusunda sınır gerçek
   değerindedir (5); anonim koşuda yükseltildiği için uyarı çıkmaz. `admin` koşusunda aynı desen olduğu hâlde uyarı
   üretilmedi: hangi isteğin sayaca denk geldiği zamanlamaya bağlıdır.

Bulgu kod değişikliği gerektirmedi.
