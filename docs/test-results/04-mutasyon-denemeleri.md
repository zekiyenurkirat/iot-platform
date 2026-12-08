# Mutasyon denemeleri (U3 simülatör testlerinin dişli olduğunun kanıtı)

Amaç: testlerin gerçekten kural koruduğunu göstermek. Her denemede **tek bir satır bilerek bozulur**, simülatör
testleri çalıştırılır; test kırılırsa kural korunuyor demektir. Bozulan dosya her seferinde `git checkout` ile geri alınır,
sonra `git diff --quiet` ile çalışma dizininin temiz olduğu doğrulanır.

- Komut (her deneme için): `.\mvnw.cmd -B -pl simulator -am test`
- Mutasyonsuz temel: **110 test, 0 hata, 0 istisna** (BUILD SUCCESS: True)
- Aşağıdaki sayılar ve kırılan test adları Maven çıktısından betikle toplanmıştır, elle yazılmamıştır.

| No | Korunan kural | Bozulan yer | Çalışan test | Başarısız | İstisna | Kırılan test sayısı | Geri alma sonrası git diff |
| --- | --- | --- | --- | --- | --- | --- | --- |
| M1 | Mükerrer mesaj yeni eventId almamalı (birebir aynı gönderim) | `Simulator.java`:76 | 110 | 2 | 0 | 2 | boş (temiz) |
| M2 | eventId seed'den türetilmemeli (her çalıştırmada rastgele) | `ReadingGenerator.java`:34 | 110 | 2 | 0 | 2 | boş (temiz) |
| M3 | Yayın hatası yeniden denenmemeli | `Simulator.java`:104 | 110 | 3 | 0 | 3 | boş (temiz) |
| M4 | Bitişte havadaki mesajların onayı beklenmeli | `Simulator.java`:79 | 110 | 2 | 0 | 2 | boş (temiz) |
| M5 | Parola ekrana/metne yazılmamalı (toString maskeler) | `MqttConnectionSettings.java`:38 | 110 | 2 | 0 | 2 | boş (temiz) |
| M6 | Gönderim hızı ayarlanan hıza uymalı | `Pacer.java`:29 | 110 | 4 | 0 | 4 | boş (temiz) |
| M7 | Ctrl+C ile temiz kesilmenin çıkış kodu 130 olmalı | `RunSummary.java`:63 | 110 | 2 | 0 | 2 | boş (temiz) |
| M8 | Hatasız Ctrl+C kesilmesi SORUN sayılmamalı | `RunSummary.java`:54 | 110 | 3 | 0 | 3 | boş (temiz) |
| M9 | Zaman UTC ve milisaniyeye kesilmeli (ISO-8601) | `ReadingGenerator.java`:50 | 110 | 1 | 0 | 1 | boş (temiz) |
| M10 | Mükerrer gönderim, mükerrer sayacına yazılmalı | `Simulator.java`:96 | 110 | 2 | 0 | 2 | boş (temiz) |

## Ayrıntılar

### M1. Mükerrer mesaj yeni eventId almamalı (birebir aynı gönderim)

`Simulator.java` satır 76:

- Önce: `send(topic, payload, true);`
- Sonra (bozuk): `send(topic, json.toJson(generator.next(device)), true);`

Kırılan testler:

- `SimulatorTest.mukerrerOrani1IkenHerMesajAyniEventIdVeAyniIcerikleTekrarlanir`
- `SimulatorTest.mukerrerOraniDegisinceUretilenBenzersizDegerlerDegismez`

### M2. eventId seed'den türetilmemeli (her çalıştırmada rastgele)

`ReadingGenerator.java` satır 34:

- Önce: `return new ReadingGenerator(Clock.systemUTC(), new Random(seed), UUID::randomUUID, anomalyRate);`
- Sonra (bozuk): `Random ids = new Random(seed); return new ReadingGenerator(Clock.systemUTC(), new Random(seed), () -> new UUID(ids.nextLong(), ids.nextLong()), anomalyRate);`

Kırılan testler:

- `ReadingGeneratorTest.ayniSeedAyniDegerleriAmaFarkliEventIdleriUretir`
- `SimulatorMainTest.ayniSeedIkiCalistirmadaAyniDegerleriAmaFarkliEventIdleriUretir`

### M3. Yayın hatası yeniden denenmemeli

