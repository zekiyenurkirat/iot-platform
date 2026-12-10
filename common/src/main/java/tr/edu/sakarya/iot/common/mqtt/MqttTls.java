package tr.edu.sakarya.iot.common.mqtt;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Collection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * Brokerın sertifikasını <b>yalnızca</b> projenin CA'sıyla doğrulayan soket fabrikası. Doğrulama kapatılmaz ve "her
 * sertifikaya güven" kısayolu yoktur; sunucu adı denetimi Paho'nun bağlantı seçeneğinde açıktır.
 */
public final class MqttTls {

    private MqttTls() {
    }

    /**
     * @param caFile PEM biçiminde CA sertifikası (scripts/generate-certs.ps1: certs/ca.crt)
     * @throws IllegalArgumentException dosya okunamıyor ya da sertifika içermiyorsa
     */
    public static SSLSocketFactory socketFactory(Path caFile) {
        try (InputStream in = Files.newInputStream(caFile)) {
            Collection<? extends Certificate> certificates = CertificateFactory.getInstance("X.509").generateCertificates(in);
            if (certificates.isEmpty()) {
                throw new IllegalArgumentException("CA dosyasında sertifika yok: " + caFile);
            }
            KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
            trusted.load(null, null);
            int i = 0;
            for (Certificate certificate : certificates) {
                trusted.setCertificateEntry("ca-" + i++, certificate);
            }
            TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trust.init(trusted);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trust.getTrustManagers(), null);
            return context.getSocketFactory();
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalArgumentException("CA dosyası okunamadı: " + caFile + " (" + e.getClass().getSimpleName() + ")", e);
        }
    }
}
