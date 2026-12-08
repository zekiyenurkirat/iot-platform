# ADR-0003: Sensör simülatörü (U3)

- Durum: Kabul edildi

## Bağlam

Platformu uçtan uca denemek için gerçek sensör yoktur; sanal sensörler gerekir. Simülatör aynı zamanda projenin
iki ana iddiasının (kayıpsızlık, mükerrer önleme) test aracıdır: gönderdiğimiz mesajların sayısını tam bilmeli ve
bilerek mükerrer mesaj üretebilmelidir. Bu yüzden basit, öngörülebilir ve sayılabilir olması, hızlı olmasından
önemlidir.

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Uygulama türü | Spring'siz sade Java programı, tek çalıştırılabilir jar | Spring Boot uygulaması | Web ve bağımlılık enjeksiyonu gerekmiyor; gereksiz ağırlık |
| MQTT istemcisi | Eclipse Paho `mqttv3` 1.2.5, MQTT 3.1.1, QoS 1 | Spring Integration MQTT (2. raporda elendi); HiveMQ istemcisi | Paho kararı 2. raporda verildi; HiveMQ'ya geçmek için güçlü bir neden yok |
| Gönderim biçimi | Asenkron istemci, aynı anda çok mesaj havada; havadaki sayı bir semaforla sınırlı (geri basınç) | Senkron istemci; sınırsız gönderme | Senkron istemci her onayı bekler, yüksek hızda yavaş kalır. Sınırsız gönderimde Paho kendi sınırına çarpıp mesajı hata ile reddeder |
| İş parçacığı | Tek gönderici iş parçacığı | Cihaz başına bir iş parçacığı | Hız ve sayaçlar öngörülebilir; 1.000 mesaj/sn hedefi için yeterli olması beklenir (ölçülmedi) |
| Hız denetimi | Zaman dilimleri (`Pacer`); önde isek uyur, çok geri kalırsak takvimi sıfırlar | Her mesaj arasında sabit uyku | Windows'ta kısa uykular kaba; ortalama hız tutmaz |
| Parametre okuma | Küçük, kendi yazdığımız okuyucu (`--ad=değer`) | picocli kütüphanesi | Ek bağımlılık |
| Çalıştırılabilir jar | `spring-boot-maven-plugin` yalnızca paketleme için | `maven-shade-plugin` | Ayrı eklenti; Boot eklentisinin sürümü zaten yönetiliyor |
| Oturum kalıcılığı | Bellekte (`MemoryPersistence`), `cleanSession=true`, otomatik yeniden bağlanma kapalı | Varsayılan dosya kalıcılığı | Çalıştığı klasöre dosya bırakır; sessiz yeniden bağlanma mesajları gizlice tekrarlayabilir |

### Seed kuralı

`--seed` yalnızca **değerleri ve mükerrer kararını** belirler. `eventId` her zaman `UUID.randomUUID()` ile üretilir.
Neden: eventId de seed'den türeseydi aynı komut iki kez çalıştırıldığında aynı eventId'ler üretilirdi; U6'dan sonra
ikinci çalıştırmanın tüm mesajları veritabanında mükerrer sayılır ve kayıpsızlık testi (N benzersiz mesaj, N satır)
bozulurdu. Değerler ve mükerrer kararı ayrı rastgele sayı akışlarından çekilir; böylece mükerrer oranını
değiştirmek üretilen değerleri değiştirmez. Seed verilmezse rastgele seçilir ve özette yazılır (çalışma tekrarlanabilir).

### Mükerrer mesaj gerçekte nasıl oluşur ve biz nasıl taklit ediyoruz

MQTT QoS 1'de gönderen, mesajı alıcıdan PUBACK gelene kadar "onaysız" sayar (OASIS MQTT 3.1.1, bölüm 4.3.2).
PUBACK kaybolur ya da bağlantı kopup istemci kalıcı oturumla (CleanSession=0) yeniden bağlanırsa, onaysız mesajlar
DUP bayrağı 1 ile yeniden gönderilir [MQTT-4.4.0-1, MQTT-3.3.1-1]; broker ilk kopyayı zaten almış olabileceği için
aynı mesaj iki kez ulaşabilir. Simülatörümüz PUBACK kaybını taklit etmez; bunun yerine seçilen olasılıkla aynı mesajı
(aynı eventId, birebir aynı içerik) hemen ardından bilerek bir kez daha yayınlar. Veri alım ve işleme servisleri
açısından ikisi aynıdır: aynı eventId'li iki ileti. Tek fark, bizim kopyalarımızın yeni bir PUBLISH paketi olması
(DUP bayrağı 0), gerçek yeniden gönderimde DUP=1 olmasıdır.

