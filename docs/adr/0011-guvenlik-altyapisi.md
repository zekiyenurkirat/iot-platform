# ADR-0011: Güvenlik altyapısı: TLS, MQTT yetkisi, deneme sınırı, en az yetkili roller (U9)

- Durum: Kabul edildi

## Bağlam

N4 ve başarı kriteri 3: yetkisiz erişim reddedilmeli, MQTT ve REST trafiği TLS ile şifrelenmeli (2. rapor, T5 ve T6).
U8'e kadar MQTT anonim ve şifresizdi, API HTTP idi, servisler veritabanına süper kullanıcıyla bağlanıyordu ve yayımlanan
portlar ağa açıktı.

## Kararlar

| Konu | Seçim | Alternatif | Neden değil |
| --- | --- | --- | --- |
| Sertifika | Projenin kendi CA'sı (OpenSSL, `generate-certs.ps1`); EC P-256; CA 3 yıl, sunucu 1 yıl | Her sunucuya ayrı kendinden imzalı sertifika; herkese açık CA | İstemciler tek bir CA'ya güvenir. `localhost` için herkese açık CA sertifika vermez |
| CA kısıtlaması | `nameConstraints`: yalnızca `localhost` ve `127.0.0.1` | Kısıtsız CA | CA Windows güven deposuna ekleniyor; anahtarı sızarsa başka site için güvenilen sertifika üretilememeli |
| MQTT | Yalnızca TLS 8883; parola dosyası; ACL: `simulator` yazar, `ingestion` okur | İstemci sertifikası (mTLS) | Sertifika dağıtımı bu ölçek için fazla; parola + TLS yeterli |
| İstemci doğrulaması | Paho'ya yalnızca CA'ya güvenen soket fabrikası ve sunucu adı denetimi | Doğrulamayı kapatmak | Şifreleme kimliği doğrulamadan aradaki adama karşı korumaz |
| API | Yalnızca HTTPS 8443 (PKCS12) | HTTP'yi de açık tutmak; ters vekil | T6; tek servis için vekil fazla |
| Deneme sınırı | Ada göre 5 yanlış → 60 sn 429; deneme parola denetiminden önce sayılır; bellekte, sınırlı boyutta | IP'ye göre; veritabanında | Hepsi aynı bilgisayardan gelir (IP anlamsız). Tek API örneği için bellek yeterli |
| Veritabanı | `iot_flyway` (sahip), `iot_processing`, `iot_api`; `db-roles` işi + V6 yetkileri | Rolleri göç içinde oluşturmak; `initdb` betiği | Roller göçten önce var olmalı; `initdb` yalnızca boş diskte çalışır. İş tekrarlanabilir |
| Gizli değerler | `.env`'de; betikler yalnızca alt sürece verir, terminalde tanımlamaz | Komut satırı; kalıcı ortam değişkeni | Süreç listesinde ve geçmişte görünür |
| Kafka ve PostgreSQL TLS | Yapılmadı; portlar yalnızca 127.0.0.1 | TLS | Trafik bilgisayardan çıkmıyor; tek makine için orantısız yapılandırma |

## Doğrulama

- Birim ve web testleri: yanlış CA/eksik ayarla başlamama, HTTPS dışında yanıt alınamaması, deneme sınırı (eşzamanlı 200
  istekte yalnızca 5 izin), CORS'ta `Retry-After`.
- Gerçek PostgreSQL (kısıtlı rollerle): U7 eşzamanlılık, mükerrer kaydı, API uç noktaları ve yetki testi; `iot_api`'ye
  bilerek silme yetkisi verilince yetki testi kaldı.
- Deneme brokeri: anonim, yanlış parola, TLS'siz, yanlış CA, yanlış sunucu adı ve ACL dışı yayın/abonelik reddedildi.
- OpenSSL: `example.com` ya da başka IP içeren sertifika "permitted subtree violation" ile reddedildi.
- Windows güven deposu (CA eklenmişken `X509Chain`): başka ad ya da IP içeren sertifika reddedildi; gerçek kurulumda
  `u9-guvenlik-testleri.ps1` 40/40 geçti. Tarayıcıda kötü sertifikayla ayrıca elle deneme yapılmadı.

## Bilinen sınırlamalar

1. Kafka'da kimlik doğrulama ve TLS yok; PostgreSQL bağlantısı şifresiz (yalnızca 127.0.0.1).
2. Arayüz sayfası HTTP'dir (`localhost:5173`).
3. Sertifika yenileme ve iptal elle yapılır; CA anahtarı geliştirme bilgisayarında durur (parolalı).
4. Deneme sınırı bellektedir (yeniden başlatınca sıfırlanır); biri bilerek yanlış deneyerek bir hesabı geçici
   kilitleyebilir.
5. U11'de servisler konteynerde `mosquitto`/`query-api` adlarıyla konuşacaksa sertifika adları ve CA kısıtlaması
   yeniden ele alınmalı (şu an yalnızca `localhost`).
6. JDK'nın güven çapasındaki ad kısıtlamasını uygulayıp uygulamadığı denenmedi.
7. Broker ve API sertifikaları aynı adları taşır (`localhost`, `127.0.0.1`): birinin özel anahtarını ele geçiren, o
   portu dinleyebiliyorsa diğerini taklit edebilir. Ayrı sunucu adları gelince (5. madde) sertifikalar ayrışır.
8. Servisler aynı işletim sistemi kullanıcısıyla çalışır: rol ayrımı, bilgisayarda kod çalıştırabilen saldırgana karşı
   korumaz (`.env` okunabilir).
