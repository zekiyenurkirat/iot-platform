package tr.edu.sakarya.iot.ingestion;

/**
 * "Bu nesildeki bağlantıyı kes ve yeniden bağlan" isteği. Çağıran bağlantıyı kendisi kesmez (özellikle MQTT
 * {@code messageArrived} içinden değil): yalnızca istek bırakır, bağlantıyı ayrı bir iş parçacığı keser.
 */
@FunctionalInterface
public interface ConnectionResetRequester {

    void requestReset(long generation);
}
