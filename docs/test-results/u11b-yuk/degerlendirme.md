# U11b değerlendirme notları

Bu dosya `ozet.md` tablosunu yorumlar; sayıların kaynağı `ozet.csv`, `lag.csv` ve `bellek.csv`'dir. Yeni ölçüm
yapılmadı; aşağıdakiler toplanmış verilerden ve (negatif gecikme için) ölçümden sonra salt okunur açılan yük diskinden
çıkarıldı. Doğrulanmamış olan her şey "doğrulanmadı" diye işaretlidir.

## 1. Geçerlilik kuralı: negatif gecikme

**Plan:** "Negatif gecikme görülürse o koşu geçersiz sayılır."

**Ne yapıldı:**
- Ölçüm betiği her koşuda negatif örnek sayısını (`received_at < measured_at` ya da `commit < measured_at`) sayıp
  `ozet.csv`'ye yazdı; koşuyu **kendiliğinden dışlamadı ve yeniden çalıştırmadı**.
- İlk özet tablosu bütün koşuları içeriyordu, yani kural o aşamada uygulanmamıştı. Sonradan kural **olduğu gibi** uygulandı:
  iki koşu geçersiz sayıldı ve `ozet.md`'deki hız, gecikme, LAG ve doyum hesaplarından çıkarıldı (`u11b-grafik.py`).
  Ham satırlar `ozet.csv`'de duruyor, silinmedi.
- Kural değişmedi. **Plandan sapma** yalnızca uygulama biçiminde: koşu sırasında otomatik denetim ve tekrar yok, kural
  çözümleme aşamasında uygulandı. Bu yüzden iki basamak 3 yerine 2 geçerli tekrarla özetleniyor; yeniden ölçülmedi.
- Kayıp ve çift satır saymaları saat kullanmaz (satır sayısı karşılaştırması); bu yüzden bu iki koşu o sayımlarda **tutuldu**
  (kayıp 0, çift 0).

**Hangi koşular ve ne kadar negatif:** 42 koşunun 2'sinde, toplam 16.567.500 satırın 10'unda.

| Koşu | Negatif satır | `received_at - measured_at` | `commit - measured_at` |
| --- | --- | --- | --- |
| basamak-2000-t3 | 9 | -0,19 ile -4,04 ms | 5 satırda negatif (-1,8 ile -3,8 ms), 4 satırda pozitif |
| basamak-3000-t2 | 1 | -0,26 ms | +4,1 ms (pozitif) |

İkisi de ölçüm penceresinin içindeydi. Dokuz satır 7 ms içinde, ardışık kimliklerle (2951884-2951899) gelmiş: tek olay
gibi görünüyor.

**Neden:** doğrulanmadı. `measured_at` simülatörde, `received_at` işleme servisinde `Clock.systemUTC()` ile alınır;
iki kapsayıcı aynı sanal makinenin saatini okuduğu için fark negatif olmamalıydı. 7 ms'lik kümelenme sanal makine saatinin
kısa süre geri ayarlanmasıyla uyumlu bir olasılıktır, ancak sistem günlüğüne bakılmadı.

**Sonuçları değiştiriyor mu:** hayır.

| Basamak | p95 görünür olma, 3 koşu (ms) | yalnızca geçerli 2 koşu (ms) |
| --- | --- | --- |
| 2000/sn | 13,1 | 13,4 |
| 3000/sn | 39,7 | 34,4 |

Hedef hız iki basamakta da tutturuldu, kayıp ve çift 0; 1000/sn hedefi bu iki koşudan etkilenmiyor. Hiçbir yargı değişmedi.

## 2. 3000 mesaj/sn'de tek servis tekrarlarla neden kötüleşti

Veri (yeni ölçüm yok). CPU değerleri `docker stats --no-stream` anlık görüntüleridir (yaklaşık 30 sn'de bir, % bir
çekirdek); gürültülüdür, eğilim için kullanıldı.

| Koşu | Koşu başında tablo (milyon satır) | p95 görünür (ms) | En büyük LAG | İşleme CPU % | PostgreSQL CPU % |
| --- | --- | --- | --- | --- | --- |
| basamak-3000-t1 | 4,9 | 27 | 201 | 21 | 56 |
| basamak-3000-t2 (geçersiz) | 5,5 | 40 | 268 | 22 | 61 |
| basamak-3000-t3 | 6,1 | 41 | 305 | 19 | 53 |
| canli-3000-o1-t1 | 8,0 | 48 | 419 | 21 | 59 |
| canli-3000-o1-t2 | 8,7 | 147 | 825 | 19 | 58 |
| canli-3000-o1-t3 | 9,3 | 525 | 2552 | 19 | 63 |
| canli-3000-o3-t1 | 9,9 | 12 | 446 | 66 (3 örnek toplamı) | 78 |
| canli-3000-o3-t2 | 10,6 | 12 | 111 | 45 | 80 |
| canli-3000-o3-t3 | 11,2 | 12 | 100 | 44 | 80 |

