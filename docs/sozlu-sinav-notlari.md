# Sözlü sınav notları (adım sonu soru-cevap) ve raporda dikkat edilecek ifadeler

Her adımın sonunda hocanın sorabileceği üç soru soruldu, öğrenci kendi cümleleriyle yanıtladı, eksik ve yanlışlar
düzeltildi. Aşağıda **düzeltilmiş, kısa** cevaplar var. Raporlara yalnızca gerçekten yapılmış ve ölçülmüş şeyler yazılır.

## U11: Docker Compose

Önce panelde görülebilecek iki soru, sonra öğrencinin yanıtladığı üç soru.

### 1. "Yeniden okuma 12.530, nedeni bilinmiyor 8.942" nedir, neden bu kadar yüksek?

- İkisi de **engellenmiş** (ikinci satır olmamış) mesajlardır; büyük sayı hata değil, testlerin izidir.
- `YENIDEN_OKUMA`: satırın geldiği Kafka konumu (bölüm, offset) yeniden okunmuş. `BILINMIYOR`: asıl satır V5 göçünden
  önce yazıldığı için Kafka konumu kayıtlı değil; tekrar gönderim mi yeniden okuma mı ayırt edilemiyor. Boş kurulumda 0'dır.
- Kaynak: U7'nin T-C testi (yeni bir tüketici grubuyla konuyu **baştan** okur). İki kez koştu: ilkinde 12.866 mesaj
  yeniden okundu (8.942 bilinmiyor + 3.760 yeniden okuma), ikincisinde 22.676 mesaj (8.770 yeni yeniden okuma kaydı).
  İkisinde de yeni satır 0. Aynı konum ikinci kez kaydedilmez, bu yüzden sayı her okumada katlanmaz.
- Ana sayı (2.576) yalnızca `TEKRAR_GONDERIM`'dir: gönderenin gerçekten iki kez yolladıkları.
- **"35.542 mesaj yeniden okundu ama 21.472 kayıt var":** her Kafka konumu yalnızca bir kez kaydedilir; ikinci koşu ilk koşunun 12.866 konumunu yeniden okudu, 1.204 konum da zaten `TEKRAR_GONDERIM` olarak kayıtlıydı (35.542 − 12.866 − 1.204 = 21.472).

### 2. Ölçüm 17:52:47, kaydedilme 17:53:05: kayıt neden 18 saniye geç, `received_at` nasıl yazılıyor?

- `received_at` veritabanının `now()`'u **değil**; işleme servisinin saatinden, her satır için INSERT'ten hemen önce
  yazılır (`BatchProcessor.java:152`). O saniyedeki 237 satırın 229 farklı `received_at` değeri var; arayüz yalnızca
  saniyeyi gösterdiği için aynı görünüyor.
- 18 saniye işleme yavaşlığı değil, **birikim**: E8 testinde işleme servisi Ctrl+C ile durdurulmuş, mesajlar Kafka'da
  beklemiş, yeniden başlatılınca 734 satır 3 saniyede yazılmıştı (en uzun bekleme 62 sn).
- `received_at` COMMIT'i içermez: satır, grubun COMMIT'inden sonra görünür.

Öğrenci üç soruyu kendi cümleleriyle yanıtladı; ana fikirler doğruydu. Aşağıda cevapların özü ve **Düzeltme / ekleme**
notları var.

### 3. API kapsayıcıda `0.0.0.0` dinliyor; açık değil mi?

- Kapsayıcının kendi ağı vardır; içeride yalnızca `127.0.0.1` dinleseydi Docker'ın port yönlendirmesi API'ye ulaşamazdı.
  Dışarıya açıklığı bilgisayar tarafındaki bağlama belirler: yalnızca `127.0.0.1:8443`. *(Öğrenci: doğru.)*
- **Düzeltme:** "Docker ağı içinden bağlanan da TLS ve JWT'den geçmek zorunda" tam değil: TLS zorunludur, JWT korumalı
  yollarda zorunludur; **giriş ucu ve Swagger belirteçsiz açıktır** (girişi deneme sınırı korur).
- **Ekleme:** aynı Docker ağındaki Kafka kimlik doğrulamasızdır; ağın içine girebilen biri için API'den daha zayıf yol odur.

### 4. Servisler doğru sırayla nasıl başlıyor?

Compose'daki gerçek zincir:

| Servis | Beklediği |
| --- | --- |
| `kafka-init` (konuyu açar) | `kafka` sağlıklı |
| `db-roles` | `postgres` sağlıklı |
| `flyway` | `db-roles` bitti |
| `ingestion` | `mosquitto` sağlıklı ve `kafka-init` bitti |
| `processing` | `flyway` bitti ve `kafka-init` bitti |
| `query-api` | `flyway` bitti |
| `web-ui` | hiçbiri |

- Koşullar olmasaydı servisler veritabanı, tablolar ya da konu hazır olmadan başlayıp hata verirdi. *(Öğrenci: doğru.)*
- **Düzeltme:** alım servisi veritabanını **beklemez** (veritabanına bağlanmaz); işleme servisi yalnızca göçleri değil
  konunun açılmasını da bekler. Kafka'dan **tüketen** işleme servisidir; alım servisi Kafka'ya yazar.
- **Ekleme:** `restart: unless-stopped` olduğu için koşul olmasa da servisler yeniden başlatılırdı; koşullar hatalı ilk
  denemeleri ve belirsiz başlangıcı önler. Çalışırken bağımlılık düşerse koşullar devreye girmez, servisin yeniden
  bağlanma mantığı çalışır.

### 5. `-Xmx256m` varken kapsayıcı sınırı neden daha büyük; 774 MB neyi göstermiyor?

- `-Xmx` yalnızca Java yığınını sınırlar; sınıf bilgisi, iş parçacığı yığınları, derlenmiş kod ve ağ tamponları ayrıca yer
  tutar. Sınır dar olsaydı Docker servisi bellek aşımından öldürürdü. 774 MB **boşta** ölçüldü; yük altı ve Docker
  Desktop'ın sanal makinesi dahil değil. *(Öğrenci: doğru.)*
- **Ekleme:** örnek: API boşta yaklaşık 193 MiB kullanıyor, sınırı 512 MB. Simülatör de bu toplamda yok.

## U10: otomatik testler

Öğrenci üç soruyu kendi cümleleriyle yanıtladı; ana fikirler doğruydu. Aşağıda cevapların özü ve **Düzeltme / ekleme**
notları var.

### 1. Birim testler varken neden gerçek kapsayıcılarla test? H2 neden yetmez?

- H2, PostgreSQL değildir: `ON CONFLICT ... RETURNING`, kilit davranışı, rol yetkileri ve göçlerimizdeki PostgreSQL'e özgü
  SQL orada aynı çalışmaz; H2'de geçen test gerçek veritabanını kanıtlamaz. Birim testleri mantığı, kapsayıcı testleri
  gerçek sistemlerle uyumu kanıtlar. *(Öğrenci: doğru.)*
- **Düzeltme:** "offset commit'i ve manuel onay mock ile gösterilemez" tam değil. Mock ile **kodumuzun doğru sırayla çağrı
  yaptığı** gösterilebilir (`ProcessingLoopTest`, `IngestorTest` bunu yapıyor). Gösterilemeyen, gerçek broker ve Kafka'nın
  buna nasıl karşılık verdiğidir (ör. onaylanmayan mesajın yeniden iletilmesi).
- **Ekleme:** en güçlü örnek `setManualAcks(false)`: birim testler geçiyordu, gerçek broker testi kalıyor.

### 2. Manuel onay testi nasıl anlıyor; gerçekten koruduğunu nereden biliyoruz?

- Kafka yazımı onaylanmadan MQTT onayı gitmemeli, giderse çökmede mesaj kaybolur. Test bunu gerçek broker ile kurar.
  Onayı Kafka'dan önce gönderecek şekilde kod bozulunca test kırmızıya döndü, geri alınınca yeşil oldu (denendi,
  `test-results/12-u10-mutasyon-denemeleri.md`). *(Öğrenci: doğru.)*
- **Düzeltme:** testte broker gerçek Mosquitto'dur ama **Kafka gerçek değildir**: yazımın sonucunu testin yönettiği sahte
  bir hedef kullanılır ("hiç onaylamayan Kafka" böyle kurulur).
- **Ekleme:** nasıl anlaşılıyor: servis durdurulup aynı oturumla yeniden başlatılır. Onay gitmediyse broker mesajı yeniden
  yollar; erken onay gittiyse mesaj gelmez ve test kalır.

### 3. "463 test geçti" neyi kanıtlamaz?

- Testler yalnızca denetlediklerini kanıtlar. Ölçülmedi: yük altında mesaj/sn, uzun süreli kararlılık, birden fazla işleme
  örneğiyle başarım, bağımsız sızma testi; her şey tek bilgisayarda. *(Öğrenci: doğru.)*
- **Düzeltme:** "birden fazla processing örneği" hiç sınanmadı demek yanlış olur: iki işleme döngüsü aynı mesajlarla
  aynı anda sınandı (Y4, ayrı gruplar). Sınanmayan, **aynı tüketici grubunda** birden fazla örnek (bölüm dağıtımı, ölçekleme)
  ve bunun başarımıdır.
- **Düzeltme:** "yerel ağda" değil: servisler ağa çıkmadan, aynı bilgisayarda `127.0.0.1` üzerinden konuşuyor.
- **Ekleme:** U9'da kendi güvenlik denetimlerimiz yapıldı; yapılmayan **bağımsız** sızma testidir.

## U9: güvenlik altyapısı

Öğrenci üç soruyu kendi cümleleriyle yanıtladı; ana fikirler doğruydu. 1. sorudaki bir örnek bu projede geçerli değil.
Aşağıda cevapların özü ve **Düzeltme / ekleme** notları var.

### 1. İstemci sertifikayı nasıl doğruluyor? CA'ya güvenmek neden yetmiyor?

- Sunucu el sıkışmada sertifikasını gösterir. İstemci imzanın bizim CA'ya ait olduğuna ve sürenin geçerliliğine bakar, sonra
  sertifikadaki adı bağlandığı adresle karşılaştırır. CA başka servislere de sertifika verdiği için ad denetimi gerekir.
  Yanlış adla bağlantı "hostname mismatch" ile reddedildi. *(Öğrenci: doğru.)*
- **Düzeltme:** "ad denetimi, API sertifikasını ele geçirenin broker gibi davranmasını engeller" **bu projede doğru değil**:
  broker ve API sertifikaları aynı adları taşır (`localhost`, `127.0.0.1`), ikisi de birbirinin yerine geçebilir. Ad denetimi
  **başka bir ad** için verilmiş sertifikayı engeller. Servisler ayrı adlar alınca (ör. `mosquitto`, `query-api`) ayrım yapar.
- **Ekleme:** sertifika gizli değildir. Sunucunun kimliğini kanıtlayan, el sıkışmada **özel anahtarla** attığı imzadır;
  taklit için sertifika değil özel anahtar çalınmalıdır.

### 2. Neden ayrı veritabanı rolleri? API ele geçirilirse ne olur?

- En az yetki: zarar servisin yetkisiyle sınırlı kalır. API rolü okuma silemez/ekleyemez, kullanıcıları ve tabloları
  değiştiremez; ama verileri ve BCrypt özetlerini okuyabilir, eşikleri değiştirerek alarmları susturabilir.
  *(Öğrenci: doğru.)*
