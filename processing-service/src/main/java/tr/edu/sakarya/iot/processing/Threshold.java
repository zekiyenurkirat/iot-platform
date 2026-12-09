package tr.edu.sakarya.iot.processing;

/** Bir sensör tipinin izin verilen aralığı (thresholds tablosundaki bir satır). Sınır değerlerin kendisi serbesttir. */
public record Threshold(double min, double max) {
}