**Verinin desteklediği:**
1. **3000/sn, tek örneğin kapasitesine çok yakın.** Birikim boşaltmada tek örnek 3023 ve 3171 satır/sn yazdı. Önüne
   konan yük 3000/sn olduğundan kullanım yaklaşık %95-99. Bu bölgede küçük kapasite dalgalanmaları bekleme süresini çok
   büyütür (genel kuyruk davranışı; burada ayrıca ölçülmedi). Canlı akışta her `poll()` grubu daha küçük olabileceğinden
   canlı kapasite boşaltma hızından düşük olabilir (grup boyutu ölçülmedi).
2. **Tek örnekte hız sınırı görünür bir kaynağın %100'ü değil.** İşleme servisi tek çekirdeğin yaklaşık %20'sinde,
   PostgreSQL %60 civarında çalıştı; bir kapsayıcı doymamış.
3. **Sınır örnek başına, toplam değil.** Aynı 3000/sn yükü 3 örnekle (daha büyük tablolarda) p95 12 ms ile karşılandı;
   LAG en büyük 100-446. Boşaltmada 3 örnek 7509 satır/sn yazdı (tek örneğin yaklaşık 2,4-2,5 katı).
4. **1000/sn'de tablo büyüklüğü etkisi görünmüyor:** p95 görünür olma tablo 0,5-0,9 milyon satırken 14,6-17,1 ms,
   6,8-7,2 milyon satırken 15,0-16,0 ms.
5. LAG sınırsız büyümedi: üçüncü tekrarda 2552'ye sıçradı ve yaklaşık 100'e geri indi (`lag.png`).

