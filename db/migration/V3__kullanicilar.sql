-- V3: ADMIN ve VIEWER kullanıcıları. Düz parola bu dosyada YOKTUR; Flyway çalışırken ortam değişkenlerinden
-- (FLYWAY_PLACEHOLDERS_ADMIN_PASSWORD, FLYWAY_PLACEHOLDERS_VIEWER_PASSWORD) yer tutucu olarak gelir.
-- Yer tutucu tanımsızsa Flyway hata verir. Hash'i Postgres üretir (pgcrypto, BCrypt, maliyet 10);
-- Spring Security'nin BCryptPasswordEncoder'ı bu biçimi ($2a$10$...) doğrular (U8'de gerçek girişle sınanacak).
--
-- UYARI 1: Bu göç yalnızca BİR KEZ çalışır. .env'deki parola sonradan değişirse veritabanındaki parola DEĞİŞMEZ
--          (ADR-0004). Parola değişikliği yeni bir göçle ya da ileride bir yönetim işlemiyle yapılır.
-- UYARI 2: Parola harf ve rakamdan oluşmalıdır; tırnak gibi karakterler SQL'i bozar.

-- pgcrypto yalnızca burada, hash üretmek için gerekir; bu yüzden eklenti de bu göçte kurulur.
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Boş ya da çok kısa parola ile kullanıcı oluşmasın (ör. yer tutucu boş değerle verilirse).
-- Hata mesajı parolayı içermez.
DO $$
BEGIN
    IF length('${admin_password}') < 12 OR length('${viewer_password}') < 12 THEN
        RAISE EXCEPTION 'Kullanici parolalari en az 12 karakter olmali';
    END IF;
END
$$;

INSERT INTO users (username, password_hash, role) VALUES
    ('admin', crypt('${admin_password}', gen_salt('bf', 10)), 'ADMIN'),
    ('viewer', crypt('${viewer_password}', gen_salt('bf', 10)), 'VIEWER');
