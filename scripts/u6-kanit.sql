-- U6 kaniti: isleme servisinin veritabanina yazdiklari. SADECE OKUMA YAPAR (INSERT/UPDATE/DELETE yok).
-- Calistirma (PowerShell, proje klasorunde):
--   Get-Content scripts\u6-kanit.sql | docker exec -i iot-postgres psql -U iot -d iotdb
-- Cikti satirlari ASCII (PowerShell 5.1 borusu Turkce harfleri bozabilir, bkz. problem notlari P1).
--
-- Neyi gosterir:
--   1) satir sayilari                     5) son alarmlar (ASCII Turkce ileti)
--   2) mukerrer satir yok (K2)            6) cihaz basina okuma sayisi
--   3) alarm = esik disi okuma sayisi     7) received_at satir basina ayri (N9 gecikme olcumu icin)
--   4) bir okumaya en cok bir alarm       8) reddedilen mesajlar (rejected_messages)
-- Not (3): karsilastirma ANLIK esiklerle yapilir; PUT /api/thresholds ile esik degistirildiyse eski alarmlar
-- geriye donuk yeniden hesaplanmadigi icin fark cikabilir (ADR-0007).
-- Not (7): received_at - measured_at yalnizca simulator ile servis ayni anda calisirken uctan uca gecikmeyi gosterir;
-- sonradan okunan (biriken) mesajlarda fark buyuk cikar. Bu bir hata degildir.

\echo '=== 1. tablo satir sayilari'
SELECT (SELECT count(*) FROM readings)                     AS readings,
       (SELECT count(DISTINCT event_id) FROM readings)     AS benzersiz_event_id,
       (SELECT count(*) FROM devices)                      AS devices,
       (SELECT count(*) FROM alarms)                       AS alarms,
       (SELECT count(*) FROM rejected_messages)            AS rejected;

\echo '=== 2. mukerrer satir var mi? (0 olmali)'
SELECT count(*) - count(DISTINCT event_id) AS mukerrer_satir FROM readings;

\echo '=== 3. alarm tutarliligi: esik disi okuma sayisi = alarm sayisi'
WITH disi AS (
    SELECT r.id
    FROM readings r
    JOIN devices d ON d.device_id = r.device_id
    JOIN thresholds t ON t.sensor_type = d.sensor_type
    WHERE r.value < t.min_value OR r.value > t.max_value
)
SELECT (SELECT count(*) FROM disi)                                          AS esik_disi_okuma,
       (SELECT count(*) FROM alarms)                                        AS alarm,
       (SELECT count(*) FROM disi) = (SELECT count(*) FROM alarms)          AS esit_mi,
       (SELECT count(*) FROM alarms a WHERE a.reading_id NOT IN (SELECT id FROM disi)) AS esik_ici_okumaya_alarm;

\echo '=== 4. bir okumaya birden fazla alarm (0 satir olmali)'
SELECT reading_id, count(*) AS alarm_sayisi FROM alarms GROUP BY reading_id HAVING count(*) > 1;

\echo '=== 5. son 5 alarm'
SELECT a.id, r.device_id, r.value, a.message
FROM alarms a
JOIN readings r ON r.id = a.reading_id
ORDER BY a.id DESC
LIMIT 5;

\echo '=== 6. cihaz basina okuma sayisi'
SELECT device_id, count(*) AS okuma FROM readings GROUP BY device_id ORDER BY device_id;

\echo '=== 7. received_at satir basina ayri mi? (N9; ayni mikrosaniyeye dusen birkac satir ayni degeri alabilir)'
SELECT count(*)                                  AS satir,
       count(DISTINCT received_at)               AS ayri_received_at,
       min(received_at - measured_at)            AS en_kucuk_fark,
       max(received_at - measured_at)            AS en_buyuk_fark
FROM readings;

\echo '=== 8. reddedilen mesajlar (son 5)'
SELECT kafka_partition, kafka_offset, left(reason, 70) AS neden
FROM rejected_messages
ORDER BY id DESC
LIMIT 5;