`Simulator.java` satır 104:

- Önce: `stats.recordFailed(error); // yeniden DENENMEZ`
- Sonra (bozuk): `publisher.publish(topic, payload); stats.recordFailed(error);`

Kırılan testler:

- `SimulatorMainTest.yayinHatasiOlursaOzetteGorunurVeCikisKodu1Olur`
- `SimulatorTest.toplamGonderilenHerZamanOnaylananArtiHataArtiOnaysizdir`
- `SimulatorTest.yayinHatasiYenidenDenenmezHataSayacinaEklenir`

### M4. Bitişte havadaki mesajların onayı beklenmeli

`Simulator.java` satır 79:

- Önce: `awaitAcknowledgements();`
- Sonra (bozuk): `/* mutasyon: onay beklenmiyor */`

Kırılan testler:

- `SimulatorTest.onayGelmeyenMesajlarZamanSiniriSonrasiOnaysizSayilir`
- `SimulatorTest.sonradanGelenOnaylarBeklemeSirasindaSayilir`

### M5. Parola ekrana/metne yazılmamalı (toString maskeler)

`MqttConnectionSettings.java` satır 38:

- Önce: `(password == null ? "yok" : "****")`
- Sonra (bozuk): `(password == null ? "yok" : password)`

Kırılan testler:

- `MqttConnectionSettingsTest.toStringParolayiGizler`
- `SimulatorConfigTest.ayarNesnesiVeOzetSatiriParolaIcermez`

### M6. Gönderim hızı ayarlanan hıza uymalı

`Pacer.java` satır 29:

- Önce: `(long) (1_000_000_000d / ratePerSecond)`
- Sonra (bozuk): `(long) (2_000_000_000d / ratePerSecond)`

Kırılan testler:

- `PacerTest.cokGeriKalininceTakvimSifirlanirVeBirikenYigilmaGonderilmez`
- `PacerTest.kucukGeriKalmadaBeklemedenYetisirOrtalamaHizKorunur`
- `PacerTest.saniyedeBinMesajHizindaBinMesajYaklasikBirSaniyeSurer`
- `PacerTest.saniyedeOnMesajHizindaOnbirinciMesajBirSaniyedeGonderilir`

### M7. Ctrl+C ile temiz kesilmenin çıkış kodu 130 olmalı

`RunSummary.java` satır 63:

- Önce: `case INTERRUPTED -> 130;`
- Sonra (bozuk): `case INTERRUPTED -> 1;`

Kırılan testler:

- `RunSummaryTest.ctrlCIleKesilipHataVeOnaysizYoksaSorunDegildirKodu130`
- `SimulatorMainTest.ctrlCIleTemizKesilirseYaridaKesildiYazarVeCikisKodu130Olur`

### M8. Hatasız Ctrl+C kesilmesi SORUN sayılmamalı

`RunSummary.java` satır 54:

- Önce: `case INTERRUPTED -> Verdict.INTERRUPTED;`
- Sonra (bozuk): `case INTERRUPTED -> Verdict.PROBLEM;`

Kırılan testler:

- `RunSummaryTest.ctrlCIleKesilipHataVeOnaysizYoksaSorunDegildirKodu130`
- `SimulatorMainTest.ctrlCIleTemizKesilirseYaridaKesildiYazarVeCikisKodu130Olur`
- `SummaryFormatterTest.ctrlCIleTemizKesilmeYaridaKesildiYazarSorunVarYazmaz`

### M9. Zaman UTC ve milisaniyeye kesilmeli (ISO-8601)

`ReadingGenerator.java` satır 50:

- Önce: `clock.instant().truncatedTo(ChronoUnit.MILLIS)`
- Sonra (bozuk): `clock.instant()`

Kırılan testler:

- `ReadingGeneratorTest.zamanUtcVeMilisaniyeyeKesilir`

### M10. Mükerrer gönderim, mükerrer sayacına yazılmalı

`Simulator.java` satır 96:

- Önce: `stats.recordDuplicateSent();`
- Sonra (bozuk): `stats.recordUniqueSent();`

Kırılan testler:

- `SimulatorMainTest.normalCalismaOzetiYazarVe0Doner`
- `SimulatorTest.mukerrerOrani1IkenHerMesajAyniEventIdVeAyniIcerikleTekrarlanir`
