# Doğrulanmış kaynaklar (rapor kaynakçası için)

Her kaynak, bağlantısı açılarak (HTTP 200) ve künyesi kaynağın kendi metninden
kontrol edilerek eklenmiştir. Rapora yalnızca bu listeden (ve ileride aynı yöntemle doğrulananlardan)
kaynak girer. "Raporlarda kullanım" sütunu, kaynağın hangi iddiayı desteklediğini gösterir.

| No | Künye | Bağlantı | Rapordaki kullanımı |
| --- | --- | --- | --- |
| K1 | A. Banks, R. Gupta (Ed.), "MQTT Version 3.1.1," OASIS Standard, 29 Ekim 2014. (Önceki sürüm: 5.0 kaynağı, MQTT sürüm kararı nedeniyle 3.1.1 ile değiştirildi; sayfada Clean Session, User Name/Password Flag ve TLS ifadeleri doğrulandı.) | https://docs.oasis-open.org/mqtt/mqtt/v3.1.1/os/mqtt-v3.1.1-os.html | MQTT'nin yayınla/abone ol modeli, kalite düzeyleri (QoS), kalıcı oturum |
| K22 | ISO/IEC 20922:2016, "Information technology - Message Queuing Telemetry Transport (MQTT) v3.1.1." (iso.org sayfası otomatik isteklere 403 verdi; künye IEC mağaza sayfasından ve arama sonuçlarından doğrulandı) | https://webstore.iec.ch/publication/25096 | MQTT 3.1.1'in ISO/IEC standardı olduğu |
| K23 | Eclipse Foundation, "Eclipse Paho Java Client: org.eclipse.paho.client.mqttv3 API belgeleri." (MqttClient.setManualAcks, MqttClient.messageArrivedComplete ve MqttConnectOptions.setCleanSession yöntemleri javadoc'ta doğrulandı) | https://eclipse.dev/paho/files/javadoc/index.html | Manuel onay ve kalıcı oturum |
| K2 | J. Kreps, N. Narkhede, J. Rao, "Kafka: a distributed messaging system for log processing," NetDB'11, Atina, 12 Haziran 2011. | https://people.csail.mit.edu/matei/courses/2015/6.S897/readings/kafka.pdf | Kafka'nın tasarım gerekçesi, yüksek hacimli veri akışı |
| K3 | C. McCabe, "KIP-500: Replace ZooKeeper with a Self-Managed Metadata Quorum," Apache Kafka Wiki. | https://cwiki.apache.org/confluence/display/KAFKA/KIP-500%3A+Replace+ZooKeeper+with+a+Self-Managed+Metadata+Quorum | KRaft modu, ZooKeeper'sız Kafka |
| K4 | A. Mehta, "KIP-98 - Exactly Once Delivery and Transactional Messaging," Apache Kafka Wiki. | https://cwiki.apache.org/confluence/display/KAFKA/KIP-98+-+Exactly+Once+Delivery+and+Transactional+Messaging | Idempotent producer (üretici tarafı mükerrer önleme) |
| K5 | PostgreSQL Global Development Group, "PostgreSQL 16 Documentation: INSERT". | https://www.postgresql.org/docs/16/sql-insert.html | `ON CONFLICT DO NOTHING` davranışı |
| K6 | M. Jones, J. Bradley, N. Sakimura, "JSON Web Token (JWT)," RFC 7519, IETF, Mayıs 2015. | https://www.rfc-editor.org/info/rfc7519 | JWT biçimi ve talepleri |
| K7 | Y. Sheffer, D. Hardt, M. Jones, "JSON Web Token Best Current Practices," RFC 8725 (BCP 225), IETF, Şubat 2020. | https://www.rfc-editor.org/info/rfc8725 | JWT'nin güvenli kullanımı |
| K8 | OWASP, "OWASP Top 10 API Security Risks - 2023". | https://owasp.org/API-Security/editions/2023/en/0x11-t10/ | API güvenlik riskleri, güvenlik testi kapsamı |
| K9 | G. Hohpe, B. Woolf, "Idempotent Receiver," Enterprise Integration Patterns, Addison-Wesley, 2003. | https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html | Alıcı tarafında mükerrer mesaj yönetimi deseni |
| K10 | M. Štufi, B. Bačić, "Designing a Real-Time IoT Data Streaming Testbed for Horizontally Scalable Analytical Platforms: Czech Post Case Study," arXiv:2112.03997, 2021 (ön baskı). | https://arxiv.org/abs/2112.03997 | MQTT ve Kafka ile IoT veri akışı test ortamı örneği |
| K11 | W.-Y. Liang, Y. Yuan, H.-J. Lin, "A Performance Study on the Throughput and Latency of Zenoh, MQTT, Kafka, and DDS," arXiv:2303.09419, 2023 (ön baskı). | https://arxiv.org/abs/2303.09419 | MQTT ve Kafka için verim/gecikme karşılaştırması |

| K12 | M. Jones, D. Hardt, "The OAuth 2.0 Authorization Framework: Bearer Token Usage," RFC 6750, IETF, Ekim 2012. | https://www.rfc-editor.org/info/rfc6750 | Belirteci HTTP isteğinde taşıma (Authorization: Bearer) |
| K13 | Spring Security Project, "Spring Security Reference: OAuth 2.0 Resource Server JWT." | https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html | Spring ile JWT doğrulama |
| K14 | Eclipse Foundation, "mosquitto.conf man page," Eclipse Mosquitto. (`password_file`, `acl_file`, `allow_anonymous` ayarları sayfada geçer) | https://mosquitto.org/man/mosquitto-conf-5.html | Mosquitto kimlik doğrulama ve erişim denetimi ayarları |
| K15 | PostgreSQL Global Development Group, "PostgreSQL 16 Documentation: 5.4. Constraints". | https://www.postgresql.org/docs/16/ddl-constraints.html | UNIQUE kısıtının tanımı |

### Doğrulanmış, henüz kullanılmayan (3. ve 4. raporlar için)
| No | Künye | Bağlantı |
| --- | --- | --- |
| K16 | Spring Security Project, "Spring Security Reference: Method Security." | https://docs.spring.io/spring-security/reference/servlet/authorization/method-security.html |
| K17 | Testcontainers, "Testcontainers for Java" (kısa tanım: Docker konteynerlerinde tek kullanımlık veritabanı vb. örnekleri). | https://java.testcontainers.org/ |
| K18 | Grafana Labs, "Grafana k6 documentation" (açık kaynak performans testi aracı). | https://grafana.com/docs/k6/latest/ |
| K19 | Redgate, "Flyway Documentation" (veritabanı değişikliklerini sürüm kontrolünde yönetme). | https://documentation.red-gate.com/fd/flyway-documentation-138346877.html |
| K20 | Docker Inc., "Docker Compose" (çok konteynerli uygulamaları tanımlama ve çalıştırma). | https://docs.docker.com/compose/ |
| K21 | Object Management Group, "Unified Modeling Language (UML), Version 2.5.1" (yayın tarihi sayfadan doğrulanmadı, yazılmayacak). | https://www.omg.org/spec/UML/2.5.1 |
| K24 | E. Rescorla, "The Transport Layer Security (TLS) Protocol Version 1.3," RFC 9846, IETF, Temmuz 2026. (RFC 8446'nın yerini alır; sayfa başlığı, yazar ve tarih doğrulandı) | https://www.rfc-editor.org/info/rfc9846 | TLS 1.3 (3. rapor, Mühendislik Standartları) |
| K25 | R. Fielding, M. Nottingham, J. Reschke (Ed.), "HTTP Semantics," RFC 9110, IETF, Haziran 2022. | https://www.rfc-editor.org/info/rfc9110 | HTTP / HTTPS |
| K26 | M. Nottingham, E. Wilde, S. Dalal, "Problem Details for HTTP APIs," RFC 9457, IETF, Temmuz 2023. | https://www.rfc-editor.org/info/rfc9457 | Hata yanıtı biçimi |
| K27 | G. Klyne, C. Newman, "Date and Time on the Internet: Timestamps," RFC 3339, IETF, Temmuz 2002. | https://www.rfc-editor.org/info/rfc3339 | ISO 8601 zaman biçimi |
| K28 | F. Yergeau, "UTF-8, a transformation format of ISO 10646," RFC 3629, IETF, Kasım 2003. | https://www.rfc-editor.org/info/rfc3629 | Karakter kodlaması |
| K29 | OpenAPI Initiative, "OpenAPI Specification v3.1.0," Şubat 2021. (API tanımımız 3.1.0 üretir) | https://spec.openapis.org/oas/v3.1.0.html | API tanımı |
| K30 | N. Provos, D. Mazières, "A Future-Adaptable Password Scheme," 1999 USENIX Annual Technical Conference, Monterey, CA, Haziran 1999. | https://www.usenix.org/conference/1999-usenix-annual-technical-conference/future-adaptable-password-scheme | BCrypt parola özeti |
| K31 | "Conventional Commits 1.0.0." (sayfada yazar ve tarih yok) | https://www.conventionalcommits.org/en/v1.0.0/ | Commit iletisi biçimi |
| K32 | PostgreSQL Global Development Group, "PostgreSQL 16 Documentation: 13.3. Explicit Locking." (Deadlocks alt bölümü; 3. rapor notlarında doğrulandı) | https://www.postgresql.org/docs/16/explicit-locking.html | Satır kilidi ve kilitlenme |
| K33 | K. Davis, B. Peabody, P. Leach, "Universally Unique IDentifiers (UUIDs)," RFC 9562, IETF, Mayıs 2024. | https://www.rfc-editor.org/info/rfc9562 |
| K34 | PostgreSQL Global Development Group, "PostgreSQL 16 Documentation: 5.11. Table Partitioning." | https://www.postgresql.org/docs/16/ddl-partitioning.html |
| K35 | PostgreSQL JDBC Driver, "Initializing the Driver" (`reWriteBatchedInserts` özelliği). (sayfada yazar ve tarih görülmedi) | https://jdbc.postgresql.org/documentation/use/ |

## Notlar
- K10 ve K11 hakemli dergi/konferans yayını değil, arXiv ön baskısıdır; raporda bu şekilde belirtilir.
- K4 için yazar olarak yalnızca vikide "oluşturan" görünen kişi (A. Mehta) yazıldı; diğer katkıcılar doğrulanmadığı için "ve ark." eklenmedi.
- K10 (arXiv API'ye göre 2 yazar) ve K11 (3 yazar) için yazar listesi arXiv kaydından alındı.
- Bu raporlarda **yalnızca bu kaynakların desteklediği iddialar** kaynakla ilişkilendirilir.
- K10 ve K11'in tam metinleri okundu (2. rapor, Bölüm 2.5). Raporda sayısal sonuç aktarılmaz; yalnızca niteliksel bulgular
  yazılır. Okunan önemli noktalar: K10 tek düğümlü HiveMQ broker'ı ve Java ile cihaz simülasyonu kullanır, Mosquitto'yu
  performans nedeniyle çalışma dışı bırakır ve mükerrer mesajları ele almaz. K11 MQTT'de QoS 0, Kafka'da acks=0 ile (en
  düşük güvenilirlik) ölçüm yapar; bu projedeki QoS 1 ve acks=all ayarlarıyla doğrudan karşılaştırılamaz.

## 2. rapor için aranacak ek kaynaklar (10–15 hedefi)
Spring Boot / Spring Security belgeleri, Mosquitto belgeleri, Docker Compose belgeleri, Flyway, k6, Testcontainers,
OWASP IoT / ASVS, Kafka tüketici belgeleri. Her biri aynı yöntemle (bağlantı + künye doğrulaması) eklenecek.
