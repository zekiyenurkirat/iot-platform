"""U11b: ozet.csv, lag.csv ve bellek.csv'den tablo (ozet.md) ve grafikler (PNG) üretir. Yalnızca okur ve yazar."""
import collections
import csv
import os
import statistics
import sys

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402

klasor = sys.argv[1]


def oku(ad):
    yol = os.path.join(klasor, ad)
    if not os.path.exists(yol):
        return []
    with open(yol, encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def sayi(x):
    return float(x) if x not in (None, "") else None


def ortanca(satirlar, alan):
    degerler = [sayi(s[alan]) for s in satirlar if s[alan] != ""]
    return statistics.median(degerler) if degerler else None


def yaz(x, hane=0):
    return "-" if x is None else f"{x:.{hane}f}"


def kaydet(ad):
    plt.tight_layout()
    plt.savefig(os.path.join(klasor, ad), dpi=130)
    plt.close()


ozet = oku("ozet.csv")
if not ozet:
    sys.exit("grafik: ozet.csv boş")



def gecerli(satir):
    """Plan kuralı: negatif gecikme görülen koşu geçersiz sayılır (ham ozet.csv'den silinmez, hesaplara girmez)."""
    return satir["negatif_gecikme"] in ("", "0")


gruplar_hepsi = collections.OrderedDict()
for s in ozet:
    gruplar_hepsi.setdefault((s["faz"], s["hedef_hiz"], s["ornek"]), []).append(s)
# Grafikler ve ortancalar yalnızca geçerli koşulardan
gruplar = collections.OrderedDict()
for anahtar, tum in gruplar_hepsi.items():
    gecerliler = [s for s in tum if gecerli(s)]
    if gecerliler:
        gruplar[anahtar] = gecerliler
gecersiz = [s for s in ozet if not gecerli(s)]

with open(os.path.join(klasor, "ozet.md"), "w", encoding="utf-8") as f:
    f.write("# U11b ölçüm özeti\n\nTekrarlı koşularda değerler **ortancadır**. Gecikme: `received_at - measured_at` (işlenme) ve "
            "`commit - measured_at` (görünür olma). LAG yaklaşık 8-10 sn'de bir örneklendi.\n\n"
            "**Geçerlilik kuralı (plan):** negatif gecikme görülen koşu geçersiz sayılır. Geçersiz koşular hız, gecikme, LAG ve doyum "
            "sütunlarına girmez; `Koşu` sütunu geçerli/toplam koşu sayısını gösterir. Kayıp ve çift satır saymaları saat "
            "kullanmadığı için tüm koşulardan toplanır. Ayrıntı: `degerlendirme.md`.\n\n")
    f.write("| Aşama | Hedef/sn | Örnek | Koşu | Gönderilen/sn | Yazılan/sn | p50 / p95 işlenme (ms) | p50 / p95 görünür (ms) | "
            "LAG sonu | Kayıp | Çift | Doyum |\n| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |\n")
    for (faz, hiz, ornek), tum in gruplar_hepsi.items():
        if faz == "birikim":
            continue
        g = [s for s in tum if gecerli(s)]
        kayip = sum(int(float(s["kayip"] or 0)) for s in tum)
        cift = sum(int(float(s["cift_satir"] or 0)) for s in tum)
        doyum = "-" if faz in ("mukerrer", "cokme") else f"{sum(s['doyum'] == 'evet' for s in g)}/{len(g)}"
        kosu = str(len(g)) if len(g) == len(tum) else f"{len(g)}/{len(tum)}"
        f.write(f"| {faz} | {hiz} | {ornek} | {kosu} | {yaz(ortanca(g, 'gonderilen_hiz'))} | {yaz(ortanca(g, 'yazilan_hiz'))} | "
                f"{yaz(ortanca(g, 'p50_islenme_ms'))} / {yaz(ortanca(g, 'p95_islenme_ms'))} | "
                f"{yaz(ortanca(g, 'p50_commit_ms'))} / {yaz(ortanca(g, 'p95_commit_ms'))} | {yaz(ortanca(g, 'lag_gonderim_sonu'))} | "
                f"{kayip} | {cift} | {doyum} |\n")
    if gecersiz:
        f.write("\n## Geçersiz sayılan koşular (negatif gecikme)\n\n| Koşu | Negatif örnek sayısı |\n| --- | --- |\n")
        for s in gecersiz:
            f.write(f"| {s['anahtar']} | {s['negatif_gecikme']} |\n")
        f.write("\nDuyarlılık: aynı basamağın ortancası, geçersiz koşu dahil ve hariç (ms, p95 görünür olma).\n\n"
                "| Basamak | Tüm koşular | Yalnızca geçerli |\n| --- | --- | --- |\n")
        for (faz, hiz, ornek), tum in gruplar_hepsi.items():
            if any(not gecerli(s) for s in tum):
                f.write(f"| {faz} {hiz}/sn | {yaz(ortanca(tum, 'p95_commit_ms'), 1)} ({len(tum)} koşu) | "
                        f"{yaz(ortanca([s for s in tum if gecerli(s)], 'p95_commit_ms'), 1)} "
                        f"({sum(gecerli(s) for s in tum)} koşu) |\n")
    birikim = [s for s in ozet if s["faz"] == "birikim"]
    if birikim:
        f.write("\n## Birikim boşaltma (yalnızca işleme kapasitesi)\n\n| Sıra | Örnek | Biriken | Süre (sn) | Satır/sn | Kayıp |\n"
                "| --- | --- | --- | --- | --- | --- |\n")
        for s in birikim:
            f.write(f"| {s['tekrar']} | {s['ornek']} | {s['birikim']} | {s['bosaltma_sn']} | {s['bosaltma_hizi']} | {s['kayip']} |\n")
    for s in ozet:
        if s["faz"] == "mukerrer":
            f.write(f"\n## Mükerrerli koşu (3 örnek)\n\nBenzersiz {s['benzersiz_gonderilen']}, yeni satır {s['yeni_satir']}; "
                    f"mükerrer gönderilen {s['mukerrer_gonderilen']}, TEKRAR_GONDERIM kaydı {s['tekrar_gonderim_kaydi']}; "
                    f"çift satır {s['cift_satir']}.\n")
        if s["faz"] == "cokme":
            f.write(f"\n## Kapsayıcıda ani çökme (`docker kill`)\n\nÖldürülen {s['oldurulen']}; hemen sonra çalışan örnek "
                    f"{s['kalan_ornek']}; durumu: {s['oldurulen_durumu']}; bölümlerin dağıtılması {s['yeniden_dagitim_sn'] or '-'} sn "
                    f"(örnekleme aralığı kadar belirsizlik); kayıp {s['kayip']}, çift satır {s['cift_satir']}, "
                    f"yeniden okuma kaydı {s['yeniden_okuma_kaydi']}.\n")
        if s["faz"] == "dayaniklilik":
            f.write(f"\n## Kısa dayanıklılık koşusu\n\nHedef {s['hedef_hiz']}/sn; kayıp {s['kayip']}; p95 ilk pencere "
                    f"{s['p95_ilk_pencere_ms']} ms, son pencere {s['p95_son_pencere_ms']} ms; proje belleği başta "
                    f"{s['bellek_ilk_mib']} MiB, sonda {s['bellek_son_mib']} MiB; ERROR {s['hata_satiri']}, WARN {s['uyari_satiri']}.\n")

# Aynı bilgisayarda çalışan akilli-ev kapsayıcılarının gürültüsü: ham döküm depoya girmez, aşama başına toplam yazılır
diger = oku("akilli-ev.csv")
if diger:
    fazlar = {s["anahtar"]: s["faz"] for s in ozet}
    anlar = collections.OrderedDict()
    for s in diger:
        if s["anahtar"] in fazlar:
            toplam = anlar.setdefault((fazlar[s["anahtar"]], s["anahtar"], s["zaman"]), [0.0, 0.0])
            toplam[0] += float(s["cpu_yuzde"])
            toplam[1] += float(s["bellek_mib"])
    asamalar = collections.OrderedDict()
    for (faz, _, _), toplam in anlar.items():
        asamalar.setdefault(faz, []).append(toplam)
    with open(os.path.join(klasor, "ozet.md"), "a", encoding="utf-8") as f:
        f.write("\n## Aynı bilgisayardaki akilli-ev kapsayıcıları (yalnızca okundu; toplam, ortalama)\n\n"
                "| Aşama | İşlemci (% bir çekirdek) | Bellek (MiB) |\n| --- | --- | --- |\n")
        for faz, d in asamalar.items():
            f.write(f"| {faz} | {statistics.mean(x[0] for x in d):.1f} | {statistics.mean(x[1] for x in d):.0f} |\n")

basamak = [(int(h), g) for (faz, h, _), g in gruplar.items() if faz == "basamak"]
if basamak:
    basamak.sort()
    x = [h for h, _ in basamak]
    fig, (a, b) = plt.subplots(1, 2, figsize=(11, 4))
    a.plot(x, [ortanca(g, "yazilan_hiz") for _, g in basamak], "o-", label="yazılan")
    a.plot(x, x, "--", color="gray", label="hedef")
    a.set(xlabel="hedef mesaj/sn", ylabel="yazılan okuma/sn", title="Hız basamakları (1 işleme örneği)")
    a.legend()
    for alan, ad in (("p50_commit_ms", "medyan"), ("p95_commit_ms", "p95")):
        b.plot(x, [ortanca(g, alan) for _, g in basamak], "o-", label=ad)
    b.set(xlabel="hedef mesaj/sn", ylabel="ms", title="Görünür olma gecikmesi", yscale="log")
    b.legend()
    kaydet("hiz.png")

lag = oku("lag.csv")
if lag:
    gecerli_anahtarlar = {s["anahtar"] for s in ozet if gecerli(s)}
    tum_seriler = collections.OrderedDict()
    for s in lag:
        if s["anahtar"] in gecerli_anahtarlar and s["anahtar"].startswith(("basamak", "canli")):
            tum_seriler.setdefault(s["anahtar"], []).append((float(s["saniye"]), float(s["lag"])))
    # lag-tumu.png: her basamağın ilk tekrarı; lag.png: raporda okunur olsun diye dört seçilmiş koşu
    secilen = collections.OrderedDict([
        ("basamak-1000-t1", "1000/sn, 1 örnek"),
        ("canli-3000-o1-t1", "3000/sn, 1 örnek, 1. tekrar"),
        ("canli-3000-o1-t3", "3000/sn, 1 örnek, 3. tekrar"),
        ("canli-3000-o3-t1", "3000/sn, 3 örnek, 1. tekrar"),
    ])
    for dosya, anahtarlar, baslik in (
            ("lag-tumu.png", [a for a in tum_seriler if a.endswith("t1")], "LAG zaman serisi (ilk tekrarlar)"),
            ("lag.png", [a for a in secilen if a in tum_seriler], "LAG zaman serisi (seçilmiş koşular)")):
        if anahtarlar:
            plt.figure(figsize=(11, 5))
            for a in anahtarlar:
                d = tum_seriler[a]
                plt.plot([t for t, _ in d], [v for _, v in d], label=secilen.get(a, a))
            plt.xlabel("saniye")
            plt.ylabel("Kafka LAG")
            plt.title(baslik)
            plt.legend(fontsize=8, ncol=2 if dosya == "lag-tumu.png" else 1)
            kaydet(dosya)

canli = [(int(h), int(n), g) for (faz, h, n), g in gruplar.items() if faz == "canli"]
birikim = [s for s in ozet if s["faz"] == "birikim"]
if canli or birikim:
    fig, (a, b) = plt.subplots(1, 2, figsize=(11, 4))
    etiket = [f"{h}/sn\n{n} örnek" for h, n, _ in canli]
    a.bar(etiket, [ortanca(g, "p95_commit_ms") or 0 for _, _, g in canli])
    a.set(ylabel="p95 görünür olma (ms, log ölçek)", title="Canlı: 1 ve 3 örnek", yscale="log")
    b.bar([f"{s['tekrar']}. koşu\n{s['ornek']} örnek" for s in birikim], [sayi(s["bosaltma_hizi"]) or 0 for s in birikim])
    b.set(ylabel="satır/sn", title="Birikim boşaltma")
    kaydet("ornek.png")

day = [s for s in lag if s["anahtar"] == "dayaniklilik"]
bellek = [s for s in oku("bellek.csv") if s["anahtar"] == "dayaniklilik"]
if day:
    fig, (a, b) = plt.subplots(1, 2, figsize=(11, 4))
    a.plot([float(s["saniye"]) / 60 for s in day], [float(s["lag"]) for s in day])
    a.set(xlabel="dakika", ylabel="Kafka LAG", title="Dayanıklılık: LAG")
    toplam = collections.OrderedDict()
    for s in bellek:
        toplam[s["zaman"]] = toplam.get(s["zaman"], 0) + float(s["bellek_mib"])
    b.plot(range(len(toplam)), list(toplam.values()))
    b.set(xlabel="örnek (30 sn)", ylabel="MiB", title="Dayanıklılık: proje belleği")
    kaydet("dayaniklilik.png")
print("grafik: ozet.md ve PNG dosyaları yazıldı")
