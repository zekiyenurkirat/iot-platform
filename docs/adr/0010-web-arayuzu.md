# ADR-0010: Web arayüzü: sade TypeScript, Vite, düzenli yenileme (U8b)

- Durum: Kabul edildi

## Bağlam

2. ara rapor grafik arayüz öngörmüyordu (DY-10). Danışmana gösterim için, sistemin ne yaptığını canlı gösteren küçük bir panel
isteniyor: özet sayılar, son kaydedilen okumalar, alarmlar, engellenen mükerrerler ve (yöneticiye) reddedilen mesajlar.

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Çatı | Yok: TypeScript ve tarayıcının kendi arayüzleri; çalışma anında bağımlılık yok | React, Vue | İki ekran için fazla; her satır anlaşılıp savunulabilmeli |
| Araçlar | Vite (derleme), Vitest + jsdom (test), TypeScript (tip denetimi); yalnızca geliştirme bağımlılığı | Derlemesiz düz JavaScript | Tip hataları ve test olmazdı |
| Canlılık | 3 saniyede bir istek; yeni tur öncekisi bitmeden başlamaz, sekme gizliyken durur | SSE, WebSocket | API'ye yeni bir kanal ve yetki yolu eklemek gerekirdi; bu ölçekte yoklama yeterli |
| Belirteç | `sessionStorage` | Yalnızca bellek; `localStorage`; HttpOnly çerez | Bellek: yenilemede giriş gider. `localStorage`: tarayıcı kapansa da kalır. Çerez: API değişikliği ve CSRF koruması ister |
| Süre | `expiresIn` ile hesaplanır; dolunca ya da 401 gelince belirteç silinir, yenileme durur, giriş ekranı açılır | Yalnızca 401 beklemek | Süresi dolan belirteçle istek atmaya gerek yok |
| Dışarıdan gelen metin | Her metin metin düğümü olarak yazılır; `innerHTML` kullanılmaz. Demo modunda CSP başlığı | HTML şablonu | Reddedilen mesajın gövdesi doğrulanmamış girdidir (XSS) |
| API'ye erişim | Doğrudan, CORS ile (`http://localhost:5173`) | Vite vekil sunucusu; API'nin arayüzü sunması | Vekil yalnızca geliştirmede işe yarar. API'nin dosya sunması belirteçsiz yeni yollar açmayı gerektirirdi |
| Kesinti | Üstte belirgin uyarı, eski değerler soluk; kendiliğinden kalkar. Her isteğe 8 sn zaman sınırı | Hata sayfası; sessiz kalmak | Sunum sırasında ekran donmamalı, durum anlaşılmalı |
| Rol | `VIEWER` reddedilenler sekmesini görmez ve istek atmaz | Sekmeyi gösterip 403 vermek | Gizlemek güvenlik değildir; asıl engel API'dedir |
| Görünüm | Açık zemin, büyük sayılar, tek vurgu rengi, uyarı için tek kırmızı; Türkçe, saatler yerel. İçerik en çok 76rem; 1600 px üstünde yazı büyür, alçak ekranda kartlar sıkışır | Koyu tema, kart başına farklı renk | Projeksiyonda okunabilirlik ve tutarlılık |

## Doğrulama

- Vitest + jsdom: 36 test (istemci hata eşlemesi, oturum süresi, yenileme döngüsü, rol, XSS, kesinti uyarıları, Türkçe biçimler).
- Mutasyon denemeleri (kural bilerek bozuldu, test yakaladı): gövdenin HTML yazılması, uyarının kalkmaması, `VIEWER`'a
  reddedilenlerin açılması, yenileme turlarının binmesi, 401'de çıkış yapılmaması, çıkışta yenilemenin durmaması (6/6).
- Gerçek tarayıcı ve çalışan API (`iotdb_test`): giriş, canlı artış, API kapalı ve veritabanı erişilemez uyarıları ve
  kendiliğinden toparlanma, mükerrer ve reddedilen sekmeleri, çıkış, geçersiz belirteçle girişe dönüş.
- Gerçek veriyle demo (öğrenci): okuma +3.000 (14.525 → 17.525), engellenen mükerrer +893, alarm +132, reddedilen +0;
  veritabanı sorgusu aynı sayıları verdi (görüntüler 59-64b).
- Geniş ekran düzeltmesi 1920×1080 ve 1280×720'de sahte veriyle denetlendi (tablo yazısı 24 ve 21 px, yatay taşma yok).

## Bilinen sınırlamalar

1. HTTP: arayüz ve API yalnızca bu bilgisayarda (HTTPS U9'da).
2. `sessionStorage`'daki belirteç, sayfada çalışan betik tarafından okunabilir; XSS önlenerek ve süre kısa tutularak azaltılır.
3. Çıkış belirteci yalnızca tarayıcıdan siler; sunucuda iptal yoktur.
4. Her turda toplam sayılar `count(*)` ile hesaplanır; büyük veride maliyeti ölçülmedi.
5. Sunum `vite preview` ile yapılır; kalıcı yayın (Compose içinde) U11'de ele alınacak.
6. Reddetme nedeni teknik ayrıntı içerebilir (İngilizce ayrıştırıcı iletisi).

## Ek (U12b): eşik yönetimi

- "Eşikler" sekmesi panele yazma işlemi ekler (`PUT /api/thresholds/{sensorType}`). `VIEWER`'a kutu ve düğme
  gösterilmemesi güvenlik değil kullanım kolaylığıdır; yetkiyi API denetler (`SecurityConfig`).
- Panel 3 saniyede bir yenilendiği için eşik tablosu bir kez kurulur ve yerinde güncellenir; kullanıcının değiştirip
  kaydetmediği kutulara dokunulmaz (`views/thresholds.ts`). Alternatif, sekme açıkken yenilemeyi durdurmaktı; o zaman
  kartlar ve başka bir yöneticinin değişikliği de görünmezdi.
- Onay için tarayıcının `confirm` penceresi kullanılır (ek kod ve kütüphane yok). Metin düğümü (XSS), CSP ve belirtecin
  `sessionStorage`'da tutulması değişmedi.
- Onaydan önce eski ileti silinir ve bir ekran çizimi beklenir (`requestAnimationFrame` + `setTimeout`): `confirm` açıkken
  tarayıcı ekranı yeniden çizmeyebilir (kabul testinde bulunan kusur, DY-22 U12b-4).
- Sınır: iyimser kilit yoktur; iki yönetici aynı anda kaydederse son yazan geçerli olur, log ikisini de gösterir.
