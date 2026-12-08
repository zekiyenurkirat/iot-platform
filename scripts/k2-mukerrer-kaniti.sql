-- K2 (başarı kriteri 2) ilk kanıtı: aynı event_id ile iki INSERT, tabloda tek satır kalır.
-- Çalıştırma (PowerShell, proje klasöründe):
--   Get-Content scripts\k2-mukerrer-kaniti.sql | docker exec -i iot-postgres psql -U iot -d iotdb
-- Her sey tek islemde yapilip en sonda ROLLBACK ile geri alinir: veritabaninda deneme verisi kalmaz.
-- (Cikti satirlari ASCII: PowerShell 5.1 borusu Turkce harfleri bozabilir, bkz. problem notlari P1.)
-- Beklenen: ilk INSERT "INSERT 0 1", İKİNCİ INSERT "INSERT 0 0", tek_satir_mi = t.
-- İşleme servisi (U6) aynı ifadeyi kullanacak: INSERT ... ON CONFLICT (event_id) DO NOTHING RETURNING id

\set ON_ERROR_STOP on
BEGIN;

\echo '--- on kosul: cihaz kaydi (readings.device_id yabanci anahtar)'
INSERT INTO devices (device_id, sensor_type, unit) VALUES ('sensor-k2', 'TEMPERATURE', 'C');

\echo '--- 1. INSERT (yeni event_id): 1 satir eklenmeli'
INSERT INTO readings (event_id, device_id, value, measured_at)
VALUES ('11111111-2222-3333-4444-555555555555', 'sensor-k2', 23.5, '2000-01-01T00:00:00Z')
ON CONFLICT (event_id) DO NOTHING
RETURNING id, event_id, device_id, value;

\echo '--- 2. INSERT (AYNI event_id, mukerrer): 0 satir eklenmeli'
INSERT INTO readings (event_id, device_id, value, measured_at)
VALUES ('11111111-2222-3333-4444-555555555555', 'sensor-k2', 23.5, '2000-01-01T00:00:00Z')
ON CONFLICT (event_id) DO NOTHING
RETURNING id, event_id, device_id, value;

\echo '--- sonuc: bu event_id icin kac satir var?'
SELECT count(*) AS satir_sayisi, count(*) = 1 AS tek_satir_mi
FROM readings
WHERE event_id = '11111111-2222-3333-4444-555555555555';

ROLLBACK;
\echo '--- geri alindi: readings tablosundaki toplam satir'
SELECT count(*) AS readings_toplam FROM readings;
