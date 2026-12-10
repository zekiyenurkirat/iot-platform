# ADR-0009: Engellenen mükerrerlerin kaydı ve P13 düzeltmesi (V5)

- Durum: Kabul edildi

## Bağlam

Projenin ana iddiası mükerrer kayıt oluşmamasıdır (ADR-0004, ADR-0007). Engelleme çalışıyor ama görünmüyordu: yalnızca işleme
servisinin bellekteki sayacında ve logunda. Arayüzde gösterilebilmesi için kalıcı olmalı. Ayrıca `rejected_messages` teklik
anahtarı, konu silinip yeniden yaratılınca yeni satırı yutuyordu (P13).

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Nereye | Yeni `duplicate_events` tablosu (7. tablo); okuma eklenmediğinde **aynı işlemde** yazılır | Sayacı veritabanında tutmak; yalnızca log | Sayaç hangi mesajın, ne zaman, neden engellendiğini söylemez; aynı işlem, kayıt ile gerçeğin ayrışmasını önler |
| Neden ayrımı | `cause`: `TEKRAR_GONDERIM`, `YENIDEN_OKUMA`, `BILINMIYOR`. Hepsi kaydedilir; liste ve ana sayı yalnızca `TEKRAR_GONDERIM` | Her engellemeyi aynı saymak | Kafka'dan yeniden okunan mesaj gönderenin tekrarı değildir; tek bir baştan okuma (T-C) listeyi binlerce satırla doldururdu |
| Neden nasıl belirlenir | `readings` satırın geldiği Kafka konumunu tutar (konu, bölüm, offset, kayıt zamanı); engellenen mesajın konumu aynıysa yeniden okuma, farklıysa tekrar gönderim, boşsa bilinmiyor. Tek SQL ifadesinde | Bellekte tutmak; ayrı bir konum tablosu | Bellek yeniden başlatmada kaybolur, tam da yeniden okuma olduğunda. Ayrı tablo her okuma için ikinci bir ekleme demek |
| Teklik | `UNIQUE(topic, kafka_partition, kafka_offset, kafka_timestamp)` | Yalnızca konum (V4'teki gibi) | Konu yeniden yaratılınca offset'ler yeniden kullanılır (P13). Kayıt zamanı yeniden okumada aynı, yeni mesajda farklıdır |
| `rejected_messages` | Aynı düzeltme V5'te: sütun eklendi, teklik kısıtı yenilendi | V4'ü değiştirmek | Uygulanmış göç dosyası değiştirilmez |
| API | `GET /api/duplicates`, `GET /api/stats` (ADMIN, VIEWER); `GET /api/rejected-messages` (yalnızca ADMIN) | Hepsi herkese | Reddedilen mesajın ham gövdesi doğrulanmamış girdidir |
| "Reddedilen" | Yanıttaki ad `rejectedByProcessingService`; API belgesinde, README'de ve arayüzde **yalnızca işleme servisinin reddettikleri** olduğu yazılır | `rejected` | Veri alım servisinin reddettiği geçersiz MQTT mesajları veritabanına yazılmaz (yalnızca onun logunda); genel bir ad yanıltıcı olurdu |

## `TEKRAR_GONDERIM` ne demek, ne demek değil

Aynı `eventId` Kafka'ya **ikinci bir konuma** yazılmıştır. Nedeni sensörün (simülatörün) mesajı yeniden göndermesi olabileceği
gibi, MQTT QoS 1'in mesajı yeniden teslim etmesi de olabilir (ör. veri alım servisi onay veremeden yeniden başlarsa). İkisi
Kafka'dan sonra ayırt edilemez. Mesajların içeriği karşılaştırılmaz: aynı `eventId` farklı değerle gelse de mükerrer sayılır
ve asıl satır değişmez.

## Doğrulama

- Birim testler (sahte veritabanı): aynı işlem ve geri alma, üç neden, aynı konumun iki kez işlenmesi, yeniden yaratılan konu.
- Gerçek PostgreSQL (`MukerrerKaydiPostgresTest`, `QueryApiPostgresTest`, T-D2): V5 SQL'i, eşzamanlı iki işlemci.
- V5, içinde eski satır bulunan bir V4 veritabanının üzerine uygulanarak denendi (geçici deneme kapsayıcısında).
- Mutasyon denemeleri: `docs/test-results/11-mukerrer-kaydi-mutasyon-denemeleri.md`.

## Bilinen sınırlamalar

1. V5'ten önce yazılmış okumaların konumu yoktur: yeniden okunurlarsa `BILINMIYOR` olur.
2. V5'ten önce reddedilmiş bir mesajın zaman sütunu boştur; V5'ten sonra aynı konum yeniden okunursa **bir kez** ikinci satır eklenir.
3. Bellekteki `mükerrer` sayacı her engellemeyi sayar; tabloda bir Kafka konumu için tek satır vardır. Yeniden okumada ikisi farklı olabilir.
4. Veri alım servisinin reddettikleri tabloya girmez.
5. Her engellenen mesaj bir ek yazmadır; yük altındaki etkisi ölçülmedi. Tablo için silme/arşivleme kuralı yoktur.