**Doğrulanmadı (kesin söylenmeyecek):**
- Tek örneğin 3000/sn civarındaki sınırının **mekanizması** (örneğin her grubun COMMIT'inde beklemek). Bunu ölçmek için
  grup başına süre loglanmalıydı; yapılmadı.
- Kapasitenin **tablo büyüdükçe düşüp düşmediği.** Tekrar sırası ile tablo boyutu birlikte arttı (t1 → t3 hem sonraki
  sıra hem daha büyük tablo); 3 örneğin aynı boyutlarda iyi çalışması bunu çürütmez (3 örnek düşen kapasiteyi telafi
  etmiş olabilir). Ayırmak için tabloyu sıfırdan başlatıp aynı koşuyu tekrarlamak gerekir.
- Yalnızca olgu: ölçüm sonunda `readings` tablosu 2,1 GB, indeksleri 2,1 GB (rastgele UUID'li `uq_readings_event_id` 632 MB),
  PostgreSQL kapsayıcı bellek sınırı 512 MiB ve `shared_buffers` 128 MB. İndekslerin belleğe sığmaması **olası bir
  açıklamadır, sınanmadı.**

Raporda yazılacak sonuç: "3000 mesaj/sn tek işleme örneğinin kapasitesine yakındır; üç örnekle gecikme düşük kaldı.
Nedeni ayrıca incelenmedi."

## 3. Yeniden başlatma politikası

- `docker-compose.yml:245`: işleme servisinde `restart: unless-stopped` (bilinçli; alım, API ve arayüzde de aynı).
- Ölçümde `docker kill` ile öldürülen örnek `exited`, `yeniden_baslama=0` kaldı. Bu bir politika eksiği değil,
  **yöntem etkisi**: Docker `docker kill` ile durdurulan kapsayıcıyı elle durdurulmuş sayar ve politikayı uygulamaz.
- Bunu ayrıca denedim (geçici, aynı politikalı iki kapsayıcı, sonra silindi): `docker kill` → `exited`, 0 yeniden
  başlama; içeriden `kill -9` ile ölen kapsayıcı → Docker'ın kendiliğinden yeniden başlattığı görüldü (12 sn'de 4 kez;
  deneme kasıtlı çökme döngüsüydü). Bu Docker davranışının denemesidir; **gerçek işleme servisi böyle sınanmadı.**
- Bölümlerin kalan örneklere dağıtılması 50,5 sn sürdü (örnekleme belirsizliği kadar). Kodda `session.timeout.ms`
  ayarlanmıyor; Kafka varsayılanı 45 sn'dir. Ölçülen değer bununla uyumlu, ayrıca doğrulanmadı.
- Raporun "ileride geliştirme" bölümü için tek cümle: "Ani çökme denemesi `docker kill` ile yapıldığı için Docker'ın
  yeniden başlatma politikası devreye girmedi; süreç içinden öldürülen bir işleme örneğinin politikayla yeniden başlayıp
  tüketici grubuna dönmesi gerçek servis üzerinde ayrıca sınanacaktır."

## 4. Hedeflerle karşılaştırma

| Hedef | Kaynak | Ölçüt | Ölçülen (3 tekrar ortancası, 1000/sn, 1 örnek) | Sonuç |
| --- | --- | --- | --- | --- |
| N1: yaklaşık 1000 mesaj/sn | 2. rapor | yazılan okuma/sn, kayıpsız | 1000 yazılan/sn (gönderilen 996); kayıp 0, çift 0 | Ulaşıldı |
| N1 (üst sınır) | plan | doyum (hedefin %95'i, ya da sürekli büyüyen LAG) | 3000/sn'ye kadar doyum görülmedi; tarama bu sınırda bırakıldı | En az 3000/sn; üst sınır bilinmiyor |
| N9: p95 en çok 1 sn | plan (2. raporda sayı yok) | `commit - measured_at` p95 | 15 ms (işlenme p95 13 ms) | Karşılandı |
| N9: medyan en çok 250 ms | plan | `commit - measured_at` medyan | 11 ms (işlenme medyanı 10 ms) | Karşılandı |
| N9: LAG büyümemeli | plan | LAG koşu sonu | 18 (tek örnekte en büyük 1148, geçici) | Karşılandı |
| N6: bellek | 2. rapor | `docker stats` proje toplamı | en çok 1,9 GiB (3 işleme örneği; sınır 7,6 GiB) | Karşılandı |

N6: toplam, simülatör kapsayıcısını da içerir.

| 1 ve 3 işleme örneği | 1000/sn, 1 örnek | 1000/sn, 3 örnek | 3000/sn, 1 örnek | 3000/sn, 3 örnek |
| --- | --- | --- | --- | --- |
| p95 görünür olma (ms) | 16 | 17 | 147 | 12 |
| Koşu sonu LAG | 24 | 55 | 147 | 72 |
| Kayıp, çift | 0, 0 | 0, 0 | 0, 0 | 0, 0 |

Birikim boşaltma (200.000 mesaj): 1 örnek 3023 ve 3171 satır/sn; 3 örnek 7509 satır/sn (yaklaşık 2,4-2,5 kat, 3 kat değil:
tek bilgisayar, tek PostgreSQL).

## 5. Rapora girecek grafikler

| Grafik | Öneri | Gerekçe |
| --- | --- | --- |
| `hiz.png` | **Girsin** (ana şekil) | N1'in kanıtı: hedef ile yazılan hız üst üste, gecikme basamaklara göre |
| `ornek.png` | **Girsin** | 1 ve 3 örnek karşılaştırması ve birikim boşaltma; sol grafik log ölçekli |
| `dayaniklilik.png` | **Girsin** | Kısa dayanıklılık koşusu: LAG ve bellek 45 dk boyunca yatay |
| `lag.png` | Girsin, ama ikinci planda | Dört seçilmiş koşu okunur; tek örnekte 3000/sn'deki LAG sıçraması görülür |
| `lag-tumu.png` | Rapora girmez (Ek) | 12 eğri üst üste okunmuyor |

## 6. Yöntem ve sınırlamalar

- Tek dizüstü bilgisayar; yük üreticisi, servisler ve veritabanı aynı makinede ve aynı Docker sanal makinesinde.
- Yalnızca işleme servisi çoğaltıldı; veri alım servisi tek MQTT istemcisiyle çalışır.
- Ölçüm başlarken IntelliJ açıktı (boş bellek 3,3 GiB); hazırlıkta kapatıldı, ilk koşu sırasında 4,6 GiB boş ölçüldü.
- LAG yaklaşık 8-10 sn'de bir örneklendi (planlanan 5 sn değil; her örnekleme bir Kafka aracı çalıştırıyor). Kısa
  sıçramalar kaçmış olabilir.
- `akilli-ev` ve `bsm461` kapsayıcıları ölçüm boyunca kapalıydı; bu yüzden `akilli-ev.csv` oluşmadı ve gürültü tablosu yok.
- Dayanıklılık koşusu 45 dk; uzun süreli kararlılık iddiası yoktur. Bellek bu sürede yatay seyretti (1460-1655 MiB arasında dalgalandı, sürekli artış görülmedi).
- Kayıp ve mükerrer sayıları her koşu için `ozet.csv`'dedir; hiçbir koşuda kayıp, çift satır, reddedilen mesaj, ERROR ya da
  WARN yok.
- Plandaki veri tahmini (4-5 milyon satır) tutmadı: toplam 16,6 milyon satır ve 4,3 GB oldu (daha fazla basamak ve dayanıklılık
  koşusu). Disk sorun çıkarmadı.
- API yük testi yapılmadı (DY-16).
