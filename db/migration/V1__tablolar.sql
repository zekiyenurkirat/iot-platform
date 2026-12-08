-- V1: 5 tablo. Şema, 2. ara raporun ER modeli (Şekil 4.2, Tablo 4.4) ile aynıdır.
-- Rapordaki ER'de olmayan eklemeler (ADR-0004): NOT NULL, DEFAULT now(), CHECK kısıtları,
-- alarms(created_at) indeksi ve okunur kısıt adları.
-- Uygulanmış bir göç dosyası DEĞİŞTİRİLMEZ (Flyway sağlama toplamı hatası verir); değişiklik yeni V dosyasıyla yapılır.

-- Sensör tipi başına alt ve üst eşik. Tip listesi sabittir (common modülündeki SensorType ile aynı).
CREATE TABLE thresholds (
    sensor_type varchar(20)      NOT NULL,
    min_value   double precision NOT NULL,
    max_value   double precision NOT NULL,
    updated_at  timestamptz      NOT NULL DEFAULT now(),
    CONSTRAINT pk_thresholds PRIMARY KEY (sensor_type),
    CONSTRAINT ck_thresholds_tip CHECK (sensor_type IN ('TEMPERATURE', 'HUMIDITY', 'VIBRATION')),
    CONSTRAINT ck_thresholds_aralik CHECK (min_value < max_value)
);

-- Cihazlar ilk mesajda otomatik kaydedilir (işleme servisi). device_id en fazla 64, unit en fazla 16 karakter:
-- common modülündeki ReadingValidator ile aynı sınırlar.
CREATE TABLE devices (
    device_id   varchar(64) NOT NULL,
    sensor_type varchar(20) NOT NULL,
    unit        varchar(16) NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_devices PRIMARY KEY (device_id),
    CONSTRAINT fk_devices_sensor_type FOREIGN KEY (sensor_type) REFERENCES thresholds (sensor_type)
);

-- Ölçümler. Mükerrer önleme: event_id üzerindeki UNIQUE kısıt + INSERT ... ON CONFLICT (event_id) DO NOTHING.
CREATE TABLE readings (
    id          bigserial        NOT NULL,
    event_id    uuid             NOT NULL,
    device_id   varchar(64)      NOT NULL,
    value       double precision NOT NULL,
    measured_at timestamptz      NOT NULL,
    received_at timestamptz      NOT NULL DEFAULT now(),
    CONSTRAINT pk_readings PRIMARY KEY (id),
    CONSTRAINT uq_readings_event_id UNIQUE (event_id),
    CONSTRAINT fk_readings_device FOREIGN KEY (device_id) REFERENCES devices (device_id)
);

-- Cihaza göre zaman aralığı sorguları için (GET /api/devices/{id}/readings, .../latest).
CREATE INDEX idx_readings_device_measured ON readings (device_id, measured_at);

-- Eşik aşımı kayıtları. Bir okuma için en fazla bir alarm: UNIQUE(reading_id).
CREATE TABLE alarms (
    id         bigserial    NOT NULL,
    reading_id bigint       NOT NULL,
    message    varchar(255) NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_alarms PRIMARY KEY (id),
    CONSTRAINT uq_alarms_reading_id UNIQUE (reading_id),
    CONSTRAINT fk_alarms_reading FOREIGN KEY (reading_id) REFERENCES readings (id)
);

-- Zaman aralığına göre alarm sorgusu için (GET /api/alarms).
CREATE INDEX idx_alarms_created_at ON alarms (created_at);

-- Kullanıcılar ve roller. password_hash BCrypt'tir (60 karakter); düz parola hiçbir yerde saklanmaz.
CREATE TABLE users (
    id            bigserial    NOT NULL,
    username      varchar(50)  NOT NULL,
    password_hash varchar(100) NOT NULL,
    role          varchar(10)  NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT ck_users_role CHECK (role IN ('ADMIN', 'VIEWER'))
);
