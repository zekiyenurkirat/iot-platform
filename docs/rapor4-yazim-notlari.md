# 4. ara rapor (U14) yazım notları

Durum: **rapor yazıldı ve onaylandı.** Kullanıcı denemesine raporda yer verilmedi (yapılırsa eklenecek).

Başlıklar `docs/referans/Tasarim_ara_raporlar (1).docx` yönergesinin "4. Ara Rapor: Sonuçlandırma ve Değerlendirme"
maddesinden aynen alınmıştır. Ticarileşme planı bu raporda **yoktur** (final raporunda).

## 1. Yönergenin istediği başlıklar

- Kapak sayfası
- Giriş: projenin başından beri yapılan çalışmaların genel değerlendirilmesi
- Tamamlanmış proje uygulamasının detayları: nihai sistem mimarisi; son yazılımın genel yapısı ve özellikleri (sistem
  modülleri, algoritmalar, arayüzler vb.)
- Test ve değerlendirme sonuçları: kapsamlı sistem testleri (fonksiyonel testler, kullanıcı testleri, performans ve yük
  testleri vb.); test sonuçlarının yorumlanması ve değerlendirilmesi
- Sonuç ve öneriler: proje hedeflerinin gerçekleşme oranı; elde edilen çıktılar ve başarımlar; ileride geliştirme
  önerileri
- Kullanılan kaynaklar (IEEE biçimi)
- Ekler: ayrıntılı kodlar, büyük diyagramlar, ek ekran görüntüleri

## 2. Rapor planı ve sayfa dağılımı

Hedef: gövde yaklaşık 18-20 sayfa (kapak, içindekiler, kaynaklar ve ekler hariç).

