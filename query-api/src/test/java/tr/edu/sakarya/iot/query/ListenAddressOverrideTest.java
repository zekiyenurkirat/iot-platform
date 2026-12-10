package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.test.context.TestPropertySource;

/** SERVER_ADDRESS verilirse dinleme adresi değişir (ör. U11'de konteyner içinde 0.0.0.0). Sunucu açılmaz. */
@TestPropertySource(properties = "SERVER_ADDRESS=0.0.0.0")
class ListenAddressOverrideTest extends ApiTestBase {

    @Autowired
    private ServerProperties server;

    @Test
    void server_address_ortam_degiskeni_dinleme_adresini_degistirir() {
        assertEquals("0.0.0.0", server.getAddress().getHostAddress());
    }
}