- **Ekleme:** diğer yönde de sınır var: işleme servisi okuma ve alarm ekler ama kullanıcı tablosunu göremez.
- **Ekleme:** API süreci JWT anahtarını da tutar; ele geçiren `ADMIN` belirteci üretebilir.
- **Düzeltme / sınır:** rol ayrımı, saldırganın eline yalnızca **API'nin veritabanı bağlantısı** geçerse (ör. SQL enjeksiyonu)
  korur. Bu kurulumda servisler aynı Windows kullanıcısıyla çalışır; API üzerinden bilgisayarda kod çalıştırabilen biri
  `.env`'i okuyup süper kullanıcı parolasını alır. Bunu servisleri ayırmak ve her birine yalnızca kendi sırrını vermek önler.

### 3. Kafka ve PostgreSQL neden şifresiz? Kalan risk ve gerçek kurulum?

- Trafik bilgisayardan çıkmıyor (portlar yalnızca 127.0.0.1). Kalan risk: bu bilgisayardaki zararlı bir program Kafka'ya
  kimliksiz yazıp MQTT yetki denetimini atlayabilir. Gerçek kurulumda: Kafka'da TLS, SASL ve konu yetkileri; PostgreSQL'de
  sunucu adı doğrulamalı TLS; gizli bilgi kasası; ağ bölümleri. *(Öğrenci: doğru.)*
- **Düzeltme:** "trafiği dinleyebilen zaten `.env`'i okuyabilir" her zaman doğru değil. Trafiği **dinlemek** yönetici yetkisi
  ister; Kafka'ya **bağlanmak** ise hiçbir yetki istemez (başka kullanıcı hesabındaki bir süreç de bağlanır). Riskin asıl
  kaynağı budur. PostgreSQL parola istediği için aynı yoldan yazılamaz.
- **Ekleme:** şu an servisler bilgisayarda çalışıp `127.0.0.1` üzerinden bağlanıyor; Docker iç ağını yalnızca tek seferlik
  işler kullanıyor. Servisler U11'de konteynere taşınacak.

## U8b: web izleme paneli

Öğrenci üç soruyu kendi cümleleriyle yanıtladı; cevaplar doğruydu. Aşağıda cevapların özü ve **Düzeltme / ekleme** notları var.

### 1. Panel sayıları nasıl canlı güncelliyor, neden bu yöntem, bedeli ne?

- Tarayıcı 3 saniyede bir API'ye son durumu sorar (yoklama); bir tur bitmeden yenisi başlamaz, sekme gizliyken durur. API'de değişiklik gerektirmediği için seçildi;
  WebSocket ya da SSE sunucuya yeni kod isterdi. Bedeli: en çok 3 saniyelik gecikme, değişiklik olmasa da istek, çok kullanıcıda API ve veritabanı yükü.
  *(Öğrenci: doğru.)*
- **Ekleme:** gecikme "3 saniye + isteğin süresi"dir; ayrıca işleme servisi toplu işlemi COMMIT etmeden satır görünmez.
- **Ekleme:** yükün en pahalı kısmı `GET /api/stats`'taki `count(*)` sorgularıdır; büyük veride maliyeti **ölçülmedi**.

### 2. Belirteç nerede duruyor; reddedilen gövdeye betik konsa ne olur?

- `sessionStorage`'da, sekme kapanınca silinir; sayfada çalışan her kod okuyabilir, bu yüzden sayfaya zararlı kod girmemelidir. Gövdedeki betik çalışmaz: her
  metin `textContent` / metin düğümü olarak eklenir, `innerHTML` kullanılmaz; demo modunda CSP de satır içi betikleri engeller. *(Öğrenci: doğru.)*
- **Düzeltme:** `<img onerror>` testi CSP'yi **değil**, gövdenin düz metin kaldığını (HTML öğesi oluşmadığını) doğrular. CSP başlığının engellemesi ayrıca
  **denenmedi**; yalnızca `vite preview` ayarında tanımlıdır, geliştirme sunucusunda yoktur.
- **Ekleme:** iki katman var: asıl koruma metin olarak yazmak, CSP ise yedek.

### 3. `viewer` için sekmeyi gizlemek güvenlik sağlıyor mu?

- Hayır; kullanım kolaylığıdır. Güvenlik API'dedir: `viewer` belirteciyle `/api/rejected-messages` 403 döner; arayüzü atlayan da veriyi alamaz (görüntü 53).
  *(Öğrenci: doğru.)*
- **Ekleme:** rol belirtecin içindedir ve belirteç imzalıdır; `viewer` kendi rolünü `ADMIN` yapamaz. Kural otomatik testle de kilitli
  (`DuplicateStatsRejectedTest`; kural kaldırılınca test kalıyor).

## U8: sorgulama API'si ve mükerrer görünürlüğü

Öğrenci üç soruyu kendi cümleleriyle yanıtladı; ana fikirler doğruydu. Aşağıda cevapların özü ve **Düzeltme / ekleme** notları var.

### 1. 12.870 mükerrer kaydı varken "engellenen mükerrer" sayısı neden 168?

- Kayıtların çoğu gönderenin tekrarı değil: aynı Kafka konumunun yeniden okunması (T-C, çökme sonrası) ya da asıl satır V5'ten önce yazıldığı için nedeni
  belirlenemeyenler. 168 olan, aynı `eventId`'nin Kafka'nın **farklı** bir konumundan gelmesi: sensör yeniden göndermiş ya da MQTT yeniden teslim etmiş.
  *(Öğrenci: doğru.)*
- **Düzeltme:** "Sistemin engellediği şey bu, sayısı 168" eksik. Sistem **12.870'inin hepsini** engelledi (hiçbiri ikinci satır olmadı); 168 yalnızca
  bunların "gerçekten iki kez gönderilmiş" olanıdır. Yeniden okumanın engellenmesi de korumanın çalıştığı yerdir: çökme sonrası çift satır oluşmamasının nedeni.
- **Ekleme:** 12.870 = 168 tekrar gönderim + 3.760 yeniden okuma + 8.942 bilinmiyor (o anki sayılar). "Bilinmiyor" içinde de gerçek tekrar olabilir; ayırt edilemiyor.

### 2. JWT imzalı ama şifreli değil: ne demek, çalınırsa ne olur, ne var, ne eksik?

- İçerik (kullanıcı adı, rol, süre) herkesçe okunabilir, imza sayesinde değiştirilirse API reddeder. Çalınırsa süresi dolana kadar (60 dk) kullanılır. Önlemler: kısa
  süre, API yalnızca bu bilgisayarda, U9'da HTTPS. Eksik: süre dolmadan iptal edilemiyor. *(Öğrenci: doğru.)*
- **Ekleme:** güvenliğin tamamı `JWT_SECRET`'a bağlıdır: anahtarı bilen istediği rolle geçerli belirteç **üretebilir** (HS256, simetrik anahtar). Bu yüzden anahtar depoda
  değil, en az 32 bayt ve yalnızca API sürecine verilir. İçeriğe gizli bilgi konmaz (parola, özet yok).
- **Ekleme:** algoritma kodda HS256 olarak sabittir; belirtecin kendi söylediği algoritmaya güvenilmez. Yayıncı (`iss`) de denetlenir.

### 3. Kullanıcı yoksa neden hemen 401 dönmeyip sahte bir karşılaştırma yapılıyor?

- BCrypt bilerek yavaştır; hemen dönülürse yanıt süresinden hangi kullanıcı adlarının var olduğu anlaşılır. Sahte karşılaştırma aynı maliyeti harcatır, ileti de aynıdır.
  *(Öğrenci: doğru; terim: kullanıcı adı tespiti, "user enumeration".)*
- **Ekleme:** sahte özet aynı maliyetle (10) üretilmiş olmalı; maliyet 4 olsaydı fark yine görünürdü (mutasyon denemesinde test yakaladı). Ölçüm: yanlış parola 80 ms,
  olmayan kullanıcı 79 ms.
