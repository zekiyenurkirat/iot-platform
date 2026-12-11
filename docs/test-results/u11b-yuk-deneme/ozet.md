# U11b ölçüm özeti

Tekrarlı koşularda değerler **ortancadır**. Gecikme: `received_at - measured_at` (işlenme) ve `commit - measured_at` (görünür olma). LAG yaklaşık 8-10 sn'de bir örneklendi.

| Aşama | Hedef/sn | Örnek | Koşu | Gönderilen/sn | Yazılan/sn | p50 / p95 işlenme (ms) | p50 / p95 görünür (ms) | LAG sonu | Kayıp | Çift | Doyum |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| basamak | 50 | 1 | 1 | 49 | 50 | 30 / 36 | 30 / 38 | 3 | 0 | 0 | 0/1 |
| basamak | 200 | 1 | 1 | 195 | 200 | 13 / 22 | 13 / 24 | 16 | 0 | 0 | 0/1 |
| canli | 200 | 1 | 1 | 195 | 200 | 12 / 18 | 12 / 20 | 5 | 0 | 0 | 0/1 |
| canli | 200 | 3 | 1 | 195 | 200 | 12 / 17 | 12 / 19 | 4 | 0 | 0 | 0/1 |
| mukerrer-eski | 200 | 3 | 1 | 193 | 182 | 12 / 20 | 13 / 22 | 3 | 0 | 0 | 1/1 |
| cokme | 200 | 3 | 1 | 197 | 156 | 12 / 38462 | 13 / 38529 | 2119 | 0 | 0 | - |
| dayaniklilik | 100 | 1 | 1 | 99 | 100 | 19 / 22 | 20 / 24 | 3 | 0 | 0 | 0/1 |
| mukerrer | 200 | 3 | 1 | 193 | 181 | 13 / 21 | 13 / 23 | 12 | 0 | 0 | - |

## Birikim boşaltma (yalnızca işleme kapasitesi)

| Sıra | Örnek | Biriken | Süre (sn) | Satır/sn | Kayıp |
| --- | --- | --- | --- | --- | --- |
| 1 | 1 | 5000 | 1.466 | 3410.641 | 0 |
| 2 | 3 | 5000 | 1.352 | 3698.225 | 0 |
| 3 | 1 | 5000 | 1.33 | 3759.398 | 0 |

## Kapsayıcıda ani çökme (`docker kill`)

Öldürülen iot-yukdeneme-processing-2; hemen sonra çalışan örnek 2; durumu: exited yeniden_baslama=0; bölümlerin dağıtılması 46.41 sn (örnekleme aralığı kadar belirsizlik); kayıp 0, çift satır 0, yeniden okuma kaydı 0.

## Kısa dayanıklılık koşusu

Hedef 100/sn; kayıp 0; p95 ilk pencere 22.391 ms, son pencere 21.622 ms; proje belleği başta 1043.253 MiB, sonda 1053.011 MiB; ERROR 0, WARN 0.

## Mükerrerli koşu (3 örnek)

Benzersiz 4000, yeni satır 4000; mükerrer gönderilen 406, TEKRAR_GONDERIM kaydı 406; çift satır 0.

## Aynı bilgisayardaki akilli-ev kapsayıcıları (yalnızca okundu; toplam, ortalama)

| Aşama | İşlemci (% bir çekirdek) | Bellek (MiB) |
| --- | --- | --- |
| basamak | 0.0 | 74 |
| canli | 2.5 | 74 |
| birikim | 0.0 | 74 |
| mukerrer | 0.0 | 74 |
| cokme | 5.6 | 74 |
| dayaniklilik | 4.6 | 74 |
