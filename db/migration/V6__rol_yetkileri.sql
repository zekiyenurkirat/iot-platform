-- V6: servis rollerinin tablo yetkileri (en az yetki). Roller db/roller.sql ile oluşturulur. ADR-0011.
-- Yazılmayan her şey yasaktır: hiçbir servis silemez, boşaltamaz ya da tablo değiştiremez.

-- İşleme servisi: eşikleri okur; cihaz, okuma, alarm, ret ve mükerrer kaydı EKLER.
-- SELECT, "ON CONFLICT ... DO NOTHING", "RETURNING id" ve mükerrer nedeninin belirlenmesi için gerekir.
GRANT SELECT ON thresholds, flyway_schema_history TO iot_processing;
GRANT SELECT, INSERT ON devices, readings, alarms, rejected_messages, duplicate_events TO iot_processing;
GRANT USAGE ON SEQUENCE readings_id_seq, alarms_id_seq, rejected_messages_id_seq, duplicate_events_id_seq
    TO iot_processing;
-- users tablosuna hiçbir yetkisi YOK

-- Sorgulama API'si: okur; yalnızca eşik değerlerini günceller
GRANT SELECT ON thresholds, devices, readings, alarms, rejected_messages, duplicate_events, flyway_schema_history TO iot_api;
GRANT UPDATE (min_value, max_value, updated_at) ON thresholds TO iot_api;
GRANT SELECT (username, password_hash, role) ON users TO iot_api;
