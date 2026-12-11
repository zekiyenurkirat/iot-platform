# U11b ölçüm özeti

Tekrarlı koşularda değerler **ortancadır**. Gecikme: `received_at - measured_at` (işlenme) ve `commit - measured_at` (görünür olma). LAG yaklaşık 8-10 sn'de bir örneklendi.

**Geçerlilik kuralı (plan):** negatif gecikme görülen koşu geçersiz sayılır. Geçersiz koşular hız, gecikme, LAG ve doyum sütunlarına girmez; `Koşu` sütunu geçerli/toplam koşu sayısını gösterir. Kayıp ve çift satır saymaları saat kullanmadığı için tüm koşulardan toplanır. Ayrıntı: `degerlendirme.md`.

| Aşama | Hedef/sn | Örnek | Koşu | Gönderilen/sn | Yazılan/sn | p50 / p95 işlenme (ms) | p50 / p95 görünür (ms) | LAG sonu | Kayıp | Çift | Doyum |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| basamak | 50 | 1 | 3 | 50 | 50 | 30 / 33 | 32 / 36 | 1 | 0 | 0 | 0/3 |
| basamak | 200 | 1 | 3 | 199 | 200 | 12 / 15 | 12 / 17 | 4 | 0 | 0 | 0/3 |
| basamak | 500 | 1 | 3 | 498 | 500 | 9 / 14 | 10 / 15 | 9 | 0 | 0 | 0/3 |
| basamak | 1000 | 1 | 3 | 996 | 1000 | 10 / 13 | 11 / 15 | 18 | 0 | 0 | 0/3 |
| basamak | 1500 | 1 | 3 | 1495 | 1500 | 10 / 13 | 11 / 15 | 25 | 0 | 0 | 0/3 |
| basamak | 2000 | 1 | 2/3 | 1992 | 2000 | 7 / 11 | 8 / 13 | 42 | 0 | 0 | 0/2 |
| basamak | 2500 | 1 | 3 | 2491 | 2500 | 8 / 16 | 10 / 18 | 46 | 0 | 0 | 0/3 |
| basamak | 3000 | 1 | 2/3 | 2983 | 3000 | 9 / 29 | 11 / 34 | 50 | 0 | 0 | 0/2 |
| canli | 1000 | 1 | 3 | 996 | 1000 | 10 / 14 | 11 / 16 | 24 | 0 | 0 | 0/3 |
| canli | 1000 | 3 | 3 | 996 | 1000 | 9 / 15 | 10 / 17 | 55 | 0 | 0 | 0/3 |
| canli | 3000 | 1 | 3 | 2988 | 3000 | 21 / 118 | 25 / 147 | 147 | 0 | 0 | 0/3 |
| canli | 3000 | 3 | 3 | 2988 | 3000 | 7 / 9 | 8 / 12 | 72 | 0 | 0 | 0/3 |
| mukerrer | 500 | 3 | 1 | 494 | 454 | 9 / 13 | 10 / 15 | 9 | 0 | 0 | - |
| cokme | 500 | 3 | 1 | 497 | 500 | 9 / 26934 | 10 / 27070 | 14 | 0 | 0 | - |
| dayaniklilik | 1500 | 1 | 1 | 1500 | 1500 | 10 / 22 | 12 / 25 | 34 | 0 | 0 | 0/1 |

## Geçersiz sayılan koşular (negatif gecikme)

| Koşu | Negatif örnek sayısı |
| --- | --- |
| basamak-2000-t3 | 9 |
| basamak-3000-t2 | 1 |

Duyarlılık: aynı basamağın ortancası, geçersiz koşu dahil ve hariç (ms, p95 görünür olma).

| Basamak | Tüm koşular | Yalnızca geçerli |
| --- | --- | --- |
| basamak 2000/sn | 13.1 (3 koşu) | 13.4 (2 koşu) |
| basamak 3000/sn | 39.7 (3 koşu) | 34.4 (2 koşu) |

## Birikim boşaltma (yalnızca işleme kapasitesi)

| Sıra | Örnek | Biriken | Süre (sn) | Satır/sn | Kayıp |
| --- | --- | --- | --- | --- | --- |
| 1 | 1 | 200000 | 66.162 | 3022.883 | 0 |
| 2 | 3 | 200000 | 26.636 | 7508.635 | 0 |
| 3 | 1 | 200000 | 63.08 | 3170.577 | 0 |

## Mükerrerli koşu (3 örnek)

Benzersiz 30000, yeni satır 30000; mükerrer gönderilen 3026, TEKRAR_GONDERIM kaydı 3026; çift satır 0.

## Kapsayıcıda ani çökme (`docker kill`)

Öldürülen iot-yuk-processing-2; hemen sonra çalışan örnek 2; durumu: exited yeniden_baslama=0; bölümlerin dağıtılması 50.487 sn (örnekleme aralığı kadar belirsizlik); kayıp 0, çift satır 0, yeniden okuma kaydı 2.

## Kısa dayanıklılık koşusu

Hedef 1500/sn; kayıp 0; p95 ilk pencere 18.094 ms, son pencere 21.646 ms; proje belleği başta 1481.7 MiB, sonda 1541.735 MiB; ERROR 0, WARN 0.
