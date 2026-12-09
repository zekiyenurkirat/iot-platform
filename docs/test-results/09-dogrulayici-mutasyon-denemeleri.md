# Doğrulayıcı (P11) mutasyon denemeleri

Amaç: `ReadingValidator`'a eklenen kontrol karakteri reddinin (P11) testlerle kilitlendiğini göstermek. Her denemede tek bir kural bilerek bozulur,
`.\mvnw.cmd -B -pl common test` çalıştırılır (mutasyonsuz temel: **99 test, 0 hata**); sonra dosya geri yazılır ve `git diff --quiet` ile temizliği doğrulanır.

| No | Bozulan kural | Çalışan | Başarısız | Kırılan testler |
| --- | --- | --- | --- | --- |
| V1 | `unit` için kontrol karakteri denetimi tamamen kapalı | 99 | 9 | `kontrolKarakteriIcerenBirimReddedilir`, `birimHatasiMesajiBirimDegerini_yansitmaz` |
| V2 | U+2028 / U+2029 kabul edilir | 99 | 2 (ilk denemede **0**, aşağıya bakın) | `kontrolKarakteriIcerenBirimReddedilir` |
| V3 | Eşlenmemiş UTF-16 vekil karakter kabul edilir | 99 | 2 | `kontrolKarakteriIcerenBirimReddedilir` |
| V4 | ISO kontrol karakteri denetimi yok (yalnız U+2028/9 ve vekil kalır) | 99 | 7 | `kontrolKarakteriIcerenBirimReddedilir`, `birimHatasiMesajiBirimDegerini_yansitmaz` |
| V5 | `deviceId` deseni tam eşleşme (`matches`) yerine arama (`find`) kullanır | 99 | 12 | `gecersizDeviceIdReddedilir`, `cokUzunDeviceIdReddedilir`, `kontrolKarakteriIcerenDeviceIdReddedilir`, `birdenFazlaHataBirlikteRaporlanir` |
| V6 | `deviceId` deseni boşluk/satır sonuna izin verir | 99 | 1 | `gecersizDeviceIdReddedilir` |
| V7 | Aşırı kısıtlama: ASCII olmayan birim (`°C`) reddedilir | 99 | 2 | `normalBirimlerKabulEdilir` |

**V2'nin ilk denemesi testi kırmadı (gerçek bir test zayıflığıydı).** İlk test değerleri yalnızca `"\u2028"` ve `"\u2029"` idi; tek başına bir satır ayırıcı
`String.isBlank()` kuralına da takıldığı için ("unit boş olmamalı") test, yeni kural bozulsa da eski kuraldan geçiyordu. Değerler `"C\u2028X"` ve
`"C\u2029X"` yapıldı (boş sayılmazlar); V2 yeniden denendi ve 2 test kırıldı. Tablodaki sayılar düzeltilmiş testlerle ölçülmüştür. Diğer altı deneme ilk turda kırıldı.
