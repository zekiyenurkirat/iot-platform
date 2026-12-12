package tr.edu.sakarya.iot.query.threshold;

/** Bir güncellemenin sonucu: değişiklikten önceki sınırlar ve güncel satır. Eski değerler yalnızca log içindir. */
public record ThresholdChange(double oldMinValue, double oldMaxValue, Threshold current) {
}
