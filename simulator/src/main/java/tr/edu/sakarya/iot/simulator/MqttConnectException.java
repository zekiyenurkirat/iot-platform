package tr.edu.sakarya.iot.simulator;

/** Brokera bağlanılamadığında fırlatılır. */
public class MqttConnectException extends RuntimeException {

    public MqttConnectException(String message, Throwable cause) {
        super(message, cause);
    }
}
