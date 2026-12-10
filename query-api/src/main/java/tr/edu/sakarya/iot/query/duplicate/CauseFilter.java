package tr.edu.sakarya.iot.query.duplicate;

/** {@code cause} parametresi: tek bir neden ya da hepsi. */
public enum CauseFilter {
    TEKRAR_GONDERIM(DuplicateCause.TEKRAR_GONDERIM),
    YENIDEN_OKUMA(DuplicateCause.YENIDEN_OKUMA),
    BILINMIYOR(DuplicateCause.BILINMIYOR),
    HEPSI(null);

    private final DuplicateCause cause;

    CauseFilter(DuplicateCause cause) {
        this.cause = cause;
    }

    /** {@code null}: filtre yok. */
    public DuplicateCause cause() {
        return cause;
    }
}