- **Dürüstlük:** "aynı süre" değil "yaklaşık aynı süre"; U8 sırasında girişte deneme sınırı yoktu (U9'da eklendi: 5 yanlış denemeden sonra 429).

## U7: ön testler

Öğrenci üç soruyu kendi cümleleriyle yanıtladı; ana fikirler doğruydu. Aşağıda cevapların özü ve **Düzeltme / ekleme** notları var.

### 1. T-D2'de kilitlenme neden oldu, buna rağmen veri neden bozulmadı?

- İki işlem aynı kayıtları ters sırayla eklemeye çalıştı; her biri diğerinin kilidini bekledi ve döngü oluştu. PostgreSQL döngüyü fark edip birini iptal etti;
  iptal edilen işlem hiçbir şey yazmamış sayıldı ve yeniden denendi. *(Öğrenci: doğru.)*
- **Ekleme:** beklenen "kilit", henüz COMMIT edilmemiş aynı `event_id`'dir: ikinci `INSERT`, birincinin işlemi bitene kadar bekler.
- **Düzeltme:** "`event_id` tekil olduğu için veri bozulmadı" yarım kalır. Üç ayrı güvence var: **çift kayıt yok** (`UNIQUE` + `ON CONFLICT`), **yarım yazma yok**
  (iptal edilen işlem tümüyle geri alınır), **kayıp yok** (yeniden denenir; serviste offset yalnızca COMMIT'ten sonra ilerler).
- Dürüstlük: testte yeniden denemeyi testin kendisi yaptı (200 ms). Serviste aynı hata `40P01` → geçici → bekle ve yeniden dene yoluna girer; bu yol bir
  kilitlenmeyle ayrıca denenmedi.

### 2. T-C neden yeni bir tüketici grubuyla yapıldı; neyi temsil ediyor, neyi etmiyor?

- Yeni grubun kayıtlı offset'i yoktur, bu yüzden bütün mesajları baştan okur. "Veritabanına yazıldı ama offset kaydedilemedi, hepsi yeniden geldi" durumunu
  temsil eder; asıl `iot-processing` grubuna dokunulmaz. Gerçek bir çökmeyi temsil etmez; o U6'daki E4'tür. *(Öğrenci: doğru.)*
- **Ekleme:** baştan okumayı sağlayan `auto.offset.reset=earliest` ayarıdır; `latest` olsaydı yeni grup eski mesajları hiç okumazdı. "Bütün mesajlar", Kafka'da
  hâlâ saklananlardır (saklama süresi 168 saat).
- **Ekleme:** gerçek bir çökmede yalnızca offset'i kaydedilmemiş son grup (en çok 500 mesaj) yeniden gelir; T-C bunun çok daha büyük hâlidir. E4'te "yazıldı ama
  offset kaydedilmedi" anı denk gelmemişti; T-C bu boşluğu tamamlar.

### 3. T-D1'de iki bölüm arasında servisi yeniden başlatmak neyi kanıtlıyor?

- Mükerrerlerin bellekte tutularak yakalanmadığını gösterir: bellek sıfırlandı, 60 sn sonra gelen eski mesajlar yine tanındı, yeni satır oluşmadı. *(Öğrenci: doğru.)*
- **Düzeltme:** "veritabanına **bakılarak**" değil: önce `SELECT` ile sorulmaz. Ekleme anında `UNIQUE(event_id)` kısıtı reddeder (`ON CONFLICT DO NOTHING` satır
  eklemez). Kod `eventId`'leri bellekte hiç tutmaz; bellekteki tek önbellek cihaz listesidir.
- **Ekleme:** korumanın zaman penceresi yoktur; satır tabloda durduğu sürece bir yıl sonra gelen kopya da eklenmez. Bu yüzden asıl kanıt 60 saniyelik gecikme
  değil, yeniden başlatmadır.

## U6: işleme servisi

Öğrenci üç soruyu kendi cümleleriyle yanıtladı; eksik ve yanlışlar düzeltildi. Aşağıda **düzeltilmiş, kısa** cevaplar var (öğrencinin doğru
söylediklerinin yanında, eklenen/düzeltilen noktalar **Düzeltme** olarak işaretli).

### 1. Offset neden veritabanı COMMIT'inden sonra kaydediliyor? İkisinin arasında servis çökerse ne olur?

- Sıra: Kafka'dan oku → tek veritabanı işleminde yaz → **COMMIT** → ancak sonra `commitSync` ile offset. `enable.auto.commit=false`.
- Önce offset kaydedilip veritabanına yazmadan çökülürse Kafka mesajları "işlendi" sayıp bir daha vermez → **kayıp**. *(Öğrenci: doğru.)*
- COMMIT ile offset kaydı arasında çökülürse aynı grup yeniden verilir; `UNIQUE(event_id)` + `ON CONFLICT DO NOTHING` bunları eklemez: satır sayısı doğru kalır,
  yalnızca mükerrer sayacı simülatörün gönderdiğinden büyük görünebilir. Doğru ölçüt **satır sayısı = benzersiz eventId**. *(Öğrenci: doğru.)*
- **Düzeltme / ekleme:** (a) Bu, Kafka'nın "en az bir kez" teslimini veritabanı kısıtıyla "etkisi tek kez"e çevirmektir; "tam bir kez" teslim değildir.
  (b) Kaydedilen offset her bölüm için **son işlenen offset + 1**'dir (bir sonraki okunacak kayıt). (c) Dürüstlük: çökme denememizde bu "COMMIT yapıldı,
  offset yok" penceresi denk gelmedi (yeniden okunan sayı, öldürme anındaki LAG'a eşitti); bu davranış yalnızca birim testle gösterildi, denendi diye söylenmez.

### 2. Mükerrer mesaj neden ikinci alarm üretmiyor? Eşik değişirse eski alarmlara ne olur?

- `INSERT ... ON CONFLICT (event_id) DO NOTHING RETURNING id` mükerrerde satır döndürmez; kod yalnızca satır (id) geldiyse eşiğe bakar. *(Öğrenci: doğru.)*
- `alarms.reading_id` UNIQUE ikinci kilittir. *(Öğrenci: doğru.)* **Düzeltme:** "kod hata yapsa bile bir okuma için en fazla bir alarm olur" kısmı kısmen doğru:
  alarm ekleme de `ON CONFLICT (reading_id) DO NOTHING` kullandığı için ikinci deneme **hata vermez, sessizce eklenmez**; bu bir güvenlik ağıdır.
  Asıl koruma birincisidir: mükerrerde `reading_id` hiç gelmediği için ikinci alarm eklemeyi **denemek** bile mümkün değildir.
- Eşik her toplu işlemin başında okunur; değişiklik **bir sonraki gruptan** geçerlidir; eski alarmlar yeniden hesaplanmaz, alarm işlendiği andaki eşiğe göredir. *(Öğrenci: doğru.)*
  **Ekleme:** grup içinde değişiklik görülmez (milisaniyeler); sınır değerin kendisi (`değer = min` ya da `= max`) alarm DEĞİLDİR (`<` / `>`, `<=` / `>=` değil).

### 3. Bozuk mesaj ve veritabanı kesintisi: servis ne yapıyor? Neden bilinmeyen hata "geçici" sayılıyor?

- Veritabanı kapanırsa işlem geri alınır, offset ilerlemez, aynı grup 1-2-4-...-30 sn aralıklarla yeniden denenir, LAG artar, veritabanı gelince sıfıra iner, kayıp olmaz. *(Öğrenci: doğru.)*
  **Ekleme:** bekleme sırasında bölümler `pause` edilir ve `poll()` sürdürülür; yoksa Kafka bizi 5 dakika (`max.poll.interval.ms`) sonra ölü sayıp gruptan atardı.
- Bozuk mesaj atlanır, `rejected_messages`'a yazılır, sayılır, offset ilerler; durdurmak bütün akışı tıkardı. *(Öğrenci: doğru.)*
  **Düzeltme (ayrıntı):** "aynı işlemde" yalnızca **şemaya uymayan** mesajlar için doğrudur (toplu işlemle birlikte yazılır). Veritabanının **kendisinin** reddettiği bir kayıtta
  (ör. NUL, `22021`) toplu işlem geri alınır, kayıtlar tek tek işlenir ve sorunlu kayıt **ayrı bir kısa işlemde** `rejected_messages`'a yazılır.
- Bilinmeyen hata geçici sayılır: sağlam bir mesajı yanlışlıkla atıp kaybetmemek için. *(Öğrenci: doğru.)* **Düzeltme:** "kalıcı hatayı geçici sanıp beklemek yalnızca gecikme yaratır"
  eksiktir: gerçekten kalıcı bir hata geçici sanılırsa **o grup sonsuza dek takılır ve arkasındaki bütün mesajlar da bekler** (hat tıkanır). Bunu sınırlayan şey, bilinen kalıcı
  sınıfların ayrılmasıdır: `22`/`23` (kayda özgü: ayrıştır, reddet) ve `28`/`3D`/`42` (yapılandırma: servis durur). Yalnızca **bilinmeyen** kodlar sonsuza dek denenir ve bu ses getirir
  (ERROR logu ve LAG artışı). Bu bilinçli bir ödünleşmedir: sessiz kayıp yerine gürültülü bekleme.
- Ek soru (olası): `received_at` neden uygulama saati? `DEFAULT now()` işlemin başlangıç anıdır; 500 satırlık grubun hepsi aynı değeri alır ve uçtan uca gecikme ölçümü (N9)
  grup süresi kadar yanılır. Bu yüzden her satır INSERT'ten hemen önce kendi saatini alır (birim testle sabitlendi).
- Ek soru (olası): neden önce `SELECT` ile bakmıyoruz? `SELECT` ile `INSERT` arasında başka bir istemci araya girebilir (yarış); tek ifade ve kısıt, kontrolü veritabanına bırakır.

## U4: Flyway şeması ve kullanıcılar

### 1. Göçleri neden ayrı bir iş çalıştırıyor? İki kez çalışmaması nasıl sağlanıyor?

- Şemanın **tek sahibi** var: tek seferlik `flyway` compose işi. Servisler (işleme, sorgulama) Flyway çalıştırmaz ve Flyway
  bağımlılığı taşımaz. Ayrıca işleme servisi henüz yok, şema için servis iskeleti yazmak gerekirdi.
- Çift çalışmaya karşı: (1) tek sahip; (2) uygulanan sürümler `flyway_schema_history` tablosuna yazılır, tekrar çalışınca
  "güncel, yapılacak göç yok" der (ölçüldü); (3) Flyway çalışırken veritabanında kilit alır, iki kopya sırayla çalışır
  (**Flyway belgesine göre; iki kopyayı aynı anda çalıştırıp denemedik**); (4) uygulanmış dosya değişirse checksum hatası.
- Uygulanmış dosyaya dokunulmaz, değişiklik yeni `V4` ile yapılır. `flyway repair` ile hatayı susturmak yanlış yoldur.
- Göç hata verirse (ör. V3 parola denetimi) servisler başlamaz: bozuk şemayla çalışmaktansa hızlı hata.
- Not: servislerin `depends_on: service_completed_successfully` ile Flyway'i beklemesi U5, U6 ve U8'de eklenecek;
  şu an böyle bir servis yok.

### 2. Neden "önce SELECT, yoksa INSERT" değil de `UNIQUE(event_id)` + `ON CONFLICT DO NOTHING`?

- SELECT sonra INSERT **yarış durumu** (race condition) üretir: iki servis aynı anda "yok" görür, ikisi de ekler.
  UNIQUE kuralını veritabanı uygular; aynı anda gelen iki eklemeden yalnızca biri kazanır.
- `ON CONFLICT DO NOTHING` ikinci eklemede hata vermez, 0 satır döner (`INSERT 0 0`, K2 kanıtında görüldü). İkinci
  ekleme birincinin bitmesini **bekler**: birinci onaylanırsa 0 satır, geri alınırsa ekler (belgelenmiş davranış).
- Alarm yalnızca satır eklendiyse üretilecek (`RETURNING id`, **U6'da yazılacak**); ayrıca `alarms.reading_id` UNIQUE
  olduğu için bir okumaya en fazla bir alarm düşer.
- **Dikkat:** "Daha hızlı" diye yazma; hız ölçülmedi (yalnızca veritabanına bir yerine iki gidiş olmaması doğru). Asıl
  sebep **doğruluk**. K2 kanıtı **sıralı** iki ekleme; eşzamanlı yazma sonradan U7 T-D2'de sınandı (iki bağlantı, tek satır).

### 3. Parolalar nasıl saklanıyor, `.env`'de değişirse ne olur, düz parola nerede görünür?

- Veritabanında düz parola yok; `pgcrypto` ile üretilen **BCrypt** hash'i var: tek yönlü, bilerek yavaş, **tuzlu**
  (aynı parola her seferinde farklı hash üretir; `gen_salt('bf', 10)` = maliyet 10).
- Yol: `.env` (gitignore'da) → compose → Flyway ortam değişkeni → V3'teki yer tutucu → PostgreSQL hash'ler. Depoda yalnızca
  yer tutucu var.
- `.env`'deki parola sonradan değişirse **giriş parolası değişmez**: V3 bir kez çalıştı. Yeni göç (`V4`) ya da yönetim
  işlemi gerekir. (`POSTGRES_PASSWORD` de yalnızca disk ilk oluşturulurken okunur.)
- Düz parola hâlâ görünür: `.env` dosyası, `docker inspect iot-flyway`, Postgres'e giden SQL metni (günlüğe yazılmıyor,
  `log_statement` kapalı), `docker compose config` çıktısı. **"Yalnızca yönetici erişir" deme:** `.env`'i kullanıcı
  hesabıyla çalışan her program okuyabilir, yedekleme ve senkronizasyon yazılımları kopyalayabilir. Yerel geliştirme için
  kabul edildi; üretimde Docker secrets gibi bir çözüm gerekir.
- **Henüz doğrulanmadı:** `pgcrypto` hash'inin Spring Security ile doğrulanması (U8'de gerçek girişle).

## U5: veri alım servisi

### 1. MQTT onayı neden Kafka onayından sonra? Kafka yazamazsa mesaj nasıl kaybolmuyor? PUBACK'ler neden geliş sırasıyla?

- PUBACK, alıcının "mesajın sahipliğini aldım" demesidir (MQTT-4.3.2-2). Gönderen (broker) PUBACK gelene kadar mesajı
  "onaylanmamış" sayar (MQTT-4.3.2-1); PUBACK gelince sorumluluğu bırakır ve siler. Kafka'ya yazmadan onay verirsek ve servis
  çökerse mesaj hem broker'dan silinmiş hem Kafka'da olmaz.
- Kafka yazamazsa onay **verilmez**. İki kademe: (1) Kafka istemcisi yeniden dener (`delivery.timeout.ms`, varsayılan 120 sn;
  Kafka'ya hiç ulaşılamıyorsa `max.block.ms`, 10 sn); (2) kesin başarısızlıkta servis bağlantıyı **ayrı bir iş parçacığında**
  keser ve yeniden bağlanır; oturum kalıcı olduğundan broker onaylanmamışları yeniden gönderir (MQTT-4.4.0-1: CleanSession=0
  ile yeniden bağlanınca zorunlu). Aynı bağlantıda yeniden gönderim beklemiyoruz: şartname zorunlu kılmıyor ve ~85 sn'lik denemede olmadı.
- Kanıt K-E: Kafka kapalıyken gönderilen 10 mesajın hiçbiri kaybolmadı (360). Kanıt, `KAFKA_DELIVERY_TIMEOUT_MS=15000` ile
  alındı (varsayılan 120000).
- Sıralı onay: MQTT-4.6.0-2, istemcinin PUBACK'leri PUBLISH'leri aldığı sırayla göndermesini zorunlu kılar. Kafka 3 bölümlü
  olduğundan onaylar sırasız gelebilir; `OrderedAcker` baştaki tamamlanmadan arkadakileri onaylamaz. Paho bu sırayı bizim yerimize
  zorluyor mu, belge bulamadık; biz kendimiz sıralı gönderiyoruz. **Bedeli:** baştaki yavaşsa arkadakiler bekler; Mosquitto
  penceresi (`max_inflight_messages 500`) bunu sınırlar.
- Yeniden bağlanınca **nesil sayacı**: eski bağlantıdan geç gelen bir Kafka onayı yeni bağlantıdaki aynı numaralı başka mesajı
  onaylayamaz.
- **Denenmeyenler:** servisin sert çökmesi (`kill -9`) denenmedi (kuramsal olarak onaylanmamışlar yeniden gelir). K-E'de Kafka'ya
  **mükerrer yazılmadı** (toplam 360 = benzersiz 360), çünkü yazımlar zaten başarısızdı; mükerrerin oluşabileceği durum, yazımın
  Kafka'da başarılı olup onayın gitmediği durumdur.

### 2. Servis kapalıyken gelen mesajlar için hangi ayarlar gerekli, sınırları neler?

- **İstemci:** `cleanSession=false`, sabit `clientId` (`iot-ingestion-1`), QoS 1 abonelik. Ayrıca servis kapanırken aboneliği
  **kaldırmayız** (kaldırsaydık broker servis yokken mesajları kuyruğa almazdı). Yayıncı da QoS 1 kullanmalı: etkin QoS ikisinin
  en düşüğüdür, QoS 0 yayın çevrimdışı kuyruğa girmez (simülatör QoS 1).
- **Broker:** `persistence true` + `mosquittodata` diski (K-F: broker yeniden başlayınca kuyruktaki 15 mesaj kaybolmadı, 375),
  `autosave_interval 10`, `max_queued_messages 100000` (varsayılan 1000), `max_queued_bytes` 64 MB; `max_inflight_messages 500`
  onay gecikmesi penceresi için (W ≥ R × L).
- **Sınırlar:** tek `clientId` = tek servis örneği; aynı kimlikle ikinci bağlantıda sunucu mevcut istemciyi atar (MQTT-3.1.4-2;
  Mosquitto'da denemedik). MQTT 3.1.1'de paylaşımlı abonelik yok, yatay ölçekleme Kafka tarafında. Kuyruk aşılırsa fazlası sessizce
  düşer (Mosquitto belgesi; denemedik). Broker sert çökerse en çok son ~10 sn kaybolabilir (denenmedi; düzgün yeniden başlatma
  denendi). QoS 0 yayıncı için garanti yok.

### 3. Geçersiz mesajı neden onaylıyoruz? İdempotent producer varken `UNIQUE(event_id)` neden gerekli?

- Geçersiz mesaj onaylanmazsa: (a) **başı tıkar**: sıralı onay yüzünden arkasındaki sağlam mesajların onayı da bekler, pencere (500)
  dolunca broker yeni mesaj yollamaz ve boru hattı durur; (b) her yeniden bağlanışta aynı mesaj tekrar gelir (zehirli mesaj,
  hiç düzelmeyecek). Bu yüzden loglanır (neden + ilk 120 karakter), sayılır ve onaylanır.
- **Bedeli:** geçersiz mesajın tam içeriği saklanmıyor, yalnızca kısaltılmış log ve sayaç var. Denetim gerekirse ileride ayrı bir hatalı
  mesaj kuyruğu (DLQ) eklenebilir; şu an **yoktur**.
- İdempotent producer yalnızca AYNI producer oturumundaki ağ yeniden denemelerini tekilleştirir. Tekilleştirmedikleri: servis
  yeniden başlayınca (yeni producer kimliği), MQTT'nin yeniden iletimi (Kademe 2 sonrası), sensörün aynı olayı iki kez göndermesi
  (simülatör mükerrer modu): Kafka bunları farklı mesaj sayar. Yalnızca `eventId`'ye bakan `UNIQUE(event_id)` + `ON CONFLICT` hepsini
  yakalar. Ek olarak Kafka → işleme servisi hattı da "en az bir kez"dir (offset veritabanından sonra ilerler), orada da mükerrer oluşabilir.
- **Düzeltme:** "K-E'deki gibi mükerrer oluştu" denemez; K-E'de mükerrer **oluşmadı** (toplam 360 = benzersiz 360).

## U3: sensör simülatörü

### 1. Simülatör neden hatayı yeniden denemiyor, bu kayıpsızlık testini nasıl etkiler?

- Simülatör **ölçüm aracıdır**: yeniden denerse gönderilen sayısı belirsizleşir ve istemeden mükerrer üretir; platformun
  kaybı ile gönderenin kaybı ayırt edilemez. Hata `failed` sayacına yazılır.
- PUBACK toplamı mükerrerleri de içerir (12 = 10 benzersiz + 2 mükerrer). Veritabanı satır sayısıyla karşılaştırılacak değer
  **benzersiz gönderilen** sayısıdır, toplam PUBACK değil.
- Kesin eşitlik (satır = benzersiz) için **hata 0 ve onaysız 0** olmalı. Onaysız mesaj belirsizdir: veritabanında olabilir
  de olmayabilir de.

### 2. Gerçekte mükerrer nasıl oluşur, simülatör nasıl taklit ediyor, fark ne?

- MQTT QoS 1'de PUBACK kaybolursa gönderen aynı mesajı DUP bayrağıyla ve aynı paket numarasıyla yeniden yollar; broker
  ikisini de iletebilir (en az bir kez teslim).
- Mükerrer yalnızca MQTT'den gelmez: veri alım servisi Kafka'ya yazıp MQTT onayını vermeden çökerse broker mesajı yeniden
  gönderir; işleme servisi veritabanına yazıp offset'i commit etmeden çökerse Kafka yeniden iletir.
- Simülatör: uygulama düzeyinde, hemen arkadan, bayt bayt aynı yeniden gönderim (yeni paket, aynı `eventId`). Gerçekte
  mükerrer **geç ve başka mesajların arasında** gelebilir; bu U7'de T-D testiyle sınanacak. UNIQUE kısıt sıradan bağımsızdır.

### 3. Parola neden komut satırı parametresi değil, hangi sızıntı yerleri kapatıldı?

- Komut satırı süreç listesinde ve PowerShell geçmişinde görünür; parola yalnızca `MQTT_PASSWORD` ortam değişkeninden
  okunur, `--password` benzeri parametreler reddedilir (çıkış kodu 2).
- Kapatılan yerler: komut satırı, ekrana yazılan ayarlar (`toString` maskeler), özet dosyası, **hata mesajı** (reddedilen
  parametrenin değeri yazılmaz). Testle kilitli.
- Ortam değişkeni de tam gizli değildir (aynı kullanıcının süreçleri okuyabilir). MQTT 3.1.1'de parola CONNECT paketinde
  **düz metin** gider; TLS olmadan ağda okunabilir, bu yüzden U9'da TLS zorunlu.

## Raporda dikkat edilecek ifadeler (yanlış iddiadan kaçınmak için)

| Yazma | Yaz |
| --- | --- |
| "ON CONFLICT daha hızlı" | "Tek gidişte, yarış durumu olmadan" (hız ölçülmedi) |
| "Flyway kilidi iki kopyayı sıraya koyar" (kesin) | "Flyway belgesine göre"; eşzamanlı çalıştırma denenmedi |
| K2'yi eşzamanlılık kanıtı saymak | K2 sıralıdır; eşzamanlı kanıt U7 T-D2'dir (`iotdb_test`, iki bağlantı) |
| "Parolalara yalnızca yönetici erişir" | "Yerel geliştirme makinesi için kabul edildi; üretimde gizli bilgi yönetimi gerekir" |
| `docker compose config` çıktısını ekran görüntüsü yapmak | Yapma: `.env` değerlerini açık yazar |
| "Hash Spring ile uyumlu" | "U8'de gerçek girişle sınanacak" |
| K2 çıktısındaki ilk `INSERT 0 1`'i mükerrer kanıtı saymak | Cihaz kaydına aittir; kanıt, ardından gelen ikinci okuma eklemesi (`INSERT 0 0`) ve `tek_satir_mi = t` |
| Kafka tüketici çıktısındaki `ERROR ... TimeoutException`'ı hata saymak | `--timeout-ms` süresi dolunca tüketici normal biçimde kapanır; hata değildir |
| "Kafka mesajları sonsuza dek tutar" | "Saklama süresi boyunca (varsayılan 168 saat) diskte tutar; tek broker, replikasyon yok" |
| Servisler Flyway'i `depends_on` ile bekliyor | "U5, U6, U8'de eklenecek" (şu an servis yok) |
| "K-E'de Kafka'ya mükerrer yazıldı" | K-E'de mükerrer oluşmadı (360 = 360); mükerrerin oluşabileceği durumlar: servis yeniden başlaması, MQTT yeniden iletimi, sensörün aynı olayı iki kez göndermesi |
| "Hatalı mesajlar ayrı kuyruğa (DLQ) gider" | Şu an yalnızca loglanır (ilk 120 karakter) ve sayılır; DLQ ileride olabilir |
| "Servis çökse de mesaj kaybolmaz" | Düzgün kapanış, Kafka kesintisi ve broker yeniden başlatma denendi; servisin sert çökmesi (`kill -9`) denenmedi |
| "Mosquitto aynı clientId'yi atar (ölçüldü)" | "Şartnameye göre (MQTT-3.1.4-2)"; Mosquitto'da denenmedi |
| "Paho PUBACK sırasını zorlar / zorlamaz" | Belge bulunamadı; biz kendimiz sıralı gönderiyoruz |
| K-E'deki `NetworkClient ... could not be established` satırlarını hata saymak | Kafka bilerek durduruldu, beklenen uyarılar; asıl kanıt `Bağlantı yenileniyor` ve sayaçlar |
| "İşleme servisi çökse de hiçbir şey kaybolmaz" | "İşlem ortasında sert sonlandırma denendi (geçici veritabanı, ayrı konu): kayıp ve çift satır yok. 'COMMIT yapıldı, offset yok' penceresi denk gelmedi; birim testle gösterildi" |
| "Saniyede 1000 mesaj işleniyor" | "Ölçülmedi. Tek gözlem: yaklaşık 800 yeni satır/sn (yük testi değil). Hedef 4. raporda k6 ile ölçülecek" |
| "İki servis örneği eşzamanlı yarışta test edildi" | "Eşzamanlılık iki veritabanı bağlantısı ve iki işlemci nesnesiyle sınandı (T-D2); iki ayrı servis süreciyle yapılan duman denemesinde kazanan hep aynıydı" |
| "received_at gerçek yazılma (COMMIT) anıdır" | "INSERT'ten hemen önce alınan uygulama saatidir; satır grubun COMMIT'inden sonra görünür" |
| "Eşik değişince alarmlar güncellenir" | "Geriye dönük yeniden hesaplanmaz; yeni eşik sonraki gruptan itibaren geçerli" |
| "Bozuk mesajlar silinir" | "Atlanır ama `rejected_messages` tablosunda neden ve kısaltılmış gövdesiyle saklanır" |
| "İşleme servisi Spring Boot uygulaması" | "Sade Java; Spring Boot yalnızca bağımlılık sürümlerini yönetiyor ve jar paketliyor (DY-8)" |
| "Servis veritabanına en az yetkiyle bağlanır" | "Şimdilik sahip kullanıcı `iot`; en az yetkili rol U9'da" |
| "E7'deki bağlantı hatası zamanlama sorunuydu, bekleme ekleyip çözdük" | "Kök neden bilinmiyor, testin tekrarında geçti" |
| "U6 testleri elle yapıldı" | "E0-E7 otomatik betikle (`u6-kanit-testleri.ps1`), E8 elle" |
| "Ad denetimi API sertifikasıyla broker taklidini önler" | "İki sertifika aynı adları taşıyor; ad denetimi yalnızca başka ad için verilmiş sertifikayı reddeder" |
| "İşleme servisi TLS ile bağlanır" | "TLS simülatör, broker ve alım servisi arasında; Kafka ve PostgreSQL bağlantıları şifresiz" |
| "Sistem güvenli" | "Yerel kurulum için: MQTT ve API TLS ve kimlik doğrulamalı; Kafka kimlik doğrulamasız (bilinen sınırlama)" |
| "Manuel onay testi gerçek Kafka ile yapıldı" | "Broker gerçek Mosquitto; Kafka yazımının sonucunu test yönetiyor" |
| "463 test sistemin doğru olduğunu kanıtlar" | "Denetlenen davranışlar sınandı; yük, ölçekleme ve bağımsız sızma testi yapılmadı" |

## API uç noktaları (OpenAPI tanımından) ve 2. rapordaki Tablo 4.5'e göre fark

| Yöntem ve yol | Ne yapar | Yetki | Tablo 4.5'e göre | Kayıt |
| --- | --- | --- | --- | --- |
| `POST /api/auth/login` | Giriş yapar, süreli JWT döndürür | Herkes | Değişti: yanıtta `tokenType`, `role`; 429 deneme sınırı; 400; 503 | DY-11 (U8-5, U8-7), DY-14 (U9-3), DY-19 |
| `GET /api/devices` | Cihaz listesi | VIEWER, ADMIN | Aynı | |
| `GET /api/devices/{id}/readings` | Bir cihazın okumaları (zaman aralığı, sayfalı) | VIEWER, ADMIN | Değişti: sayfa boyutu üst sınırı ve biçimsiz `id` 400; yanıtta ek alanlar | DY-11 (U8-5, U8-6), DY-19 |
| `GET /api/devices/{id}/latest` | Cihazın ölçüm zamanına göre son değeri | VIEWER, ADMIN | Değişti: biçimsiz `id` 400; yanıtta ek alanlar | DY-11 (U8-5), DY-19 |
| `GET /api/alarms` | Alarmlar (zaman aralığı, cihaz filtresi, sayfalı) | VIEWER, ADMIN | Değişti: `deviceId` filtresi ve sayfalama; 400 | DY-11 (U8-4), DY-19 |
| `GET /api/thresholds` | Eşik değerleri | VIEWER, ADMIN | Aynı | |
| `PUT /api/thresholds/{sensorType}` | Eşik değerini günceller | ADMIN | Aynı | |
| `GET /api/readings` | Son kaydedilen okumalar (tümü ya da bir cihaz) | VIEWER, ADMIN | **Eklendi** | DY-11 (U8-3), DY-19 |
| `GET /api/duplicates` | Engellenen mükerrerler | VIEWER, ADMIN | **Eklendi** | DY-12 (V5-4), DY-19 |
| `GET /api/stats` | Toplam sayılar | VIEWER, ADMIN | **Eklendi** | DY-12 (V5-4) |
| `GET /api/rejected-messages` | İşleme servisinin reddettiği mesajlar | ADMIN | **Eklendi** | DY-12 (V5-4) |
| `GET /api/alarm-events` | Art arda eşik dışı okumaların olay özeti (en son 5000 alarm) | VIEWER, ADMIN | **Eklendi** | DY-23 |

- Toplam 12 uç: Tablo 4.5'teki 7'nin hepsi duruyor (**kaldırılan yok**), 5 uç eklendi.
- OpenAPI tanımında olmayan ve belirteç istemeyen yollar: `/v3/api-docs` ve Swagger arayüzü (DY-10; `SWAGGER_ENABLED`).
- Tanımlı olmayan her yol kapalıdır (`anyRequest().denyAll()`).

## U11c: güvenlik taraması ve B1

- **ZAP ne yapar?** OpenAPI tanımındaki uçlara bozuk ve saldırı benzeri değerler gönderir, yanıtları inceler.
- **Neden ayrı projede?** Etkin tarama veri değiştirebilir; iç ağ sayesinde başka bir hedefe ulaşamaz.
- **Bulgu:** boş bayt 500 döndürüyordu; girdi doğrulamasıyla 400 oldu (önce / sonra: `bulgular.md`).
- **Sınır:** geliştirici taramasıdır; bağımsız sızma testi değildir.

## U11c: sorular ve düzeltilmiş cevaplar

### 1. İlk ZAP koşuları temiz çıktı ama kodda hata vardı. Neden görülmedi?

- ZAP'in ürettiği değerler girdi denetiminde kalıyordu (400/404). `viewer` ve `admin` koşularında `/api/readings`,
  `/api/alarms`, `/api/duplicates` hiç 200 döndürmedi: sorgular sınanmadan "bulgu yok" denmişti.
- Erişim logundan fark edildi; API tanımının kopyasına geçerli örnek değerler eklenip yinelenince 500 göründü.
- Giriş ucundaki aynı hatayı ZAP ikinci turda da bulmadı; **koda bakarak** bulundu.
- Ders: aracın "temiz" sonucu, isteklerin nereye ulaştığı denetlenmeden yeterli değildir.

### 2. Boş bayt neden 500'e yol açıyordu? Düzeltme neden girdi denetiminde?

- PostgreSQL metinde boş baytı kabul etmez; API önceden reddetmediği için sorgu hata verdi ve 500 döndü.
- Kötü girdi kapıda reddedilmeli. Veritabanı hatalarını hata işleyicisinde topluca 400'e çevirmek gerçek arızaları da
  gizlerdi.
- `deviceId` için **beyaz liste** (yalnızca `[A-Za-z0-9_-]{1,64}`): izin verilen bellidir, unutulan karakter olmaz.
  Kullanıcı adında ise **kara liste** (yalnızca denetim karakteri yasak): adlarda Türkçe harf gibi karakterler serbest
  kalsın diye. "Her yerde beyaz liste kullandım" deme.

### 3. Taramayı neden ayrı, iç ağlı projede yaptın? Bu tarama neyi kanıtlamaz?

- Etkin tarama veri değiştirebilir (ör. eşikler): demo verisi korunsun diye ayrı proje ve ayrı diskler. İç ağ sayesinde
  ZAP internete ve bilgisayardaki başka servislere ulaşamazdı.
- Sistemin güvenli olduğunu kanıtlamaz: yalnızca ZAP'in **denediği girdilerle bulamadığını** gösterir; açık olmadığını
  göstermez. Yalnızca sorgulama API'si tarandı (Mosquitto, Kafka, PostgreSQL, web arayüzü değil).
- Güvenlik altyapısı (TLS, MQTT yetkisi, deneme sınırı, veritabanı rolleri) U9 betiğiyle; rol kuralları (`VIEWER` eşik
  güncelleyemez) U8 betiği ve U10 testleriyle sınandı. Bunlar elle değil, yazdığımız betik ve testlerdir.
- İş mantığına yönelik ayrı bir saldırı çalışması yapılmadı. Geliştirici taramasıdır, bağımsız sızma testi değildir.

### 4. Parola alanı 100 karaktere izin veriyor ama BCrypt 72 bayt kullanıyor. 72 bayttan uzun parolada ne olur?

- **Kütüphane hata vermez, keser:** `BCryptPasswordEncoder.matches` yalnızca ilk 72 baytı karşılaştırır (denendi:
  72 baytlık parolanın sonuna 28 karakter eklenince yine eşleşti). `encode` 72 bayttan uzununu reddeder; `pgcrypto`'nun
  `crypt`'i sessizce keser.
- **Düzeltme (DY-20):** girişte UTF-8 uzunluğu 72 baytı aşan parola 400; deneme sayaçta sayılır. Sınır karakterle
  değil baytla: Türkçe harf 2 bayttır (36 "ş" = 72 bayt). İlk kurulumda `flyway` servisi aynı sınırı denetler.
- **Risk zaten düşüktü:** yararlanmak için ilk 72 baytın tamamını bilmek gerekirdi.

## Parola sınırı (72 bayt): sorular ve düzeltilmiş cevaplar

### 1. Sınır neden karakterle değil baytla?

- BCrypt'in sınırı bayttır; UTF-8'de Türkçe harf 2 bayttır. 72 **karakterlik** bir sınır 144 bayta kadar geçirirdi:
  daha kısa görünen Türkçe harfli parola da kesilebilirdi.

### 2. Reddedilen uzun parola neden yine deneme sayacına yazılıyor?

- Uzun parola parola denetimine **hiç gitmez**, yani tahmin kazandırmaz. Sayılması tutarlılık için: aynı adla gönderilen
  bozuk denemeler de 5'ten sonra 429 alır.
- **"Her başarısız deneme sayılır" deme:** boş alan ya da 50 karakteri aşan ad denetleyiciye gelmeden 400 alır ve
  sayılmaz; veritabanı hatasında (503) sayılan deneme geri alınır. Sayaç kullanıcı adına göredir: farklı adlar denemek
  sınıra takılmaz.

### 3. İlk kurulum denetimi neden yeni bir göçte değil, `flyway` açılışında?

- Uygulanmış göç (V3) değiştirilemez; yeni bir sürümlü göç de **bir kez** çalışır ve `.env` sonradan değişirse
  denetlemez. (Göçler yalnızca şema değiştirmez: V2 ve V3 veri de ekler; "göç şema içindir" deme.)
- Açılış denetimi `.env`'deki değeri her `docker compose up`'ta kontrol eder.
- SQL ile denetlense, hata veren ifade parolayla birlikte veritabanı loguna yazılabilirdi. (Parola göç dosyasında zaten
  yoktur; yer tutucuyla gelir.)

### Arayüzde kutu sınırı neden 73?

- Tarayıcı, yapıştırılan uzun metni `maxlength`'te **sessizce keser**. 72'de kesilseydi fazla uzun bir parola geçerli
  bir parolaya dönüşebilirdi. 73 karakter her durumda 72 baytı aşar: API reddeder, ekranda nedeni yazar. Bayt sınırını
  `maxlength` tek başına uygulayamaz.

## U11b: yük ve ölçeklenebilirlik

- **Ölçülen:** 1000 mesaj/sn'de görünür olma süresi medyan 11 ms, p95 15 ms; kayıp 0, çift 0. 3000 mesaj/sn'ye kadar
  tek işleme örneğiyle hız tutturuldu; doyum bulunmadı (üst sınır bilinmiyor). 3000/sn'de tek örnek tekrarlarla kötüleşti
  (p95 48 → 147 → 525 ms), 3 örnek 12 ms'de kaldı. Birikim boşaltma: 1 örnek ≈3100, 3 örnek 7509 satır/sn (≈2,4 kat).
- **Raporda "kanıtladı" deme, "ölçüldü" de:** sonuçlar yalnızca bu koşullar için geçerlidir.
- **Geçersiz iki koşu** (negatif gecikme) çıkarıldı; yargılar değişmedi. Nedeni doğrulanmadı.

## U11b: sorular ve düzeltilmiş cevaplar

### 1. 1000 mesaj/sn'de kayıp yok, gecikme 15 ms. Bu sistemin gerçek dünyada bu hızı taşıyacağını kanıtlar mı?

- **Hayır.** Öğrencinin saydıkları doğru: tek dizüstü, her şey `127.0.0.1`'de (gerçek ağ yok), sanal sensörler, küçük ve
  sabit boyutlu mesajlar, tek Kafka broker ve replikasyon yok, 3 dk'lık basamaklar ve 45 dk'lık dayanıklılık.
- **Eklenecekler:** (a) yük üreticisi, servisler, Kafka ve PostgreSQL **aynı bilgisayarın işlemcisini ve belleğini
  paylaştı** (simülatör 3000/sn'de bir çekirdeğin yaklaşık %60'ını kullandı); gerçek kurulumda ayrı makineler olur, bu sonucu iki yönde de
  değiştirebilir. (b) Veri alım servisi tek MQTT istemcisiyle ve tek örnekle çalıştı; yalnızca işleme servisi ölçeklendi.
  (c) Gecikme `measured_at` (simülatör saati) ile ölçüldü; gerçek cihazların saatleri eşitlenmemiş olabilir, bu yöntem
  olduğu gibi taşınmaz. (d) Ölçülen gecikme sistemin **içindeki** kısımdır (MQTT alımından COMMIT'e); ağ süresi yoktur.
- "Gerçek ağda gecikme daha yüksek olur" doğru ama eksik: ağda ayrıca bağlantı kopması, yeniden bağlanma ve mesaj kaybı
  davranışı da değişir; bunlar bu ölçümde yok.

### 2. 3 işleme servisi neden 3 kat değil yaklaşık 2,4 kat hızlandırdı? Neden 3'ten fazlası yarar sağlamaz?

- **Doğru:** `sensor.readings` konusunun 3 bölümü var; aynı tüketici grubunda bir bölümü yalnızca bir örnek okur. Dördüncü
  örnek boşta bekler. Üç örnek de aynı bilgisayarı ve aynı PostgreSQL'i paylaşıyor.
- **Düzeltme: "darboğaz veritabanı" demek ölçümle desteklenmiyor.** PostgreSQL bir çekirdeğin yaklaşık %60'ında (3
  örnekle %80) çalıştı; doymamıştı. 3 kat olmamasının olası nedenleri: ortak işlemci (simülatör, Kafka, hepsi aynı sanal
  makinede), bölümler arası dağılım dengesizliği (300 cihaz anahtarla 3 bölüme düşüyor), üç örneğin aynı tabloya eşzamanlı
  COMMIT'leri. **Hangisinin payı ölçülmedi.** Doğru cümle: "Paylaşılan kaynaklar yüzünden; sınırlayıcı olanı ayrıca
  ölçmedik."
- "Daha fazla ölçek için bölüm sayısı ve veritabanı birlikte büyütülmeli": bölüm sayısı kısmı kesin (bölümden fazla
  örnek işe yaramaz). Veritabanı kısmı bir **varsayım**; sınanmadı. Not: var olan konunun bölüm sayısını artırmak aynı
  `deviceId`'nin mesajlarını başka bölüme taşır; geçiş sırasında cihaz başına sıra garantisi bozulabilir, bu yüzden
  planlı yapılır.

### 3. Ani çökmede kayıp ve çift kayıt yok. Hangi iki mekanizma sağlıyor? p95 neden yaklaşık 27 sn?

- **Kayıpsızlık:** offset yalnızca veritabanı COMMIT'inden sonra kaydedilir; ölen örneğin onaylamadığı mesajları başka
  örnek yeniden okur. **Çiftsizlik:** `UNIQUE(event_id)` ve `ON CONFLICT DO NOTHING`; yeniden okunan mesaj zaten yazılmışsa
  ikinci satır oluşmaz. Ölçümdeki kanıt: 2 mesaj `YENIDEN_OKUMA` olarak kaydedildi (ölen örnek yazmış ama offset'i
  kaydedememişti), kayıp 0, çift satır 0.
- **p95:** öğrencinin açıklaması doğru: Kafka ölen tüketiciyi oturum zaman aşımıyla fark etti (kodda ayarlanmıyor, Kafka
  varsayılanı 45 sn; ölçülen 50,5 sn bununla uyumlu) ve o süre ölen örneğin bölümünün mesajları bekledi.
- **Eklenecek:** `docker kill` SIGKILL'dir; örnek gruptan ayrılma isteği gönderemez. Temiz kapatmada yeniden dağıtım
  saniyeler içinde olurdu. p95 neden 50 sn değil 27 sn: yalnızca bir bölümün (yaklaşık 1/3) mesajları beklerken bekleme
  süresi 0-50 sn arası dağıldı; mesajların yaklaşık %11'i etkilendi, p95 bu dağılımın yaklaşık ortasına düşer. (Kaba
  hesap: yaklaşık 28 sn; ölçülen 27. En büyük LAG 7663 de 500/3 mesaj/sn × yaklaşık 46 sn ile uyumlu. Bunlar tahmindir.)

## U12: kabul testi

Kanıtlar: `docs/test-results/u12-kabul/kabul-sonuc.md`.

### 1. Kabul testi, birim ve entegrasyon testlerinden nasıl ayrılıyor? Yedi senaryonun geçmesi neyi kanıtlar, neyi kanıtlamaz?

- Birim testi tek parçayı yalıtılmış sınar. Entegrasyon testi parçaların gerçek PostgreSQL, Kafka ve Mosquitto kapsayıcılarıyla
  (Testcontainers) birlikte çalışmasını sınar. Kabul testi sistemi kullanıcı gözünden, 2. rapordaki kullanım senaryolarına
  (Tablo 3.3) göre sınar.
- Yedi senaryonun geçmesi, bu senaryoların bu veride beklenen sonucu verdiğini gösterir. Bütün durumları, farklı veri ve
  yükleri ve gerçek kullanıcılar için kullanım kolaylığını kanıtlamaz; testi geliştirici yaptı. *(Öğrenci: doğru.)*
- **Ekleme:** kabul testi normalde müşteri ya da kullanıcı tarafından yapılır; burada öyle olmaması açık bir sınırdır. Test el
  ile yapıldı, kendiliğinden yinelenmez. Kapsam UC3-UC7'dir; UC1 ve UC2 önceki adımlarda sınandı; 429 ve TLS U9'da sınandı.

### 2. Yanlış parolada 401, `viewer` ile eşik güncellemede 403 neden farklı? Yetki denetimi nerede? Kullanıcının var olup olmadığı neden anlaşılmıyor?

- **401:** kimlik doğrulanamadı (yanlış parola; belirteç yok, süresi dolmuş ya da değiştirilmiş). **403:** kimlik biliniyor,
  rol yetmiyor. Denetim API'de, uç nokta düzeyinde role göre yapılır: `SecurityConfig.java` içinde
  `PUT /api/thresholds/**` yalnızca `ADMIN`; listede olmayan yollar `denyAll`. Arayüzde düğme gizlemek güvenlik değildir.
- Yanlış adda da yanlış parolada da ileti aynıdır; kullanıcı yoksa sahte özetle aynı maliyette BCrypt karşılaştırması
  yapılır (`LoginService.java`). *(Öğrenci: doğru.)*
- **Düzeltme:** yanıt süresi "aynı" değil "yaklaşık aynı" (ölçüm: yanlış parola 80 ms, olmayan kullanıcı 79 ms).
- **Ekleme:** 5 yanlış denemeden sonra 429 (60 sn) her ad için uygulanır, olmayan adlar da sayılır; kilit de kullanıcının
  varlığını ele vermez. Bedeli: biri bir kullanıcının adını bilerek onu geçici olarak kilitleyebilir. Sayaç bellektedir,
  servis yeniden başlayınca sıfırlanır.

### 3. Eşiği neden geri aldınız? "Eski haline döndü" ne kadar doğru, izi var mı? Eski alarmlara ne olur?

- Demo verisi ve sonraki denemeler 50'lik eşiğe göre olduğu için geri alındı. Değer eski haline döndü, `updated_at` değişti;
  API logunda iki güncelleme satırı var. *(Öğrenci: doğru.)*
- **Düzeltme ("izlenebilir" sınırlıdır):** `updated_at` yalnızca **son** değişikliği gösterir, eşik geçmişi tablosu yoktur.
  Log satırı eski değeri yazmaz ve kapsayıcı günlüğü kapsayıcı yeniden oluşturulunca silinir. Kalıcı bir denetim kaydı
  değildir; "ileride geliştirme" olarak yazılabilir.
- Eski alarmlar yeniden hesaplanmaz, silinmez. **Düzeltme:** `alarms` tablosunda ayrı bir eşik sütunu yoktur; o anki eşik
  yalnızca ileti metninde durur ("ust esik 50.0").
- **Düzeltme:** yeni eşik değişiklikten sonra **ölçülen** değil, sonra **işlenen** okumalara uygulanır. İşleme servisi
  eşikleri her toplu işlemin başında okur (`BatchProcessor.java:121`); birikmiş, önceden ölçülmüş mesajlar da yeni eşikle
  değerlendirilir. UC7'de eşik 55 iken veri akmadığı için 55'e göre alarm üretilmedi.

## U12b: panelden eşik yönetimi

**Not:** VIEWER'a düzenleme kutusunu göstermemek güvenlik değil kullanıcı kolaylığıdır; yetki kontrolü sunucuda yapılır,
kanıtı 108 (Swagger'dan VIEWER PUT → 403).

### 1. Panel 3 saniyede bir yenileniyor. Yazdığınız eşik neden silinmiyor? İki yönetici aynı anda değiştirirse ne olur?

- Eşik tablosu baştan çizilmez; yalnızca dokunulmamış kutular ve "son güncellenme" güncellenir. 118'de panel yenilendi,
  60 silinmedi. İki yönetici aynı anda kaydederse güncellemeler sıraya girer, son kaydeden geçerli olur, ikisi de logda
  eski → yeni ile görünür. Ekrandaki değerin eskidiğini fark eden bir sürüm kontrolü yok. *(Öğrenci: doğru.)*
- **Düzeltme:** güncellemeleri sıraya koymak `UPDATE`'in kendisinde zaten vardır. `FOR UPDATE`'in ek işi, logdaki "eski"
  değerin doğru okunmasıdır.
- **Ekleme:** dokunulmamış kutu sunucuyu izlediği için, öteki yöneticinin **diğer** alandaki değişikliği ezilmez (son 3
  saniye dışında). Aynı alanı ikisi de yazdıysa son kaydeden kazanır. İleride: `updated_at` ile sürüm kontrolü (409).

### 2. Logdaki "eski değer" neden güncellemeyle aynı SQL ifadesinde, satır kilitlenerek okunuyor? Bu log bir denetim kaydının yerini tutar mı?

- Ayrı `SELECT` sonra `UPDATE` olsaydı araya giren güncelleme logdaki eski değeri yanlış yapardı. Log denetim kaydının
  yerini tutmaz: kapsayıcı yeniden oluşturulunca silinir, değiştirilebilir, sorgulaması zordur; gerçek denetim kaydı ayrı
  ve değiştirilemez yerde tutulur. *(Öğrenci: doğru.)*
- **Düzeltme:** "aynı adımda okunduğu için" yetmez; belirleyici olan **satır kilididir** (`FOR UPDATE`). Kilitsiz alt
  sorgu, aynı ifadenin içinde bile ifade başladığı andaki eski görüntüyü okur. Testte `FOR UPDATE` kaldırılınca logdaki
  eski değer yanlış çıktı ve test düştü (`QueryApiPostgresTest`).

### 3. `demo.ps1` MQTT parolasını nereden alıyor? Neden terminalde değişken tanımlanmıyor, ekrana yazılan komutta neden parola yok?

- Parola `.env`'den Compose aracılığıyla doğrudan simülatör kapsayıcısına ortam değişkeni olarak geçer; betik parolayı
  okumaz. Komut satırında olsaydı ekranda, geçmişte ve süreç listesinde görünürdü. *(Öğrenci: doğru.)*
- **Küçük düzeltme:** PowerShell geçmişi yalnızca elle yazılan komutları tutar; betiğin kendi çalıştırdığı komut oraya
  düşmez. Süreç listesi ve ekrana yazdığımız satır için söylenen doğrudur.
- **Ekleme (sınır):** ortam değişkeni, Docker'a erişebilen biri tarafından `docker inspect` ile okunabilir ve `.env`
  diskte düz metindir. Gerçek kurulumda gizli bilgi kasası kullanılır.

## Mükerrer ne demek

- Aynı **değer** değil, aynı **olay** (aynı `eventId`). Farklı zamanda ölçülen iki 40 °C iki ayrı kayıttır; aynı olayın
  iki kez teslim edilen kopyası tek kayıttır.
- **Örnek:** 60 °C ölçüldü, alarm üretildi, sıcaklık düşürüldü. Sonra aynı ölçümün kopyası gelirse mükerrer engelleme
  olmasaydı ikinci bir satır ve **şimdiki zamanlı** ikinci bir alarm oluşurdu (panelde alarm zamanı kaydın oluşturulma
  zamanıdır): sıcaklık yeniden yükselmiş gibi görünürdü.
- **Kararı kim verir:** Kafka değil. İşleme servisi `INSERT ... ON CONFLICT (event_id) DO NOTHING` yapar; `UNIQUE` kısıt
  satırı reddeder, servis de alarm üretmez ve kopyayı `duplicate_events`'e kaydeder. Kafka'nın idempotent producer'ı
  yalnızca aynı üreticinin kendi yeniden denemelerini tekilleştirir.
- **Sınır:** gönderen, aynı olayı aynı `eventId` ile yinelemelidir. Cihaz aynı ölçüme yeni bir kimlik üretirse bunu
  anlayamayız; iki farklı ölçüme aynı kimliği verirse ikincisi mükerrer sayılır.

## Piyasadaki platformlarla mükerrer karşılaştırması

| | AWS IoT Core | ThingsBoard "deduplication" düğümü | Bizim sistem |
| --- | --- | --- | --- |
| Teslim ve ölçüt | Yalnızca QoS 0 ve 1; QoS 2 yok. QoS 1'de ileti `PUBACK` gelene kadar yeniden gönderilir [11] | Aynı kaynaktan (originator) belirlenen **zaman penceresinde** gelen iletiler biriktirilir [12] | Olayın kimliği (`eventId`) |
| Farklı ölçüm atılır mı | — | `FIRST` ve `LAST` stratejilerinde **evet**: penceredeki öteki iletiler atılır (belgedeki örnekte 22,1 / 22,4 / 22,7'den yalnızca 22,7 çıkar). `ALL` atmaz, hepsini tek iletide birleştirir | Hayır: yalnızca aynı `eventId`'nin kopyaları |

- AWS belgesi, aracının nadiren aynı iletiyi farklı paket kimliğiyle yeniden gönderebileceğini de yazar [11].
- **Dikkat:** "AWS tekilleştirmeyi uygulamaya bırakıyor" cümlesi okunan sayfada **yazmıyor**. Söylenecekse "belgede AWS
  IoT Core'un tekilleştirme yaptığı yazmıyor; bu yüzden uygulamanın buna hazır olması gerektiğini çıkarıyorum" denir.
- ThingsBoard düğümünün amacı yinelenenleri bastırmaktır; belge ileti içeriğine ya da kimliğine bakıldığını söylemiyor.
  Bu, düğümün hatası değil, farklı bir ihtiyaca (sık gelen veriyi seyreltme) uygun olmasıdır.

[11] https://docs.aws.amazon.com/iot/latest/developerguide/mqtt.html ·
[12] https://thingsboard.io/docs/user-guide/rule-engine-2-0/nodes/transformation/deduplication/

## Piyasadaki IoT platformlarıyla karşılaştırma

Diğer platformlar hakkındaki maddeler resmi belge sayfalarından alındı (ThingsBoard sayfaları araç özetinden okundu,
birebir metin değil). Raporda kaynak gösterilecekse sayfalar önce tarayıcıda açılıp doğrulanmalı. Sözlüde "bizde yok,
çünkü kapsam veri toplama, tekilleştirme ve ölçüm" demek dürüst cevaptır.

| Konu | Olgun platformlarda | Bizde olan | Bizde olmayan |
| --- | --- | --- | --- |
| Eşik ve alarm yönetimi | ThingsBoard: kurallar cihaz profili ya da tek cihaz düzeyinde; "süre boyunca" ve "art arda N kez" koşulları; önem derecesi [1] | Sensör tipi başına alt ve üst eşik; API ve panelden değiştirme | Cihaz başına eşik, süre koşulu, önem derecesi |
| Zaman serisi grafikleri | ThingsBoard: panolarda grafik bileşenleri, zaman penceresi ve toplulaştırma [2] | Tablolar, sayaç kartları, zaman aralığı sorgusu (API) | Grafik yok |
| Alarm yaşam döngüsü | ThingsBoard: aktif/temizlenmiş ve onaylanmış/onaylanmamış durumları, kişiye atama [3] | Eşik dışı her okuma için bir alarm satırı | Onaylama, kapanma, atama; art arda alarmları birleştirme |
| Bildirim | ThingsBoard: web, mobil, SMS, e-posta, Slack, Teams [4] | Panelde alarm listesi (kullanıcı bakarsa görür) | Dışarıya bildirim |
| Cihaz yönetimi ve cihaz başına kimlik | ThingsBoard: erişim belirteci, MQTT kullanıcı/parola ya da X.509 [5]; AWS IoT: her cihaza ayrı sertifika önerilir, iptal edilebilir [6] | İlk mesajda otomatik cihaz kaydı; TLS, parola ve ACL | Bütün sanal sensörler **tek** MQTT kullanıcısıyla bağlanır: o parolayı bilen herhangi bir `deviceId` adına yazabilir. Cihaz ekleme, silme, devre dışı bırakma yok |
| Cihaza komut | ThingsBoard RPC [7]; Azure IoT Hub "direct methods" (istek-yanıt) [8] | Yok; veri tek yönlü (cihazdan sunucuya) | Komut ve yapılandırma gönderme |
| Denetim kaydı | ThingsBoard: kullanıcı işlemleri kim, ne zaman, başarılı mı diye kaydedilir ve süzülür [9] | Eşik değişikliği logda eski ve yeni değerle; `updated_at` | Kalıcı, sorgulanabilir denetim tablosu (kapsayıcı yenilenince log silinir) |
| Yüksek erişilebilirlik | ThingsBoard küme: durumsuz servisler, bölüm yeniden dağıtımı, 3 düğümlü Kafka ve ZooKeeper [10] | İşleme servisi 3 örnek çalışabilir (U11b'de ölçüldü) | Tek Kafka aracısı, tek PostgreSQL, tek Mosquitto, tek alım servisi: biri durursa zincir durur |

**4. raporun "ileride geliştirme" maddeleri için kısa öneri (öncelik sırasıyla):**

1. Cihaz başına kimlik: her cihaza ayrı sertifika ya da kullanıcı, yalnızca kendi konusuna yazma izni (güvenlikteki en büyük açık).
2. Alarm yaşam döngüsü ve süre koşulu: onaylama/kapanma; tek bir arızanın yüzlerce alarm üretmesini azaltır.
3. Zaman serisi grafikleri (panelde ya da Grafana).
4. Kalıcı denetim tablosu (kim, ne zaman, eski değer, yeni değer).
5. Bildirim (e-posta ya da mesajlaşma).
6. Yüksek erişilebilirlik: 3 Kafka aracısı ve çoğaltma, PostgreSQL yedek sunucu, broker kümesi.
7. Cihaza komut (kapsamı en çok büyüten; en düşük öncelik).

Kaynak sayfalar:
[1] https://thingsboard.io/docs/user-guide/alarm-rules/ · [2] https://thingsboard.io/docs/user-guide/dashboards/ ·
[3] https://thingsboard.io/docs/user-guide/alarms/ · [4] https://thingsboard.io/docs/user-guide/notifications/ ·
[5] https://thingsboard.io/docs/user-guide/device-credentials/ ·
[6] https://docs.aws.amazon.com/iot/latest/developerguide/x509-client-certs.html ·
[7] https://thingsboard.io/docs/user-guide/rpc/ ·
[8] https://learn.microsoft.com/en-us/azure/iot-hub/iot-hub-devguide-direct-methods ·
[9] https://thingsboard.io/docs/user-guide/audit-log/ · [10] https://thingsboard.io/docs/reference/msa/

## U12c: alarm olayları

Kanıtlar: `docs/adr/0015-alarm-olaylari.md`.

### 1. Bir "alarm olayı" nasıl belirleniyor? Geç işlenen bir okuma sonucu nasıl etkiler?

- Aynı cihazın (dolayısıyla aynı türün) ölçüm zamanına göre sıralanan, aralarında eşik içi okuma olmayan art arda
  eşik dışı okumaları tek olaydır; sonrasında eşik içi okuma gelince TEMİZLENDİ, bitiş o okumanın ölçüm zamanıdır. Sorgu
  anında hesaplandığı için geç gelen okuma ölçüm zamanına göre yerine oturur: eşik içiyse olayı bölebilir, eşik dışıysa
  uzatabilir; liste değişebilir. *(Öğrenci: doğru.)*
- **Ekleme:** "eşik dışı" = alarm kaydı olan okuma (işlendiği andaki eşik). Geç gelen eşik içi okuma açık olayı
  kapatabilir de; geç gelen eşik dışı okuma, iki normal okumanın arasına düşerse **yeni** bir olay oluşturur.

### 2. Neden ayrı bir olay tablosu yerine sorgu anında hesaplanıyor? Bunun bedeli ne, sınırı nerede?

- İşleme hattına, alarm tablosuna ve mükerrer mantığına dokunmamak için; göç yok, F8 ve eski kanıtlar geçerli. Bedel her
  sorguda hesaplama: 16,5 milyon okumada sınırsız 51-62 sn, son 5000 alarmla medyan 79 ms. Sınır: eski olaylar ve cihaz
  süzgecinde eski kayıtlar görünmez. İleride artımlı özet tablosu. *(Öğrenci: doğru.)*
- **Düzeltme:** "her zaman kaynaktan hesaplandığı için tutarsızlık yok" tam değil: alarm kayıtlarıyla çelişen ayrı bir
  kopya yoktur, ama 5000 sınırına denk gelen olayın başlangıcı ve ölçüm sayısı eksik çıkar.
- **Ekleme:** 79 ms yalnızca SQL süresidir (atılacak veritabanında, tek kullanıcı); en kötü 317 ms, ilk soğuk sorgu
  yaklaşık 1,5 sn.

### 3. "AKTİF" ne demek, ne demek değil? Mükerrer gönderimler ölçüm sayısına neden girmiyor?

- AKTİF: o olaydan sonra o cihazdan eşik içi okuma gelmedi; değerin şu an kesin eşik dışı olduğu demek değil, cihaz
  susmuş olabilir, "son görülme"ye bakılır. Mükerrer mesaj `UNIQUE(event_id)` yüzünden okuma ve alarm satırı oluşturmaz,
  olaylar alarmlardan hesaplandığı için sayıya girmez; kabul testinde 17 mükerrer gönderildi, ölçüm sayıları 5'te kaldı.
  *(Öğrenci: doğru.)*
- **Ekleme:** "gelmedi" = veritabanına henüz ulaşmadı; işleme gecikiyorsa da AKTİF görünür. Susan cihazın açık olayı çok
  eskirse 5000 sınırının dışına düşüp listeden kaybolabilir.

## 3. ara rapor: bölüm bölüm olası sorular

Her rapor bölümü için hocanın sorabileceği üç soru ve kısa cevapları. Cevapları kendi cümlelerinle çalış.

### Bölüm 1. Giriş

1. **İkinci rapordan bu yana ne yaptın?** Tasarımdaki dört uygulamayı geliştirdim; web paneli, TLS ve yetki, otomatik testler ve tek komutla kurulum ekledim; ön testleri yaptım.
2. **Projenin ana iddiası ne, nasıl sınadın?** Aynı mesaj birden fazla gelse de tek kayıt. Mükerrer modu, araya karışmış ve eşzamanlı mükerrer testleri, kabul testi.
3. **Sürüm etiketleri ne işe yarıyor?** Her adımın çalışan hâli geri alınabilir bir noktada duruyor; neyin ne zaman eklendiği izlenebiliyor.

### Bölüm 2. Projenin gerçekleştirilen kısmı

1. **Offset neden veritabanı COMMIT'inden sonra kaydediliyor?** Önce kaydedilseydi servis çökünce yazılmamış mesajlar kaybolurdu. Sonra kaydedilince en kötü durumda mesaj yeniden okunur; `ON CONFLICT` ikinci satırı engeller.
2. **Neden yalnızca API Spring Boot?** Diğer servislerin değeri sıra kurallarında; sade kodda okunup test edilebiliyor, bellek de az. API'de güvenlik süzgeçleri ve doğrulama hazır olduğu için Spring'in getirisi gerçek.
3. **Alarm olayları neden tabloda tutulmuyor, sınırı ne?** İşleme hattına ve şemaya dokunmamak için sorgu anında hesaplanıyor. Bedeli performans: en son 5000 alarmla sınırlı, daha eski olaylar görünmüyor.

### Bölüm 3. Ekran görüntüleri

1. **Panel veriyi nasıl güncelliyor?** 3 saniyede bir API'den yeniden istiyor. WebSocket yerine bu seçildi: basit, ek altyapı yok; bedeli gecikme ve gereksiz istek.
2. **İzleyiciye eşik kutularını göstermemek güvenlik mi?** Hayır, kullanım kolaylığı. Yetkiyi sunucu denetliyor; izleyicinin `PUT` isteği 403 alıyor.
3. **Onay penceresi görüntüsünde eski bir hata mesajı var, neden?** Kabul testinde bulduğum kusurun görüntüsü; sonra düzelttim ve test ekledim.

### Bölüm 4. Ön testler

1. **515 test geçti, sistem hatasız mı?** Hayır. Yalnızca yazdığım durumları sınıyor; yük, uzun süreli çalışma ve gerçek cihazlar ayrı konular.
2. **Ölçüt neden sayaçlar değil satır sayısı?** Sayaçlar bellekte, yeniden başlatmada sıfırlanıyor ve yeniden okuma onları şişirebiliyor; veritabanındaki satır gerçeğin kendisi.
3. **Testin gerçekten bir şeyi sınadığını nasıl biliyorsun?** Kuralı bilerek bozup testin kaldığını gördüm; bir denemede test kalmadı ve testi güçlendirdim.

### Bölüm 5. Karşılaşılan problemler

1. **En öğretici sorun hangisiydi?** Güvenlik taramasının ilk turda temiz çıkması: ürettiği değerler sorguya ulaşmıyordu; geçerli örneklerle 500 bulundu.
2. **Alarm olayları sorgusu neden yavaştı, nasıl çözdün?** Maliyet bütün alarmları okumalarla eşleştirmekti; 16,5 milyon okumada dakikaya yaklaştı. En son 5000 alarmla sınırladım.
3. **En önemli eksik ne?** Bütün sanal sensörler tek MQTT kullanıcısıyla bağlanıyor; parolayı bilen her cihaz adına yazabilir.

### Bölüm 6. Mühendislik standartları

1. **Neden MQTT 5 değil 3.1.1?** Kullandığım Paho istemcisi 3.1.1; ihtiyacım olan QoS 1, kalıcı oturum, kimlik ve TLS bu sürümde var; ISO standardı.
2. **RFC 9457 ne sağlıyor?** Hata yanıtlarının ortak biçimi (problem+json); istemci her hatayı aynı alanlardan okuyabiliyor.
3. **HS256 JWT'nin zayıf yanı ne?** Simetrik anahtar: anahtarı bilen belirteç üretebilir. Tek servis ürettiği ve doğruladığı için yeterli; anahtar depoda değil.

### Bölüm 7. Değişiklik yönetimi

1. **Bir değişiklik isteği gelince ne yaparsın?** Etki ve seçenekleri çıkarır, karar verir, kayda yazar, ayrı dalda uygular, test eder, birleştirip etiketlerim.
2. **Planda olmayan web arayüzünü neden ekledin, takvime etkisi ne?** Sistemin gösterilebilmesi için; ayrı iş paketi açmadım, İP6'ya kattım.
3. **Teslim edilmiş raporlardaki hatayı nasıl ele aldın?** Değiştirmedim; yeni raporda düzeltip değişiklik olarak yazdım (İP10 numarası).

### Bölüm 8. Güncellenmiş plan

1. **Ne kaldı?** 4. ara rapor (test ayrıntıları), final raporu (ticarileşme planı) ve savunma.
2. **Geliştirme bitti mi?** Planlanan iş paketleri tamam; kalan iyileştirmeler "gelecek planlaması"nda, kapsam dışı olanlar belli.
3. **En büyük risk ne?** Zaman: rapor ve sınav hazırlığı. Sistem tek komutla kurulduğu için gösterim riski düşük; yine de önceden prova gerekir.

## 4. ara rapor: bölüm bölüm olası sorular

### Bölüm 1-2 (giriş ve tamamlanmış uygulama)

1. **Projenin ana iddiası nedir, nasıl sağlıyorsun?** Aynı eventId kaç kez gelirse gelsin tek satır. Veritabanındaki
   UNIQUE kısıt ve `ON CONFLICT DO NOTHING`; uygulama belleğine güvenmiyorum.
2. **Sistemde şifresiz kalan yer var mı?** Evet: servislerin Kafka ve PostgreSQL bağlantıları (Docker iç ağı) ve web
   arayüzü dosyaları (yalnızca 127.0.0.1). MQTT ve API TLS'lidir.
3. **Onayı neden Kafka yazımından sonra veriyorsun?** Önce verseydim broker mesajı silerdi; Kafka'ya yazılamazsa veri
   kaybolurdu.

### Bölüm 3 (test ve değerlendirme)

1. **Kabul testini kim yaptı?** Ben, geliştirici olarak; 2. rapordaki senaryolara göre elle. Bağımsız bir sınama değildir.
2. **İlk ZAP turu temizdi, neden yetmedi?** ZAP'in ürettiği değerler girdi denetiminde kalmış, sorgular hiç
   çalışmamıştı. Geçerli örnek değerlerle yapılan turda boş bayt açığı çıktı.
3. **3000 mesaj/sn'de gecikme neden dalgalandı?** Tek örnek kapasitesine yakın çalışıyordu. Kesin nedeni ölçmedim;
   önce grup başına süre loglanmalı.

### Bölüm 4 (sonuç ve öneriler)

1. **%96 nasıl hesaplandı?** K1-K4, F1-F13, N1-N9 toplam 26 madde; 25'i kayıtlı testle gösterildi, 1'i (N7)
   kısmen. Her madde eşit ağırlıkta.
2. **Alarm listesinde aralık hangi zamana göre?** Alarmın oluşma zamanına göre; başlangıç dahil, bitiş hariç. Ölçüm
   zamanına göre değil: servis kesintisinden sonra işlenen okumanın alarmı, işlendiği aralıkta görünür.
3. **Neden bölümlendirme yapmadın?** Bölümlü tabloda UNIQUE kısıt bölümleme sütununu içermek zorunda; yalnız
   event_id'nin benzersizliği korunamaz, ana iddia zayıflardı.

### U14 kapanış soruları (cevaplar düzeltilmiş haliyle)

1. **Ani çökmede mesajlar nerede bekledi, neden kaybolmadı?** Kafka'da. İşleme servisi offset'i veritabanı COMMIT'inden
   sonra kaydettiği için öldürülen örneğin bitiremedikleri işlenmemiş görünüyordu; o bölüme yeni gelenler de orada
   birikti (LAG en çok 7663). Grup koordinatörü örneğin gittiğini büyük olasılıkla oturum zaman aşımı (varsayılan 45 sn)
   dolunca anladı; bölümün yeniden dağıtıldığı ölçülen süre 50,5 sn'dir, neden ayrıca sınanmadı. Bölümü alan örnek son
   kaydedilen offset'ten devam etti; 2 mesaj ikinci kez okundu, `ON CONFLICT` sayesinde satır oluşmadı ve yeniden okuma
   olarak kaydedildi. Kayıp 0, çift satır 0; yalnız gecikme arttı.
2. **Mutasyon denemesi ne demek; test kırılmazsa?** Kodu bilerek tek yerden bozup testlerin yakalayıp yakalamadığına
   bakmak. Kırılırsa en azından o bozmaya karşı kural korunuyor. Kırılmazsa: test zayıftır (mesaj doğrulayıcıda öyleydi,
   güçlendirildi); değişiklik davranışı değiştirmiyordur; kuralı başka düzeydeki bir test koruyordur (denenmeden
   söylenmez; MQTT onay sırası entegrasyon testiyle bozularak denendi); ya da kural otomatik olarak hiç sınanmıyordur.
3. **N7 neden kısmen?** `docker compose up -d` tek komut, ama önce bir kerelik `.env` ve sertifika üretimi gerekiyor;
   tarayıcıdan erişmek için ayrıca CA güven deposuna eklenir. Kurulum yalnız kendi bilgisayarımda denendi; boş disklerle
   yapılan denemede imajlar önceden derlenmişti. Karşılandı demek için başka bir bilgisayarda yalnız README adımlarıyla
   sıfırdan denemek ve hazırlığı tek betikte toplamak gerekir.

## Arayüz ekran uyumu (DY-24): sorular ve düzeltilmiş cevaplar

1. **Panel ve giriş ekranı neden küçük ve dar görünüyordu?** İçerik `76rem`, giriş kutusu `26rem` ile sınırlıydı; yazı
   1600 px altında 18 px, üstünde 21 px idi. Ekranım (1920, ölçek %125) tarayıcıya 1536 px verdiği için panel 1368 px'de
   kalıp iki yanda boşluk bırakıyor, giriş kutusu 468 px görünüyordu. Sınırlar `120rem` ve `34rem` oldu, yazı 18-24 px
   arasında ekranla büyüyor, kart sayısı kartın genişliğine göre boyutlanıyor.
2. **66 test geçti; görünüm doğru demek mi?** Hayır. Testler davranışı sınar (oturum, sekmeler, doğrulama); sahte DOM
   (jsdom) stil dosyasını uygulamaz. Görünüm tarayıcıda altı genişlikte, sahte veriyle, sayfa kayması ve kart taşması
   ölçülerek; kendi ekranımda ise ekran görüntüsüyle doğrulandı.
3. **Düğmeyi CSS ile gizlemek yetki sayılır mı?** Hayır, yalnız kullanım kolaylığıdır. Yetki sunucuda denetlenir:
   izleyici API'ye doğrudan istek atsa da 403 alır (`demo.ps1 -Yetki`). Bu değişiklikte yalnız `styles.css` değişti;
   API ve yetki koduna dokunulmadı.
