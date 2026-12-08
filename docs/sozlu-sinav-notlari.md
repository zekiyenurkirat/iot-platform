# Sözlü sınav notları (adım sonu soru-cevap) ve raporda dikkat edilecek ifadeler

Her adımın sonunda hocanın sorabileceği üç soru soruldu, öğrenci kendi cümleleriyle yanıtladı, eksik ve yanlışlar
düzeltildi. Aşağıda **düzeltilmiş, kısa** cevaplar var. Raporlara yalnızca gerçekten yapılmış ve ölçülmüş şeyler yazılır.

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
  sebep **doğruluk**. K2 kanıtı **sıralı** iki ekleme; **eşzamanlı** deneme yok (U7 T-D ve U10'da yapılacak).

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
| "Eşzamanlı mükerrer test edildi" | K2 kanıtı sıralıdır; eşzamanlı test U7 (T-D) ve U10'da |
| "Parolalara yalnızca yönetici erişir" | "Yerel geliştirme makinesi için kabul edildi; üretimde gizli bilgi yönetimi gerekir" |
| `docker compose config` çıktısını ekran görüntüsü yapmak | Yapma: `.env` değerlerini açık yazar |
| "Hash Spring ile uyumlu" | "U8'de gerçek girişle sınanacak" |
| K2 çıktısındaki ilk `INSERT 0 1`'i mükerrer kanıtı saymak | Cihaz kaydına aittir; kanıt, ardından gelen ikinci okuma eklemesi (`INSERT 0 0`) ve `tek_satir_mi = t` |
| Kafka tüketici çıktısındaki `ERROR ... TimeoutException`'ı hata saymak | `--timeout-ms` süresi dolunca tüketici normal biçimde kapanır; hata değildir |
| "Kafka mesajları sonsuza dek tutar" | "Saklama süresi boyunca (varsayılan 168 saat) diskte tutar; tek broker, replikasyon yok" |
| Servisler Flyway'i `depends_on` ile bekliyor | "U5, U6, U8'de eklenecek" (şu an servis yok) |