| Bölüm | İçerik | Kanıt kaynağı | Sayfa |
| --- | --- | --- | --- |
| Kapak, içindekiler | 1-3. raporlardaki biçim; teslim tarihi yok | | - |
| 1. Giriş | Problem ve ana iddia; 1. rapordan bugüne aşama aşama ne yapıldı (kısa tablo); bu raporun kapsamı | Raporlar 1-3, Git etiketleri | 2 |
| 2. Tamamlanmış Proje Uygulamasının Detayları | | | 4 |
| 2.1. Nihai Sistem Mimarisi | Güncel mimari şekli, veri yolu, güvenlik sınırları (TLS nerede var, nerede yok) | `diyagramlar/07` | 1,5 |
| 2.2. Son Yazılımın Genel Yapısı ve Özellikleri | Modül tablosu (görev, giriş, çıkış); algoritmaların birer paragraflık özeti (sözde kod 3. rapora atıf, Ek'te yinelenmez); API ve web arayüzü özellikleri | Kod, 3. rapor | 2,5 |
| 3. Test ve Değerlendirme Sonuçları | | | 10 |
| 3.1. Kapsamlı Sistem Testleri | | | 8 |
| - Test stratejisi ve ortam | Test düzeyleri, ölçüm bilgisayarı ve koşullar | `u11b-yuk/kosullar.md` | 0,5 |
| - Fonksiyonel testler | Otomatik testler; bilerek bozma (mutasyon) denemeleri; mükerrer ve kayıpsızlık testleri (T-A ... T-D2); çökme ve kesinti | `test-results/04-12`, U6, U7 | 1,5 |
| - Kullanıcı (kabul) testleri | UC1-UC7, panelden eşik yönetimi, alarm olayları; bulunan 2 kusur ve düzeltmesi | `u12-kabul`, `u12b-esik`, `u12c-alarm-olaylari` | 1,5 |
| - Güvenlik testleri | T1-T6; güvenlik altyapısı betiği; API testleri; OWASP ZAP (iki tur, boş bayt bulgusu, yanlış alarm) | U8, U9 logları, `u11c-zap`, `u12c-zap` | 1,5 |
| - Performans ve yük testleri | Yöntem ve geçerlilik kuralı; hız basamakları; 1 ve 3 örnek; birikim boşaltma; mükerrerli koşu; ani çökme; kısa dayanıklılık; alarm olayları sorgu ölçümü | `u11b-yuk/`, ADR-0015 | 3 |
| 3.2. Test Sonuçlarının Yorumlanması ve Değerlendirilmesi | Sonuçlar ne söylüyor, ne söylemiyor; 3000 mesaj/sn'de tek örnek; sınırlar | `u11b-yuk/degerlendirme.md` | 2 |
| 4. Sonuç ve Öneriler | | | 3 |
| 4.1. Proje Hedeflerinin Gerçekleşme Oranı | Her hedef için kanıt ve durum tablosu (aşağıdaki yöntem) | 2. rapor gereksinimleri | 1,5 |
| 4.2. Elde Edilen Çıktılar ve Başarımlar | Kod, testler, betikler, ADR'ler, raporlar | Depo | 0,5 |
| 4.3. İleride Geliştirme Önerileri | Not A ve Not B'den seçilmiş, kısa | Bu dosya | 1 |
| Kaynaklar | [n], ilk atıf sırasıyla | `docs/kaynaklar.md` | - |
| Ekler | Ek A: kritik kod parçaları (mükerrer önleme, onay sırası); Ek B: büyük diyagramlar (ER, akış); Ek C: ek ekran görüntüleri; Ek D: tüm yük testi tablosu | Depo | en çok 6 |

### Şekil ve tablo taslağı

- Şekiller: güncel mimari; `hiz.png` (ana şekil), `ornek.png`, `dayaniklilik.png`, `lag.png` (mevcut ölçüm grafikleri,
  yeni ölçüm yok); güvenlik ve kabul görüntülerinden 3. raporda **kullanılmamış** olanlar (ör. 54, 66, 69, 73, 97, 101,
  108; 46-50 ön testler).
- Tablolar: aşamalar; modüller; test düzeyleri; T-A ... T-D2; kabul senaryoları; T1-T6; ZAP koşuları; yük özeti; alarm
  olayları sorgu süreleri; hedef-kanıt-durum.

### Hedeflerin gerçekleşme oranı nasıl hesaplanacak

- Sayılacak maddeler 2. rapordaki listelerdir: başarı kriterleri K1-K4, işlevsel F1-F13, işlevsel olmayan N1-N9,
  güvenlik senaryoları T1-T6.
- Her madde için kanıt (test, log, görüntü) yazılır. Durum: **karşılandı**, **kısmen**, **karşılanmadı**. Kanıtı
  gösterilemeyen madde "karşılandı" sayılmaz. Oran = karşılanan / toplam; "kısmen" olanlar ayrı gösterilir.
- Yazarken açıkça belirtilecekler: N7 (boş disklerle ayrı projede denendi, imajlar önceden derlenmişti, sertifika ve
  `.env` adımları gerekir); N9 (2. raporda sayı yoktu, ölçümden önce plan hedefi kondu); planlanan k6 API yük testi
  yapılmadı (DY-16).

## 3. 3. raporla tekrarı ayırma

Kural: 3. raporda anlatılan yöntem yinelenmez, atıf yapılır; 3. raporda özetlenen sonuç burada ayrıntılandırılır.

| Konu | 3. raporda | 4. raporda |
| --- | --- | --- |
| Kurulum adımları, klasör yapısı, teknoloji gerekçeleri | Ayrıntılı | Yazılmaz (tek cümle atıf) |
| Sözde kodlar (Algoritma 2.1-2.5) | Ayrıntılı | Birer paragraf özet; yalnızca Ek A'da gerçek kod parçaları |
| Mimari ve ER diyagramı | Şekil 2.3, 2.5 | Mimari bir kez (yönerge istiyor); ER yalnızca Ek'te |
| Arayüz görüntüleri (panel, eşik, olaylar, Swagger) | Şekil 3.1-3.11 | Aynı görüntü kullanılmaz; yalnızca testi kanıtlayan yeni görüntüler |
| Otomatik testler, ön testler | Sayı tablosu | Ne sınandığı, mutasyon denemeleri, yorum |
| Güvenlik, kabul testi, ZAP | Tek tablo, birer satır | Senaryo senaryo |
| Yük testi | Tek satır (1000 mesaj/sn, kayıp 0, p95 15 ms) | Yöntem, tablolar, grafikler, yorum, sınırlar |
| Alarm olayları sorgusu | "Sınırla süre kabul edilebilir" düzeyinde | Ölçüm tablosu (sınırsız 51-62 sn, sınırlı ortanca en çok 79 ms) |
| Karşılaşılan sorunlar, standartlar, değişiklik yönetimi | Ayrı bölümler | Yönerge 4. raporda istemiyor; yinelenmez |

## 4. Verilen kararlar

1. Kullanıcı denemesi: raporda yer yok. Görev listesi ve gözlem formu `docs/test-results/kullanici-testi/` altında;
   deneme yapılırsa bölüm sonradan eklenir.
2. k6 API yük testi yapılmadı (DY-16); raporda yalnızca sınırlılıklarda tek cümle vardır.
3. Gerçekleşme oranı K1-K4, F1-F13, N1-N9 üzerinden: 25 karşılandı, 1 kısmen (N7). F10, sonradan eklenen testle karşılandı.

## Not A. Performans önerileri (hiçbiri denenmedi)

Bugünkü durum koddan ve ölçüm kayıtlarından alınmıştır. Etki için sayı verilmez; her öneri uygulanmadan önce ve sonra
aynı yük betiğiyle ölçülmelidir. Tek seferde tek değişiklik yapılır.

| Öneri | Bugünkü durum | Ne yapılır | Dikkat |
| --- | --- | --- | --- |
| Önce ölçüm | Tek örneğin 3000 mesaj/sn civarındaki sınırının nedeni bilinmiyor | İşleme servisinde grup başına süre (ekleme, COMMIT) loglanır | Aşağıdakilerin hangisinin işe yarayacağını bu belirler |
| Toplu insert | Tek işlem içinde satırlar **tek tek** ekleniyor (`BatchProcessor` döngüsü) | Çok satırlı `INSERT ... ON CONFLICT DO NOTHING RETURNING` ya da JDBC batch (`reWriteBatchedInserts`) | Hangi satırın eklendiği bilinmeli (alarm ve mükerrer kaydı buna bağlı) |
| UUIDv7 | `eventId` simülatörde rastgele (`UUID.randomUUID()`, sürüm 4); UNIQUE indeksi 632 MB | Zamana göre sıralı UUIDv7 üretmek; şema değişmez (sütun `uuid`) | Java 21'de hazır üretici yok; küçük bir sınıf gerekir |
| PostgreSQL belleği ve indeksler | Kapsayıcı 512 MB, `shared_buffers` 128 MB (kayıtlı); yük sonunda tablo 2,1 GB, indeksler 2,1 GB | Sınır 1-2 GB, `shared_buffers` belleğin yaklaşık dörtte biri; önce önbellek isabet oranı ölçülür | "İndeks belleğe sığmıyor" açıklaması sınanmadı |
| Kafka bölüm sayısı | 3 bölüm, en çok 3 işleme örneği | Daha çok örnek gerekirse bölüm artırılır | Anahtar-bölüm eşlemesi değişir, geçişte cihaz sırası bozulabilir (resmi belgeden doğrulanacak) |
| Veri alım servisini ölçekleme | Tek MQTT istemcisi, sabit `clientId`, sıralı onay; doyum görülmedi | Gerekirse cihaz gruplarına göre ayrı abonelik ya da paylaşımlı abonelik | Paylaşımlı abonelik cihaz sırasını ve sıralı onayı etkiler; 3.1.1 istemcisiyle desteği doğrulanacak |
| Üretici (producer) ayarları | `acks=all`, idempotent, `linger.ms=5`; sıkıştırma ve `batch.size` ayarlanmamış | `compression.type` ve `batch.size` denenir | `acks` ve idempotence değiştirilmez |
| Bölümlendirme / TimescaleDB | `readings` tek tablo | Çok büyük veride zamana göre bölümlendirme | **Ana iddiayla çakışır:** bölümlü tabloda (ve hypertable'da) UNIQUE kısıtı bölümleme sütununu içermek zorunda; yalnız `event_id` benzersizliği korunamaz. Ayrı bir tekilleştirme tablosu gibi bir tasarım gerekir |

### Yapılmaması gerekenler

- Hız için `acks=1`, idempotence'i kapatmak ya da MQTT QoS 0: kayıp riski (K1).
- MQTT onayını Kafka'dan, offset'i veritabanı işleminden önce vermek; otomatik offset commit.
- `synchronous_commit=off`: çökmede, onaylanmış sanılan son satırlar kaybolabilir.
- `UNIQUE(event_id)` kısıtını kaldırıp bellek içi tekilleştirmeye geçmek ya da bölümlendirme uğruna zayıflatmak.
- TLS'i hız için kapatmak.
- Ölçmeden ayar değiştirmek ya da aynı anda birkaç şeyi değiştirmek.

### ThingsBoard ile karşılaştırma

**Doğrudan karşılaştırılamaz.** Donanım, mesaj içeriği, cihaz sayısı, süre ve yapılan iş farklıdır. ThingsBoard sayıları
kendi yayımladıkları sayfadandır; bizim tarafımızdan sınanmamıştır.

| | ThingsBoard (kendi ölçümü) | Bu proje |
| --- | --- | --- |
| Donanım | AWS c5.xlarge (4 vCPU, 8 GB), tek örnek | Tek dizüstü; yük üreteci de aynı makinede |
| Veritabanı, kuyruk | PostgreSQL; bellek içi kuyruk ya da Kafka | PostgreSQL; Kafka |
| Yük | 1.111 mesaj/sn (3.333 veri noktası/sn), 100.000 cihaz, MQTT | 1.000 mesaj/sn (mesaj başına 1 değer), yük testinde 300 cihaz, TLS'li MQTT; 3.000 mesaj/sn'ye kadar doyum görülmedi |
| Süre | 24 saatten uzun | Basamaklar kısa; en uzun koşu 45 dakika |
| Raporlanan | Ortalama CPU (bellek içi kuyrukta yaklaşık %20, Kafka ile %25) | Gecikme, kayıp, çift kayıt, LAG |

Sayfanın tamamı bir kerede okunamadı; rapora girecekse sayılar sayfadan yeniden kontrol edilir.

## Not B. Gelecek çalışmalar

| Konu | Bugünkü eksik |
| --- | --- |
| Cihaz başına kimlik | Bütün sanal sensörler aynı MQTT kullanıcısını kullanıyor; bir cihaz başkasının konusuna yazabilir |
| Alarm onaylama, "çözüldü" ve bildirim | Olaylar yalnızca listeleniyor; kimse haberdar edilmiyor |
| Artımlı olay özeti tablosu | Olaylar her sorguda son 5000 alarmdan hesaplanıyor; eskisi görünmüyor |
| Değiştirilemez denetim kaydı | Eşik değişikliği yalnızca uygulama loguna yazılıyor |
| Eşik sürümleme | Eski eşik değerleri tabloda tutulmuyor |
| Playwright (uçtan uca arayüz testi) | Arayüz testleri sahte API ile; tarayıcı testi elle yapıldı |
| Gizli bilgi yöneticisi | Parolalar ve anahtarlar `.env` dosyasında |
| IP sınırı ve CAPTCHA | Giriş sınırı yalnızca kullanıcı adına göre |
| 24 saatlik dayanıklılık testi | En uzun koşu 45 dakika |
| Bağımsız sızma testi | ZAP taramasını geliştirici yaptı; yalnızca API tarandı |
| Zaman serisi grafikleri | Panelde değerler tablo olarak gösteriliyor |
| Ek: ani çökmede yeniden başlama | `docker kill` denemesinde yeniden başlatma politikası devreye girmedi; süreç içinden çökme gerçek serviste sınanmadı |
| Ek: 3. raporda anılanlar | Kafka ve PostgreSQL bağlantılarında TLS, birden çok broker, veritabanı yedeği |

## Doğrulanan dış kaynaklar (notlar için)

Rapora girecek olanlar `docs/kaynaklar.md` dosyasına eklenecek.

- ThingsBoard, "Performance": https://thingsboard.io/docs/reference/performance-aws-instances/
- RFC 9562 (UUIDv7): https://www.rfc-editor.org/rfc/rfc9562
- PostgreSQL 16, Table Partitioning: https://www.postgresql.org/docs/16/ddl-partitioning.html
- PostgreSQL 16, Populating a Database: https://www.postgresql.org/docs/16/populate.html
- PostgreSQL 16, Resource Consumption: https://www.postgresql.org/docs/16/runtime-config-resource.html
- pgJDBC (`reWriteBatchedInserts`): https://jdbc.postgresql.org/documentation/use/
- Tiger Data (TimescaleDB), benzersiz indeksler: https://www.tigerdata.com/docs/use-timescale/latest/hypertables/hypertables-and-unique-indexes
- Doğrulanamayan: Kafka üretici ayarları sayfası (yönlendirme sayfası döndü).

## Yazımdan önce kontrol edilecekler

- T1-T6 ve F1-F13 maddelerinin her biri için kanıt dosyasının eşlenmesi.
- Kullanılacak ekran görüntülerinde parola, belirteç ya da anahtar görünmediği.
- Alarm olayları sorgu süreleri ADR-0015 ile birebir.
