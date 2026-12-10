-- V5: engellenen mükerrer kayıtları (7. tablo) ve Kafka kaynak konumu. ADR-0009 ve DY-12'ye bakınız.
--
-- Amaç: ON CONFLICT (event_id) DO NOTHING ile eklenmeyen her mesaj görünür olsun. İşleme servisi, aynı işlemde
-- duplicate_events'e bir satır yazar ve NEDENİNİ ayırır:
--   TEKRAR_GONDERIM : aynı eventId BAŞKA bir Kafka konumundan geldi (sensör yeniden göndermiş ya da MQTT yeniden
--                     teslim etmiş)
--   YENIDEN_OKUMA   : satırın geldiği Kafka konumu yeniden okundu (offset kaydedilmeden yeniden başlatma, yeni grup)
--   BILINMIYOR      : asıl satır V5'ten önce yazılmış, konumu kayıtlı değil
--
-- P13: Kafka konumu (konu, bölüm, offset), konu silinip yeniden yaratılınca yeniden kullanılır. Teklik anahtarına
-- Kafka kayıt zamanı eklenir: yeniden okumada zaman aynıdır (tek satır), yeniden yaratılan konuda farklıdır (yeni satır).
--
-- Bu göç veri silmez; yalnızca sütun ve tablo ekler, rejected_messages'ın teklik kısıtını yenisiyle değiştirir.
-- Uygulanmış bir göç dosyası DEĞİŞTİRİLMEZ; değişiklik yeni V dosyasıyla yapılır.

-- Satırın geldiği Kafka konumu. V5'ten önceki satırlarda boştur.
ALTER TABLE readings
    ADD COLUMN kafka_topic     varchar(249),
    ADD COLUMN kafka_partition integer,
    ADD COLUMN kafka_offset    bigint,
    ADD COLUMN kafka_timestamp timestamptz;

CREATE TABLE duplicate_events (
    id              bigserial    NOT NULL,
    event_id        uuid         NOT NULL,
    device_id       varchar(64)  NOT NULL,
    cause           varchar(20)  NOT NULL,
    topic           varchar(249) NOT NULL,
    kafka_partition integer      NOT NULL,
    kafka_offset    bigint       NOT NULL,
    kafka_timestamp timestamptz  NOT NULL,
    detected_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_duplicate_events PRIMARY KEY (id),
    CONSTRAINT uq_duplicate_events_kaynak UNIQUE (topic, kafka_partition, kafka_offset, kafka_timestamp),
    CONSTRAINT ck_duplicate_events_cause CHECK (cause IN ('TEKRAR_GONDERIM', 'YENIDEN_OKUMA', 'BILINMIYOR')),
    CONSTRAINT fk_duplicate_events_reading FOREIGN KEY (event_id) REFERENCES readings (event_id)
);

-- Nedene göre listeleme ve sayma için (GET /api/duplicates, /api/stats).
CREATE INDEX idx_duplicate_events_cause ON duplicate_events (cause, id);

-- P13 düzeltmesi rejected_messages için de. Eski satırlarda zaman boştur (boş değerler birbirine eşit sayılmaz).
ALTER TABLE rejected_messages ADD COLUMN kafka_timestamp timestamptz;
ALTER TABLE rejected_messages DROP CONSTRAINT uq_rejected_messages_kaynak;
ALTER TABLE rejected_messages
    ADD CONSTRAINT uq_rejected_messages_kaynak UNIQUE (topic, kafka_partition, kafka_offset, kafka_timestamp);
