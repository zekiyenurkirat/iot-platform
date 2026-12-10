-- Servis rolleri (en az yetki). Süper kullanıcıyla, Flyway'den ÖNCE çalışır (docker-compose: db-roles). Tekrar
-- çalıştırılabilir: rol varsa yalnızca parolasını yeniler. Veri silmez.
--
--   iot_flyway     : tabloların sahibi, göçleri çalıştırır
--   iot_processing : işleme servisi (yalnızca gereken ekleme ve okuma; yetkiler V6'da)
--   iot_api        : sorgulama API'si (okuma, yalnızca eşik güncelleme; yetkiler V6'da)
--
-- Parolalar ortam değişkeninden okunur; bu dosyada yoktur.
\set ON_ERROR_STOP on
\getenv flyway_parola DB_FLYWAY_PASSWORD
\getenv isleme_parola DB_PROCESSING_PASSWORD
\getenv api_parola DB_API_PASSWORD

SELECT format('CREATE ROLE %I', r) FROM unnest(ARRAY['iot_flyway', 'iot_processing', 'iot_api']) AS r
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = r) \gexec

ALTER ROLE iot_flyway     WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'flyway_parola';
ALTER ROLE iot_processing WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'isleme_parola';
ALTER ROLE iot_api        WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'api_parola';

-- CREATE (veritabanı): V3'teki pgcrypto (güvenilir eklenti) boş bir veritabanında bu yetkiyle kurulur
SELECT format('GRANT CONNECT, CREATE ON DATABASE %I TO iot_flyway', current_database()) \gexec
SELECT format('GRANT CONNECT ON DATABASE %I TO iot_processing, iot_api', current_database()) \gexec
GRANT USAGE, CREATE ON SCHEMA public TO iot_flyway;
GRANT USAGE ON SCHEMA public TO iot_processing, iot_api;

-- Daha önce süper kullanıcının oluşturduğu tabloların sahipliği devredilir (bağlı diziler de birlikte geçer)
SELECT format('ALTER TABLE %I.%I OWNER TO iot_flyway', schemaname, tablename)
FROM pg_tables WHERE schemaname = 'public' AND tableowner <> 'iot_flyway' \gexec
