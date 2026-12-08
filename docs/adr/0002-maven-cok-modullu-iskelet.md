# ADR-0002: Maven çok modüllü iskelet, Spring Boot 4.1 ve ortak mesaj modeli

- Durum: Kabul edildi

## Bağlam

Projede dört uygulama (simülatör, veri alım servisi, işleme servisi, sorgulama API'si) aynı mesaj formatını
paylaşır. Formatın her yerde aynı kalması gerekir; aksi halde simülatörün ürettiği mesajı veri alım servisi
okuyamaz. Ayrıca bilgisayarda Maven kurulu değildir.

Proje "Güvenli ve Ölçeklenebilir" bir platform olarak tanımlandığı için kullanılan çatının güvenlik
yamaları alıyor olması gerekir.

## Kararlar

### 1. Çok modüllü Maven projesi ve Maven Wrapper
- **Yapı:** kök `pom.xml` ve beş modül: `common`, `simulator`, `ingestion-service`, `processing-service`, `query-api`.
- **Neden:** tek komutla hepsi derlenir; ortak kod kopyalanmaz; sürümler tek yerden yönetilir.
- **Alternatif:** her servisi ayrı proje yapmak. Mesaj sınıfı kopyalanır, formatlar zamanla birbirinden kayar.
- **Maven Wrapper (`mvnw.cmd`):** Maven kurulu olmadığı için projenin istediği Maven sürümünü (3.9.16) ilk
  çalıştırmada kendisi indirir; herkes aynı sürümle derler. Betikler bir kez IntelliJ'in kendi Maven'i ile
  üretildi. `only-script` türü seçildi, depoya jar dosyası girmez.
- **Alternatif:** Maven'ı sistem genelinde kurmak. Her bilgisayarda tekrarlanması gerekir, sürümler farklılaşabilir.

### 2. Spring Boot 4.1.3 (4.1 serisinin son düzeltme sürümü)
- **Gerekçe:** Spring Boot 3.5'in ve Spring Security 6.5'in açık kaynak desteği Haziran 2026'da bitti.
  Projenin adı "Güvenli" ve danışmanın alanı güvenlik olduğu için yama almayan bir sürüm zayıf nokta olur.
  4.1 serisi Temmuz 2027'ye kadar destekleniyor; bu bitirme dönemini de kapsıyor.
- **Alternatifler:**
  - Spring Boot 3.5.16 (3.x'in son sürümü): desteği bitti, yeni güvenlik yamaları gelmiyor.
  - Spring Boot 4.2.0: daha yeni, ama bu serinin ilk sürümü; 4.1 serisi ise 4.1.3'e kadar düzeltme almış durumda.
- **Kaynak:** destek tarihleri Spring'in resmî API'sinden doğrulandı (`api.spring.io/projects/spring-boot/generations`):
  3.5.x için açık kaynak destek sonu Haziran 2026, 4.1.x için Temmuz 2027.
- **Boot 4.1.3 ile gelen sürümler** (spring-boot-dependencies POM'undan okundu): Spring Framework 7.0.11,
  Spring Security 7.1.3, Jackson 3.1.8, JUnit 6.0.3, Kafka istemcisi 4.2.2, Flyway 12.4.0, Testcontainers 2.0.5,
  Mockito 5.23.0. Java 17 ve üstü gerekir (Java 21 kullanıyoruz), taban Jakarta EE 11'dir.

### 3. Jackson 3 (`tools.jackson`), sürümünü Spring Boot yönetir
- `common` modülü Spring'e bağımlı değildir; yalnızca `tools.jackson.core:jackson-databind` kullanır ve
  sürüm yazmaz, sürümü Spring Boot belirler (3.1.8).
- Jackson 3'te grup kimliği ve paket adı `com.fasterxml.jackson` yerine `tools.jackson` oldu (yalnızca
  `jackson-annotations` eski adında kaldı). Hatalar artık kontrolsüz (unchecked) istisnadır.
- **Önemli fark:** Jackson 3'te `FAIL_ON_UNKNOWN_PROPERTIES` varsayılan olarak **kapalıdır** (Jackson 2'de açıktı).
  Bilinmeyen alanları reddetme kararımız bu yüzden Jackson'a bırakılmadı, doğrulayıcıda açıkça yazıldı ve
  testle kilitlendi.

### 4. Ortak mesaj modeli ve elle yazılmış doğrulama
- `SensorReading` (Java `record`): alan adları, sırası ve türleri 2. ara rapor Tablo 4.1 ile birebir aynıdır;
  bunu `Tablo41UyumTest` kilitler.
- `ReadingValidator`: altı alan zorunlu, türler katı, UTC zorunlu. İstisna yerine **hata listesi** döndürür;
  veri alım servisi neden reddedildiğini loglayıp "reddedilen" sayacını artırır.
- **Alternatifler:** Lombok (gereksiz kütüphane), Bean Validation veya JSON Schema kütüphanesi (ek bağımlılık;
  kurallar az ve net olduğu için gereksiz).

### 5. Bilinmeyen JSON alanları reddedilir
Mesajda Tablo 4.1'de olmayan bir alan varsa mesaj geçersiz sayılır. Şema doğrulamasını gerçekten katı yapar.
Alternatif sessizce yok saymaktı; daha gevşek ve hatalı alan adlarını gizler.

### 6. Grup ve paket adı: `tr.edu.sakarya.iot`

## Sonuçlar

- `common` modülünde 64 test vardır ve geçer.
- Sürüm değişikliğinden etkilenen yerler (1. raporda "Spring Boot 3" ve "JUnit 5" ifadeleri) ayrıca
  `docs/degisiklik-yonetimi-notlari.md` dosyasında listelidir; 3. raporun Değişiklik Yönetimi tablosuna girecek.
- Spring Boot 4 yenidir; internetteki örneklerin çoğu hâlâ 3.x içindir. Starter adları değişmiştir
  (örn. `spring-boot-starter-webmvc`, `spring-boot-starter-security-test`); yeni bir bağımlılık eklerken
  Boot 4 geçiş rehberine bakılmalıdır.
