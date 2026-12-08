# Değişiklik Yönetimi notları (3. ara rapor için)

Bu dosya, tasarımdan sonra verilen kararların raporlardaki hangi ifadeleri etkilediğini toplar.
3. raporun Değişiklik Yönetimi tablosu buradan yazılacak. **1. ve 2. rapor bu dosyadaki nedenlerle henüz
değiştirilmedi.** Raporlarda tarih yazılmaz; bu yüzden tabloda tarih sütunu yoktur.

## DY-1: Spring Boot 3 yerine Spring Boot 4.1.3

| | |
| --- | --- |
| Eski | Spring Boot 3 |
| Yeni | Spring Boot 4.1.3 |
| Gerekçe | Spring Boot 3.5'in ve Spring Security 6.5'in açık kaynak desteği Haziran 2026'da bitti; 4.1 Temmuz 2027'ye kadar destekleniyor (ADR-0002) |
| Alternatifler | 3.5.16 (desteği bitti), 4.2.0 (serinin ilk sürümü) |
| Karar veren | Öğrenci |

**Raporlardaki "Spring Boot 3" ifadesinin geçtiği yerler:**

| Yer | Metin | Yapılacak |
| --- | --- | --- |
| 1. rapor, `docs/raporlar/rapor1.py` 230. satır (Tablo 3.2, ilk satır) | "Java 21, Spring Boot 3, Maven" | 3. raporda "Spring Boot 4.1" olarak anlatılır; 1. rapor tarihçe olarak kalır |
| 1. rapor, `rapor1.py` 327. satır (Tablo 4.2, maliyet) | "Java 21, Spring Boot, Kafka, ..." | Sürüm yok, değişiklik gerekmez |

2. raporda "Spring Boot" sürümü geçmiyor ("Spring Security" geçiyor, sürümsüz).
Proje belgesi `CLAUDE.md` 21. satırda da "Spring Boot 3" yazıyor (rapor değil, güncellenmesi öğrencinin kararına bağlı).

## DY-2: JUnit 5 yerine JUnit 6.0.3 (Spring Boot 4.1 yönetiyor)

Spring Boot 4.1.3'ün BOM'u JUnit Jupiter 6.0.3'ü getiriyor. Test yazma biçimi aynı (`org.junit.jupiter.api`);
yalnızca sürüm numarası değişti.

| Yer | Metin |
| --- | --- |
| 1. rapor, `rapor1.py` 243. satır (Tablo 3.2) | "JUnit 5, Mockito, Testcontainers" |
| 1. rapor, `rapor1.py` 348. satır (Bölüm 4.3) | "birim testleri (JUnit 5, Mockito)" |
| `CLAUDE.md` 27. satır | "Test: JUnit 5, Mockito, Testcontainers" |

## DY-3: Sürümsüz geçen ama sürümü değişen kütüphaneler (raporlarda değişiklik gerekmez)

Raporlarda sürüm yazılmadığı için ifadeler doğru kalıyor; 3. raporda "kullanılan teknolojiler"
bölümünde gerçek sürümler yazılmalı.

| Kütüphane | Boot 4.1.3 ile gelen | Fark |
| --- | --- | --- |
| Jackson | 3.1.8 | grup kimliği ve paket `tools.jackson`; bilinmeyen alan reddi varsayılan kapalı |
| Spring Security | 7.1.3 | yeni ana sürüm |
| Testcontainers | 2.0.5 | yeni ana sürüm |
| Flyway | 12.4.0 | |
| Kafka istemcisi | 4.2.2 | |

## Daha önce yapılan değişiklikler (bilgi için; raporlara işlendi)

| Değişiklik | Eski | Yeni | Gerekçe |
| --- | --- | --- | --- |
| MQTT sürümü | 5.0 (kaynak [1]) | 3.1.1 (ISO/IEC 20922) | Paho mqttv3 istemcisi olgun, manuel onay ve kalıcı oturum destekliyor |
| TLS | "zaman kalırsa eklenecek" | MQTT ve REST API için 3. rapor kapsamında zorunlu | Projenin güvenlik iddiası |
