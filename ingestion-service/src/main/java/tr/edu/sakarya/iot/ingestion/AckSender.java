package tr.edu.sakarya.iot.ingestion;

/**
 * MQTT onayını (PUBACK) gönderen taraf. {@code generation}, mesajın alındığı bağlantının nesil numarasıdır:
 * gerçek gönderici yalnızca o nesle ait bağlantı nesnesine onay yollar; yeni bağlantıya asla.
 */
@FunctionalInterface
public interface AckSender {

    void ack(long generation, int messageId, int qos);
}
