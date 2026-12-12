# U12c kabul testi: alarm olayları

Demo verisinde yapıldı. Veri ekleyen adımlar yalnızca `demo.ps1 -Olay` (50 okuma) ve `demo.ps1 -Temizle` (10 okuma).
`Gerçekleşen` sütunu öğrencinin bildirdiği sonuçlardır; görüntüler (`docs/screenshots/125` ... `133b`) ve veritabanı
sorgusuyla karşılaştırılmıştır.

Başlangıç: `readings` 26695, `alarms` 407, `duplicate_events` 24048, `rejected_messages` 4; 357 olay, 1 aktif
(`sensor-010`, 1 ölçüm).

| No | Adım | Beklenen | Gerçekleşen |
| --- | --- | --- | --- |
| 125 | `viewer`, "Alarm olayları" sekmesi | 357 olay (sayfa 1/18); en üstte tek AKTİF: `sensor-010`, 1 ölçüm, 79,89 °C | Beklenenle aynı |
| 126 | `.\scripts\demo.ps1 -Olay` | Çalışan komut yazılır; 50 benzersiz; `TAMAM` | Beklenenle aynı. 50 benzersiz, 17 mükerrer, 67 `PUBACK`, hata 0 |
| 127 | Durum = AKTİF | 10 olay; dokuzunda 5, `sensor-010`'da 6 ölçüm | Beklenenle aynı |
| 128 | Durum = Hepsi: kartlar ve ölçüm sayıları | Mükerrer arttı; olayların ölçüm sayısı değişmedi | Beklenenle aynı. +50 okuma, +17 mükerrer, +50 alarm; aktif olayların ölçüm sayıları 5 (`sensor-010` 6); toplam 366 |
| 129 | `.\scripts\demo.ps1 -Temizle` | 10 benzersiz; `TAMAM` | Beklenenle aynı |
| 130a | Durum = AKTİF | Boş liste | Beklenenle aynı (görüntü 130a: "Bu süzgeçlerle alarm olayı yok", toplam 0). Veritabanı sorgusu da 0 aktif olay veriyor |
| 130b | Durum = TEMİZLENDİ | 366 olay, bitiş zamanları dolu | Beklenenle aynı. 366; yeni olayların bitişi 16:47:24-25 |
| 131 | Cihaz = `sensor-010` | Yalnızca o cihaz; en üstteki 6 ölçümlü, TEMİZLENDİ | Beklenenle aynı. 38 olay |
| 132 | Swagger (`viewer`): `deviceId=sensor-001`, `status=TEMIZLENDI` | 200, yalnızca `sensor-001` | 200; ilk olay 60,51-76,64, 5 ölçüm (panelle aynı) |
| 133 (düzeltmeden önce) | Swagger: geçersiz parametre | 400 | Planlanan `status=HATA` yazılamadı: Swagger bu alanı açılır liste gösterir. Onun yerine `deviceId=sensor-001!` ile 400 alındı; açıklama "Validation failure" (kusur, aşağıda) |
| 133b (düzeltmeden sonra) | Aynı istek, düzeltilmiş sürüm | 400, Türkçe ve alanı söyleyen açıklama | Beklenenle aynı: 400, "Geçersiz cihaz kimliği" |

`status=HATA` durumunun sınandığı yerler: `ValidationTest`
(`gecersiz_alarm_olayi_parametresi_400_ve_sorgu_yapilmaz` ve `girdi_hatasi_turkce_ve_alani_soyler`) ve çalışan API'ye
karşı U8 betiği (`u8-loglar/v9-sonrasi/sonuc-5.txt`: "beklenen: 400 | gerçek: 400").

## Kabul testinde bulunan ve düzeltilen kusur

- **Bulgu (133):** 400 yanıtının açıklaması İngilizce ve genel: "Validation failure". Hangi alanın yanlış olduğu
  anlaşılmıyor. Aynı durum bütün uçlarda vardı (ör. geçersiz `cause`, `size`, `from`).
- **Düzeltme:** `query-api/.../web/RequestErrorHandler.java`: açıklama Türkçe ve alanı söyler ("Geçersiz cihaz kimliği",
  "Geçersiz durum değeri (AKTIF ya da TEMIZLENDI olmalı)" gibi). Gönderilen değer geri yazılmaz. Başlık (`title`,
  ör. "Bad Request") ve problem+json biçimi değişmedi.
- **Test:** `ValidationTest`, 11 yeni durum; `mvn test` 515/515.
- **Canlı doğrulama:** görüntü `133-...-duzeltmeden-once` kusurlu hâli, `133b-...-duzeltmeden-sonra` aynı isteğin
  düzeltilmiş sürümdeki yanıtını ("Geçersiz cihaz kimliği") gösterir.

## Test sonrası denetim

Salt okunur sorguyla. Olay sayıları API'ninkinden farklı bir sorgu biçimiyle (bütün okumalar üzerinde) hesaplandı.

| Ne | Beklenen | Gerçekleşen |
| --- | --- | --- |
| Satır sayıları (4 tablo) | 26755, 457, 24048 + mükerrer, 4 | 26755, 457, 24065 (= 24048 + 17), 4 |
| "Tekrar gönderim" sayısı | 2576 + 17 | 2593 |
| Eşikler | Değişmemeli | 10-50, 20-80, 0-10; `updated_at` değerleri aynı |
| Olay sayısı / aktif | 366 / 0 | 366 / 0 |
| `-Olay` olayları | 10 olay, 9×5 + 6 ölçüm | 10 olay, toplam 51, en az 5, en çok 6 |
| `sensor-010` / `sensor-001` olay sayısı | 38 / - | 38 / 44 |

## Sınırlar

- Tek makine, demo verisi, el ile. Olaylar en son 5000 alarm kaydından hesaplanır (ADR-0015); demo verisinde 457 alarm
  olduğu için sınır bu testte devreye girmedi.
- Geç gelen okumanın olayı bölmesi kabul testinde denenmedi; otomatik testte sınandı (`AlarmEventsPostgresTest`).
