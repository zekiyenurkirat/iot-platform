-- V2: başlangıç eşikleri. Kural: değer < min_value veya değer > max_value ise alarm.
-- Aralıklar simülatörün değer aralıklarıyla uyumludur (SensorProfile.java, ADR-0003):
--   normal aralık eşiğin İÇİNDE kalır (normal okuma alarm üretmez),
--   anomali aralığı eşiğin DIŞINDA kalır (anomali okuması her zaman alarm üretir).
--
--   Tip          Normal    Anomali    Eşik (min, max)
--   TEMPERATURE  15 - 35   60 - 80    10, 50
--   HUMIDITY     30 - 70   90 - 100   20, 80
--   VIBRATION    0 - 5     20 - 30    0, 10
--
-- UYARI: SensorProfile ya da bu eşikler değişirse diğeri otomatik değişmez; birlikte güncellenmeli (ADR-0004).
INSERT INTO thresholds (sensor_type, min_value, max_value) VALUES
    ('TEMPERATURE', 10, 50),
    ('HUMIDITY', 20, 80),
    ('VIBRATION', 0, 10);