### Hata politikası: yeniden deneme yok

Yayın hata verirse mesaj **yeniden denenmez**; hata sayacına eklenir ve özette görünür. Neden: (1) yeniden deneme
bizim kontrolümüz dışında mükerrer üretir ve gönderilen/kaydedilen karşılaştırmasını bozar; (2) simülatör ölçmek
istediğimiz sistemin test aracıdır, kaybı gizlememelidir.

Sayaçlar: gönderilen benzersiz, gönderilen mükerrer, broker onayı (PUBACK) gelen, hata, onaysız. Değişmez kural:
toplam gönderilen = onaylanan + hata + onaysız. Kapanışta havadaki mesajların onayı `--drain-timeout` süresince
(varsayılan 10 sn) beklenir; süre dolunca gelmeyenler "onaysız" sayılır. Hata ya da onaysız mesaj varsa çalışma
temiz sayılmaz (çıkış kodu 1). **Dikkat:** başarısız sayılan bir mesajın mükerrer kopyası brokera ulaşmış olabilir;
bu yüzden U7'deki veritabanı karşılaştırması `failed=0` ve `unconfirmed=0` olan çalıştırmalarda yapılır.

### Bağlantı ayarları tek yerde, parola yalnızca ortam değişkeninde

Sunucu, port, kullanıcı adı ve parola `MqttConnectionSettings` içinde toplanır; Paho bağlantı seçenekleri tek bir
yerde (`PahoMessagePublisher.connectOptions`) kurulur. U9'da TLS eklenirken değişecek yerler yalnızca bu ikisidir.
Parola komut satırı parametresi **değildir** (süreç listesinde ve kabuk geçmişinde görünür): `MQTT_PASSWORD`
ortam değişkeninden okunur, `--password` benzeri parametreler reddedilir ve verilen değer hata mesajına yazılmaz,
`toString()` parolayı gizler. TLS şimdilik yazılmadı, yalnızca yeri hazır.

### Kapanış ve Ctrl+C

Üretim bitince (ya da Ctrl+C ile durdurulunca) havadaki mesajların onayı zaman sınırıyla beklenir, sonra özet
ekrana yazılır. `--summary-file` verilirse aynı özet JSON olarak da yazılır (geçici dosyaya yazılıp taşınır); U7'de
veritabanı sayılarıyla karşılaştırılacak.

Sonuç değerlendirmesi (`RunSummary.verdict()`): hata ya da onaysız mesaj varsa veya bağlantı koptuysa **SORUN VAR**
(çıkış kodu 1); hata ve onaysız yokken kullanıcı Ctrl+C ile durdurduysa **YARIDA KESİLDİ** (çıkış kodu 130, Unix
geleneğinde 128 + SIGINT(2)); aksi halde **TAMAM** (0). Gerekçe: bilerek yapılan temiz bir durdurma hata değildir,
ama "tam başarı" da sayılmaz; betiklerin ikisini ayırabilmesi için ayrı kod verilir. Çıkış kodları: 0 tamam,
1 sorun, 2 hatalı parametre, 3 özet dosyası yazılamadı, 130 yarıda kesildi. Bu davranış `RunSummaryTest`,
`SummaryFormatterTest` ve `SimulatorMainTest` ile kilitlidir.

**Windows sınırlaması:** 130, JVM'in çıkış kodudur. `PATH`'teki Oracle `javapath\java.exe` bir yönlendirici olup gerçek
JVM'i alt süreç olarak başlattığından, Ctrl+C'de kabuk yönlendiriciyi bekler ve 130 yerine 0xC000013A
(-1073741510) görür; istem de özetten önce döner. Gerçek `java.exe` ile çalıştırınca kabuk 130'u görür (cmd.exe
ile otomatik Ctrl+C deneyinde ölçüldü). Özet JSON'u iki durumda da eksiksiz yazılır. Ayrıntı ve ölçüm:
`docs/karsilasilan-problemler-notlari.md` P3. PowerShell'de aynı davranış ekran görüntüsüyle gözlemlendi; gerçek
`java.exe` ile Windows PowerShell 5.1'de özet istemden önce yazıldı ve kod 130 görüldü (ekran görüntüsü 09).
Çözüm: `scripts/run-simulator.ps1` gerçek `java.exe`'yi `JAVA_HOME` üzerinden çağırır; Docker'da (U11) gerekmez.

