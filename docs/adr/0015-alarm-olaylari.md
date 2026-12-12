# ADR-0015: Alarm olayları sorgu anında hesaplanır

## Durum

Kabul edildi (U12c).

## Bağlam

F8 gereği her eşik dışı okuma bir alarm kaydı üretir. Süren tek bir arıza onlarca satır olur; kullanıcı "kaç arıza var,
sürüyor mu" sorusunu bu listeden okuyamaz. İstenen: art arda gelen eşik dışı okumaları tek "olay" olarak gösteren,
yalnızca okuyan bir özet. `alarms` tablosu, işleme servisi, Kafka ve mükerrer mantığı değişmeyecek.

## Karar

- Olaylar `query-api`'de, sorgu anında tek SQL ifadesiyle hesaplanır. Yeni tablo ve göç yoktur.
- "Eşik dışı okuma", **alarm kaydı olan** okumadır (işlendiği andaki eşik). Eşik sonradan değişse de geçmiş değişmez.
- Sıra **ölçüm zamanıdır** (`measured_at`, eşitlikte `id`), işlenme zamanı değil.
- Hesap alarm satırlarından yürür: her alarmlı okuma için cihazın sonraki okumasına `idx_readings_device_measured` ile
  bir kez bakılır. Önceki alarmlı okumanın sonrakisi bu okuma değilse yeni olay başlar; son alarmlı okumanın sonrakisi
  olayın bitişidir.
- Olayda en düşük ve en yüksek değer ayrı alanlardır. Alarm ileti metni ayrıştırılmaz.
- Panel olayları yalnızca "Alarm olayları" sekmesi açıkken sorgular.
- Hesaba yalnızca **en son 5000 alarm kaydı** girer (`app.alarm-events.max-alarms`). Öğrencinin kararı.

## Alternatifler

| Alternatif | Neden seçilmedi |
| --- | --- |
| Olay tablosu; işleme servisi güncel tutar | İşleme servisine ve şemaya dokunmak gerekir; geç gelen veri için olay birleştirme/bölme mantığı ister |
| Bütün `readings` üzerinde pencere fonksiyonu | Maliyet okuma sayısıyla büyür (yük testi boyutunda 16,5 milyon satır) |
| "Eşik dışı"nı güncel eşikle yeniden hesaplamak | Eşik değişince geçmiş olaylar değişirdi |
| Tek "en uç değer", ileti metnindeki sınırdan | Metin ayrıştırmak kırılgan |

## Sonuçlar ve sınırlar

- **Geç gelen okuma** bir olayı bölebilir, uzatabilir ya da kapatabilir; sonuç her sorguda eldeki veriye göre hesaplanır.
- **AKTİF**, "daha sonra ölçülen eşik içi okuma gelmedi" demektir. Veri göndermeyi bırakan cihazın olayı açık kalır.
- Mükerrer gönderim okuma satırı oluşturmadığı için ölçüm sayısına girmez.
- **5000 alarm sınırı:** daha eski olaylar görünmez; sınıra denk gelen olayın başlangıcı ve ölçüm sayısı eksik
  olabilir; çok eskiden açık kalmış (susmuş cihaz) bir olay listeden düşebilir. "Toplam olay" bu 5000 alarm içindir.
- Cihaz süzgeci de aynı 5000 alarmın içinden süzer: çok cihazlı sistemde tek cihazın geçmişi kısa görünür.

## Performans ölçümü

Atılacak ayrı bir PostgreSQL 16 kapsayıcısında (ağ yok, 512 MB bellek ve 64 MB paylaşımlı bellek: demo yığınındaki
ayarlar), 16,5 milyon okuma ve 300 cihaz (yük testi boyutu). Süreler `EXPLAIN ANALYZE` yürütme süresidir; API, ağ ve
JSON süresi dahil değildir. Tek makine, tek kullanıcı.

**Sınırsız hesap (kabul edilmedi):** 164.714 alarmla ilk sorgu biçimi 62 sn, "sonraki okumaya bakışı" iyileştirilmiş
biçim 51-56 sn. Asıl maliyet bütün alarmları okumalarla eşleştirmektir.

**Son N alarm (164.714 alarm, süzgeçsiz):** N=1000: 16 ms; N=5000: ilk (soğuk) 1,5 sn, sonra 74 ms; N=20000: 6 sn.

**Seçilen sorgu (N=5000), 5'er koşu:**

| Sorgu | %1 alarm: medyan / en kötü | %5 alarm (824.795): medyan / en kötü |
| --- | --- | --- |
| Süzgeçsiz, ilk sayfa | 79 / 260 ms | 73 / 317 ms |
| `status=AKTIF` | 79 / 87 ms | 69 / 74 ms |
| `deviceId` | 15 / 21 ms | 7 / 10 ms |
| `deviceId` + `status=AKTIF` | 8 / 16 ms | 8 / 10 ms |

Demo verisinde (26.695 okuma, 407 alarm) 6 ms.

**Yan bulgu:** aynı ayarlarda `VACUUM ANALYZE` paralel çalışırken 64 MB paylaşımlı belleğe sığmadı ("could not resize
shared memory segment"). Elle `PARALLEL 0` ile tamamlandı. Compose'da `shm_size` varsayılandadır; çok büyük veride
bakım işleri için artırılması gerekebilir (bu adımda değiştirilmedi).
