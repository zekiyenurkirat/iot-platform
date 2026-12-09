-- V4: reddedilen_mesajlar (6. tablo). 2. ara raporun ER modelinde (5 tablo) yoktur; ADR-0007 ve DY-8'e bakınız.
--
-- Amaç: işleme servisi Kafka'dan okuduğu bir mesajı işleyemezse (şemaya uymuyor, cihaz tipi çelişiyor, veritabanı
-- bu kayıt için kalıcı hata veriyor) mesajı SESSİZCE kaybetmez: neden ve (kısaltılmış) gövdesiyle buraya yazar,
-- sonra offset'i ilerletir. Böylece hat tıkanmaz, ama kayıp sorgulanabilir kalır.
--
-- Tekrar okumada çift satır olmaması için (konu, bölüm, offset) UNIQUE'tir; yazım ON CONFLICT DO NOTHING iledir.
-- Uygulanmış bir göç dosyası DEĞİŞTİRİLMEZ; değişiklik yeni V dosyasıyla yapılır.
CREATE TABLE rejected_messages (
    id              bigserial     NOT NULL,
    topic           varchar(249)  NOT NULL,
    kafka_partition integer       NOT NULL,
    kafka_offset    bigint        NOT NULL,
    reason          varchar(500)  NOT NULL,
    payload         text          NOT NULL,
    created_at      timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_rejected_messages PRIMARY KEY (id),
    CONSTRAINT uq_rejected_messages_kaynak UNIQUE (topic, kafka_partition, kafka_offset)
);

-- Zaman sırasına göre inceleme için.
CREATE INDEX idx_rejected_messages_created_at ON rejected_messages (created_at);
