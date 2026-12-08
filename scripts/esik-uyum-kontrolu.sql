-- U4 kanıtı: V2'deki eşikler, simülatörün değer aralıklarıyla (SensorProfile.java, ADR-0003) uyumlu mu?
-- Çalıştırma (PowerShell, proje klasöründe):
--   Get-Content scripts\esik-uyum-kontrolu.sql | docker exec -i iot-postgres psql -U iot -d iotdb
-- Beklenen: üç satırda da iki sütun t.
-- NOT: Aşağıdaki aralıklar SensorProfile.java'dan elle kopyalanmıştır; o dosya değişirse burası da güncellenmelidir.

WITH profil(sensor_type, normal_min, normal_max, anomali_min, anomali_max) AS (
    VALUES ('TEMPERATURE', 15, 35, 60, 80),
           ('HUMIDITY',    30, 70, 90, 100),
           ('VIBRATION',    0,  5, 20, 30)
)
SELECT p.sensor_type,
       -- normal aralığın TAMAMI eşik aralığının içinde: normal okuma alarm üretmez
       (p.normal_min >= t.min_value AND p.normal_max <= t.max_value) AS normal_esigin_icinde,
       -- anomali aralığının TAMAMI eşik aralığının dışında: anomali okuması her zaman alarm üretir
       (p.anomali_min > t.max_value OR p.anomali_max < t.min_value)  AS anomali_esigin_disinda
FROM profil p
JOIN thresholds t USING (sensor_type)
ORDER BY p.sensor_type;