### Konsol kodlaması

İlk sürümde konsol çıktısı zorla UTF-8 yapılmıştı; varsayılan Windows PowerShell 5.1 konsolu başka bir kod sayfası
kullandığı için Türkçe harfler bozuk göründü. Karar: konsola UTF-8 **zorlanmaz**; Java 21'in `stdout.encoding`
varsayılanı (konsolun kod sayfası) kullanılır. JSON özet dosyası ise her zaman UTF-8'dir (dosya biçimi konsoldan
bağımsızdır). Konsolu UTF-8 olan ortamlarda isteğe bağlı: `java -Dstdout.encoding=UTF-8 -jar ...`. Alternatif
(zorla UTF-8) reddedildi: bir ortamı düzeltirken varsayılan ortamı bozuyordu.

## Güvenlik denetimi: Paho 1.2.5 için bilinen açık (CVE)

**Sonuç: Paho Java istemcisinin 1.2.5 sürümü için bilinen bir CVE bulunamadı.**

Sorgulanan kaynaklar ve sonuçları:

| Kaynak | Sorgu | Sonuç |
| --- | --- | --- |
| OSV.dev (api.osv.dev) | Maven paketi `org.eclipse.paho:org.eclipse.paho.client.mqttv3`, sürüm 1.2.5 | 0 kayıt |
| GitHub Advisory Database (api.github.com/advisories) | aynı Maven paketi | 1 kayıt: GHSA-63qc-p2x4-9fgf (CVE-2019-11777), etkilenen sürümler < 1.2.1, ilk yamalı sürüm 1.2.1 |
| NVD (services.nvd.nist.gov) | anahtar kelime "eclipse paho mqtt java" | 1 kayıt: aynı CVE-2019-11777; etkilenen sürüm olarak yalnızca 1.2.0 listeli |

CVE-2019-11777 (CVSS 7.5): Paho Java istemcisinin 1.2.0 sürümünde TLS ile bağlanırken ana bilgisayar adı
doğrulayıcısı (host name verifier) ayarlanınca doğrulama sonucunun kontrol edilmemesi; bir MQTT sunucusunun
başka bir sunucuyu taklit etmesine yol açabilir. 1.2.1'de yamalanmıştır, **1.2.5 etkilenmez**.

Sınırlamalar: bir veritabanında kayıt bulunmaması açık olmadığının kanıtı değildir, yalnızca bildirilmiş bir açık
bulunamadığını gösterir. Sonuç, bu ADR yazıldığı andaki durumdur. **U9 için çıkarım:** bu CVE tam olarak TLS ana
bilgisayar adı doğrulamasıyla ilgilidir. Yamalı sürümü kullansak bile, U9'da yanlış sunucu adıyla yapılan TLS
bağlantısının reddedildiğini bir testle göstereceğiz.

Kaynaklar:
- https://github.com/advisories/GHSA-63qc-p2x4-9fgf
- https://nvd.nist.gov/vuln/detail/CVE-2019-11777
- https://osv.dev (paket sorgusu)

## Bilinen sınırlamalar

- **Ortalama hız**, bağlantı ve onay bekleme süresini de içerir; kısa çalışmalarda gerçek gönderim hızından düşük
  görünür (örn. saniyede 20 mesaj hedefli kısa bir denemede yaklaşık 11 çıktı). Uzun çalışmalarda fark ihmal edilebilir.
  Hız doğruluğu ve tek iş parçacığının tavanı henüz ölçülmedi (yük testinde ölçülecek).
- **Paho bakım riski:** son kararlı sürüm 1.2.5'tir, sonrasında yeni kararlı sürüm çıkmamıştır.
- **Gerçek broker testi** şimdilik elle duman testidir; Testcontainers ile otomatik test U10'da yazılacak.
- **Ctrl+C kancası** (`SimulatorMain.main`) otomatik test edilemedi (süreç sinyali gönderen bir deneme çalışmadı);
  durdurma mantığı ve çıkış kodu birim testlidir, kanca bağlantısı gerçek terminalde elle doğrulanmıştır
  (ekran görüntüsü kanıttır).
- **Mükerrer benzetimi** yalnızca ardışık, bayt bayt aynı yeniden gönderimdir. Gerçek ağda mükerrer mesaj çok sonra,
  başka mesajların arasına karışmış olarak gelebilir; bu durum işleme tarafında (U6, U7, U10) ayrıca sınanacaktır.
  Tekil kısıt (UNIQUE) sıradan bağımsız çalıştığı için tasarım bundan etkilenmez.
