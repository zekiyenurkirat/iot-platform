# Demo kontrol listesi

## Öncesi

1. Docker Desktop açık; proje klasöründe `docker compose up -d`, sonra `docker compose ps -a` (servisler "Up", üç tek
   seferlik iş "Exited (0)").
2. Tarayıcıda `http://localhost:5173`, `viewer` ile giriş. Karttaki sayıları not alın.

## Canlı gösterim

Mükerrer **ve alarm** görünsün (yaklaşık 40 saniye; veritabanına gerçek satır ekler):

```powershell
docker compose run --rm simulator --count=600 --rate=20 --duplicate-rate=0.2 --anomaly-rate=0.05
```

Beklenen:
- "Kaydedilen okuma" tam 600 artar.
- "Engellenen mükerrer", simülatör özetindeki "mükerrer gönderilen" kadar artar (yaklaşık 120).
- "Alarm" artar (yaklaşık 30; rastgele olduğu için sayı her koşuda değişir). "Alarmlar" sekmesinde satırlar görünür.

`--anomaly-rate` bir değerin eşik dışına çıkma olasılığıdır (0-1); varsayılanı 0'dır, verilmezse alarm oluşmaz.

## Gösterilebilecek diğer noktalar

- Swagger: `https://127.0.0.1:8443/swagger-ui/index.html` (belirteçsiz istek 401, `viewer` ile eşik güncelleme 403).
- `docker compose stats --no-stream` (bellek).

## Sonrası

`docker compose down` (veri korunur; `-v` **kullanmayın**).
