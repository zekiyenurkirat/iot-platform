package tr.edu.sakarya.iot.simulator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Özeti JSON dosyasına yazar (U7'de veritabanı sayılarıyla karşılaştırmak için).
 * Alanlar açıkça sıralanır; parola veya başka gizli bilgi içermez. Önce geçici dosyaya yazılıp taşınır,
 * böylece okuyan taraf yarım dosya görmez.
 */
final class SummaryWriter {

    private static final JsonMapper MAPPER = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private SummaryWriter() {
    }

    static void write(Path file, RunSummary s) throws IOException {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("outcome", s.outcome().name());
        node.put("seed", s.seed());
        node.put("broker", s.broker());
        node.put("devices", s.devices());
        node.put("requestedUniqueMessages", s.requestedUniqueMessages());
        node.put("rate", s.rate());
        node.put("duplicateRate", s.duplicateRate());
        node.put("anomalyRate", s.anomalyRate());
        node.put("uniqueSent", s.uniqueSent());
        node.put("duplicateSent", s.duplicateSent());
        node.put("totalSent", s.totalSent());
        node.put("acknowledged", s.acknowledged());
        node.put("failed", s.failed());
        node.put("unconfirmed", s.unconfirmed());
        node.put("durationSeconds", s.durationSeconds());
        node.put("averageRatePerSecond", s.averageRatePerSecond());
        if (s.firstFailure() != null) {
            node.put("firstFailure", s.firstFailure());
        }

        String json;
        try {
            json = MAPPER.writeValueAsString(node);
        } catch (JacksonException e) {
            throw new IOException("Özet JSON'a çevrilemedi", e);
        }

        Path absolute = file.toAbsolutePath();
        Path directory = absolute.getParent();
        if (directory != null) {
            Files.createDirectories(directory);
        }
        Path temp = Files.createTempFile(directory, "simulator-summary-", ".tmp");
        try {
            Files.writeString(temp, json + System.lineSeparator(), StandardCharsets.UTF_8);
            Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
