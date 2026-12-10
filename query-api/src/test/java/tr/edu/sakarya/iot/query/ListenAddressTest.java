package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Gerçek web sunucusu açılır: API varsayılan olarak yalnızca 127.0.0.1'de dinlemeli, bilgisayarın ağ adresinden
 * bağlanılamamalı (U9'a kadar trafik şifresiz).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "DB_PORT=1",
        "server.ssl.enabled=false",
        "spring.datasource.password=yalnizca-test",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
class ListenAddressTest {

    @LocalServerPort
    private int port;

    @Test
    void geri_dongu_adresinden_baglanilir() throws IOException {
        assertTrue(connects(InetAddress.getByName("127.0.0.1")));
    }

    @Test
    void ag_adresinden_baglanilamaz() throws IOException {
        List<InetAddress> addresses = networkAddresses();
        assumeFalse(addresses.isEmpty(), "Ağ arayüzü yok: ağdan erişim sınanamadı");

        for (InetAddress address : addresses) {
            assertFalse(connects(address), "API ağ adresinden erişilebilir durumda: " + address.getHostAddress());
        }
    }

    private boolean connects(InetAddress address) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(address, port), 2000);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static List<InetAddress> networkAddresses() throws SocketException {
        List<InetAddress> result = new ArrayList<>();
        for (NetworkInterface network : NetworkInterface.networkInterfaces().toList()) {
            if (network.isUp() && !network.isLoopback()) {
                network.inetAddresses().filter(a -> a instanceof Inet4Address).forEach(result::add);
            }
        }
        return result;
    }
}
