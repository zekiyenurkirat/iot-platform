# V5 geri dönüş planı

V5 (`duplicate_events` ve Kafka konumu sütunları, ADR-0009) bir sorun çıkarırsa ne yapılacağı. **Bu plan yazıldı,
çalıştırılmadı.**

## Yedek

- Konum: `%USERPROFILE%\iot-yedek\iotdb-v5-oncesi-<zaman damgası>.dump` (depo dışında).
- Biçim: `pg_dump -Fc` (V5'ten hemen önceki `iotdb`).
- İçinde kullanıcı parola özetleri vardır: paylaşılmaz, depoya konmaz.
- Yalnızca içindekiler listesi okunarak denetlendi (`pg_restore --list`); **geri yükleme denenmedi**.

## Önce hangi yol?

1. **İleri düzeltme (tercih edilen).** Sorun koddaysa kod düzeltilir. Şemada değişiklik gerekiyorsa yeni bir göç (V6) yazılır;
   uygulanmış V5 dosyası değiştirilmez. Veri kaybı yoktur.
2. **Yedekten dönüş.** Yalnızca veritabanının kendisi bozulduysa ya da V5 öncesine dönmek şartsa. Aşağıdaki adımlar hiçbir
   veritabanını silmez: yedek yeni bir veritabanına yüklenir, sonra adlar değiştirilir.

## Yedekten dönüş adımları

Proje klasöründe, PowerShell. Veritabanı kullanıcısı `.env`'deki `POSTGRES_USER` (aşağıda `iot`).

1. İşleme servisini, API'yi ve simülatörü durdurun (Ctrl+C). Veri alım servisi yalnızca Kafka'ya yazdığı için açık kalabilir.
2. **Kodu V5 öncesine alın.** `db/migration` içinde V5 dosyası dururken `docker compose up -d`, V5'i geri yüklenen veritabanına
   yeniden uygular. Ayrıca eski işleme servisi V5'li veritabanında reddedilen mesajı yazamaz; kod ile şema birlikte dönmelidir.

   ```powershell
   git switch --detach 0a87520
   ```

   ```powershell
   .\mvnw.cmd -B -pl simulator,processing-service,query-api -am package -DskipTests
   ```

3. Yedeği kapsayıcıya kopyalayın (dosya adını kendi yedeğinizle değiştirin):

   ```powershell
   docker cp "$env:USERPROFILE\iot-yedek\iotdb-v5-oncesi-<zaman damgası>.dump" iot-postgres:/tmp/geri.dump
   ```

4. Yeni bir veritabanına yükleyin:

   ```powershell
   docker exec iot-postgres createdb -U iot -O iot iotdb_geri
   ```

   ```powershell
   docker exec iot-postgres pg_restore -U iot -d iotdb_geri /tmp/geri.dump
   ```

5. Yüklemeyi doğrulayın. Beklenen: `8755 | 46 | 2 | 10 | 4` (okuma, alarm, ret, cihaz, şema sürümü).

   ```powershell
   docker exec iot-postgres psql -U iot -d iotdb_geri -tAc "select (select count(*) from readings), (select count(*) from alarms), (select count(*) from rejected_messages), (select count(*) from devices), (select max(version::int) from flyway_schema_history where success)"
   ```

6. Adları değiştirin (V5'li veritabanı `iotdb_v5` adıyla saklanır):

   ```powershell
   docker exec iot-postgres psql -U iot -d postgres -c "ALTER DATABASE iotdb RENAME TO iotdb_v5"
   ```

   ```powershell
   docker exec iot-postgres psql -U iot -d postgres -c "ALTER DATABASE iotdb_geri RENAME TO iotdb"
   ```

   "is being accessed by other users" hatası alınırsa açık kalan servis ya da `psql` oturumu kapatılır.

7. İşleme servisini ve API'yi eski koddan başlatın.

## Yedekten sonra yazılan veriler

Yedekten sonra `iotdb`'ye yazılan satırlar geri yüklenen veritabanında yoktur; `iotdb_v5` içinde durur. Kafka'daki saklama
süresi dolmadıysa yeniden yazdırılabilir: işleme servisi bir kez yeni bir tüketici grubuyla baştan okutulur (U7 T-C ile aynı
yöntem; `UNIQUE(event_id)` çift satırı önler).

```powershell
$env:PROCESSING_GROUP_ID = "iot-processing-geri"
$env:PROCESSING_OFFSET_RESET = "earliest"
.\scripts\run-processing.ps1
```

## Yapılmayacaklar

- `docker compose down -v` (bütün verileri siler).
- Uygulanmış göç dosyasını değiştirmek ya da `flyway_schema_history` tablosunu elle düzenlemek.
