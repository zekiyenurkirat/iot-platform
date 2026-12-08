# ADR-0004: Veritabanı şeması, Flyway göçleri ve kullanıcı parolaları (U4)

- Durum: Kabul edildi

## Bağlam

Beş tablo (thresholds, devices, readings, alarms, users), başlangıç eşikleri ve iki kullanıcı (ADMIN, VIEWER) kurulmalı.
Şema Flyway ile sürümlenecek. İki servis (işleme ve sorgulama) aynı veritabanını kullanır; göç iki kez ya da iki
yerden çalışmamalı. Düz parola depoya ve göç dosyalarına girmemeli.

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Göçü kim çalıştırır | Ayrı, tek seferlik `flyway` compose işi (`flyway/flyway:12.4.0-alpine`); SQL dosyaları kökteki `db/migration/` içinde | İşleme servisi açılışta çalıştırsın; sorgulama API'si çalıştırsın; ayrı Maven modülü | İşleme servisi henüz yok (U6), şema için servis iskeleti gerekirdi ve sorgulama API'si ona bağımlı olurdu. API'nin çalıştırması sahipliği tersine çevirir. Ayrı modül, klasör yapısına gereksiz bir parça ekler |
| Flyway sürümü | 12.4.0 (Spring Boot 4.1.3'ün getirdiği sürümle aynı) | Docker Hub'daki en yeni sürüm (13.x) | U10 testleri de 12.4.0 kullanacak; iki farklı sürüm şemayı farklı uygulayabilir |
| Göçün iki kez çalışmaması | Tek sahip + `flyway_schema_history` + Flyway'in veritabanı kilidi + sağlama toplamı denetimi (aşağıda) | — | — |
| Parola | Flyway yer tutucusu (`${admin_password}`) + `pgcrypto` ile hash (`crypt(..., gen_salt('bf', 10))`) | Hazır hash'i yer tutucuyla vermek; Java tabanlı göç; uygulama açılışında kullanıcı oluşturmak | Hazır hash: hash'i dışarıda üretmek ve `$` karakterlerini `.env`/compose'ta kaçırmak gerekir. Java göçü: stok Flyway imajında çalışmaz, bir servisin içine girmeyi gerektirir. Açılışta oluşturma: şema/başlangıç verisi göçlerden okunamaz, 2. rapor başlangıç verisinin Flyway ile yükleneceğini söyler |
| `CREATE EXTENSION pgcrypto` | **V3'te**, kullanıldığı yerin hemen üstünde | V1'de | Eklenti yalnızca hash üretmek için gerekir; bağımlılık ve kullanıldığı yer yan yana dursun. Eklenti göçten sonra da kurulu kalır |
| Parola kaynağı | Yerel `.env` (depoya girmez, `.gitignore`'da); depoda yalnızca `.env.example` | Parolayı compose dosyasında tutmak | Depoya girer |
| Parola biçimi | Yalnızca harf ve rakam, en az 12 karakter | Serbest karakterler | `'` gibi karakterler V3'teki SQL'i bozar |
| Postgres varsayılan parolası | Kaldırıldı: `${POSTGRES_PASSWORD:?...}` | `${POSTGRES_PASSWORD:-iot_dev_pass}` | `.env` yoksa sessizce bilinen parolaya düşerdi |

### Göç iki kez çalışmasın diye

1. Yalnızca `flyway` işi çalıştırır; servisler Flyway çalıştırmaz.
2. Uygulanan sürümler `flyway_schema_history` tablosuna yazılır; iş tekrar çalışırsa "güncel, yapılacak göç yok" der.
3. Flyway çalışırken veritabanında kilit alır; aynı anda iki örnek başlasa sırayla çalışır. (Flyway'in belgelenmiş
   davranışı; eşzamanlı iki çalıştırma bizim tarafımızdan denenmedi, tek sahip olduğumuz için gerekmedi.)
4. Uygulanmış bir göç dosyası sonradan değiştirilirse sağlama toplamı hatası verir. Bu yüzden uygulanmış dosyaya
   dokunulmaz, değişiklik yeni `V` dosyasıyla yapılır.

Not: Flyway'in belgelenmiş varsayılanı `clean` komutunun kapalı olmasıdır (veritabanını yanlışlıkla silmez); bu
ayar değiştirilmedi, `clean` denenmedi.

## Şema ve 2. rapordaki ER modeli

Tablo ve sütun adları, anahtarlar ve ilişkiler 2. raporun ER modeliyle (Şekil 4.2, Tablo 4.4) aynıdır. Rapordaki ER'de
**olmayan** eklemeler (çelişki değil, tamamlama):

| Ekleme | Neden |
| --- | --- |
| NOT NULL kısıtları; `received_at`, `created_at`, `updated_at` için `DEFAULT now()` | Eksik veri yazılmasın |
| `thresholds`: `CHECK (min_value < max_value)` ve `CHECK (sensor_type IN (...))` | "Sensör tipleri sabit liste" cümlesi veritabanında da korunur |
| `users.role`: `CHECK (role IN ('ADMIN', 'VIEWER'))` | Tablo 4.4'te yazıyordu; kısıt olarak uygulandı |
| `alarms(created_at)` indeksi | `GET /api/alarms` zaman aralığıyla sorgular; ER'de bunun indeksi yok |
| Okunur kısıt adları (`uq_readings_event_id` gibi) | Hata mesajı ve `\d` çıktısı anlaşılır olsun |
| `device_id` en fazla 64, `unit` en fazla 16 karakter | `common` modülündeki `ReadingValidator` ile aynı sınırlar |

`id` sütunları 2. rapordaki gibi `bigserial`'dir (modern alternatifi `generated always as identity`; davranış aynı,
rapora fark çıkmasın diye değiştirilmedi).

## Başlangıç eşikleri (V2) ve simülatör aralıkları

Kural: değer `< min_value` veya `> max_value` ise alarm. Aralıklar simülatörün değerleriyle uyumlu seçildi
(`SensorProfile.java`): normal aralık eşiğin içinde, anomali aralığı eşiğin dışında kalır.

| Tip | Normal | Anomali | Eşik (min, max) |
| --- | --- | --- | --- |
| TEMPERATURE (C) | 15–35 | 60–80 | 10, 50 |
| HUMIDITY (%) | 30–70 | 90–100 | 20, 80 |
| VIBRATION (mm/s) | 0–5 | 20–30 | 0, 10 |

Doğrulama: `scripts/esik-uyum-kontrolu.sql` üç tipte de "normal aralığın tamamı eşiğin içinde" ve "anomali aralığının
tamamı eşiğin dışında" için `t` verdi.

## Ölçümler (uygulama sırasında)

| Ölçüm | Sonuç |
| --- | --- |
| `flyway` işi | 3 göç uygulandı (`V1 tablolar`, `V2 baslangic esikleri`, `V3 kullanicilar`), kod 0 |
| `\d readings` | `uq_readings_event_id` UNIQUE (event_id), `idx_readings_device_measured` (device_id, measured_at), `fk_readings_device` |
| Kullanıcılar | `admin` (ADMIN) ve `viewer` (VIEWER); hash öneki `$2a$10$`, uzunluk 60 |
| Hash doğruluğu | Her kullanıcının parolası kendi hash'ini doğruladı, diğerininkini doğrulamadı |
| Düz parola görünür mü? (3 parola birlikte arandı) | `docker compose logs flyway`: 0 satır; `flyway_schema_history` (tüm sütunlar): 0; Postgres konteyner günlüğü: 0; `users` tablosu: 0; depo (izlenen ve izlenmeyen, `.env` hariç): 0 |
| İkinci çalıştırma | `Schema "public" is up to date. No migration necessary.` |
| Yer tutucu hiç verilmezse (ayrı deneme veritabanı) | Flyway hata verdi: `No value provided for placeholder: ${admin_password}`; V1, V2 uygulandı, V3 uygulanmadı, `users` boş |
| Yer tutucu boş ya da 5 karakterlik verilirse (aynı yöntem) | V3 içindeki koruma hata verdi (`Kullanici parolalari en az 12 karakter olmali`), geri alındı, `users` boş |

Tablodaki son satırdaki koruma (V3'teki uzunluk denetimi) planda yoktu; boş bir yer tutucu değeri
Flyway'de "tanımlı" sayılıp boş parolalı kullanıcı üretebileceği için eklendi.

## Sınırlamalar ve bilinen riskler

- **Parola değişikliği V3'ü yeniden çalıştırmaz.** V3 versiyonlu bir göçtür ve yalnızca bir kez çalışır. `.env`'deki
  `ADMIN_PASSWORD` ya da `VIEWER_PASSWORD` sonradan değiştirilirse **veritabanındaki parola değişmez**. Parola
  değişikliği yeni bir göçle (`V4`, parola yer tutucudan alınarak `UPDATE`) ya da ileride bir yönetim işlemiyle yapılır.
  `POSTGRES_PASSWORD` de yalnızca veritabanı ilk oluşturulurken kullanılır; sonradan değiştirmek için veri diski
  silinmelidir (`docker compose down -v`).
- **Düz parola tamamen ortadan kalkmaz.** Yerel `.env` dosyasında durur; `docker inspect iot-flyway` konteynerin ortam
  değişkenlerini (parolalar dahil) gösterir (ölçüldü: 3 satır). Bu, yerel geliştirme makinesi için kabul edildi.
  Düz parola Postgres'e giden SQL metninde de bir an geçer; sunucu günlüğüne yazılmadığı ölçüldü (varsayılan
  `log_statement` kapalı), ama bu ayar açılırsa yazılır. `.env` düz bir dosyadır: kullanıcı hesabıyla çalışan her
  program okuyabilir, yedekleme ve senkronizasyon yazılımları kopyalayabilir; "yalnızca yönetici erişir" denemez.
  Ayrıca `docker compose config` komutu `.env` değerlerini açık yazar: bu çıktı ekran görüntüsüne ya da rapora
  konmaz. Üretimde bir gizli bilgi yönetimi çözümü (ör. Docker secrets) gerekir; kapsam dışı.
- **BCrypt uyumu henüz sınanmadı.** `pgcrypto`'nun `$2a$10$` hash'inin Spring Security `BCryptPasswordEncoder` ile
  doğrulanacağı bir varsayımdır; U8'de gerçek girişle (200) sınanacak.
- **Eşikler iki yerde.** `SensorProfile.java` (simülatör) ve `V2` aynı sayılardan türetildi ama birbirine bağlı değil;
  biri değişirse diğeri otomatik değişmez. `scripts/esik-uyum-kontrolu.sql` sayıları elle içerir.
- **Mükerrer kanıtı (K2) sıralıdır, eşzamanlı değildir.** `scripts/k2-mukerrer-kaniti.sql` aynı `event_id` ile iki
  INSERT'i art arda çalıştırır. İki istemcinin AYNI ANDA aynı `event_id`'yi eklemesi denenmedi. PostgreSQL'de ikinci
  ekleme birincinin bitmesini bekler (birinci onaylanırsa 0 satır, geri alınırsa ekler); bu belgelenmiş davranıştır,
  bizim ölçümümüz değildir. Eşzamanlı test U7 (T-D) ve U10'da (Testcontainers) yazılacak.
- **Otomatik test yok.** U4'ün kanıtı elle çalıştırılan komut çıktılarıdır; Testcontainers ile şema testi U10'da aynı
  `db/migration/` klasörüyle yazılacak.
- **Flyway'de daha yeni sürüm var (13.x).** Bilerek 12.4.0'da kalındı (yukarıdaki gerekçe).
- **Ağ şifresiz.** Flyway ile Postgres arasındaki bağlantı Docker ağı içinde şifresizdir (U9'daki genel sınırlama).
