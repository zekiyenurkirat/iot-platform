package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SummaryWriterTest {

    private static RunSummary summary(String firstFailure) {
        return new RunSummary(RunSummary.Outcome.COMPLETED, 42L, "tcp://localhost:1883", 6, 100, 50.0, 0.2, 0.01,
                100, 21, 118, 2, 1, 2.5, firstFailure);
    }

    private static JsonNode read(Path file) throws IOException {
        return JsonMapper.builder().build().readTree(Files.readString(file));
    }

    @Test
    void ozetAlanlariJsonaYazilir(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("ozet.json");

        SummaryWriter.write(file, summary(null));

        JsonNode n = read(file);
        assertEquals("COMPLETED", n.get("outcome").stringValue());
        assertEquals(42, n.get("seed").longValue());
        assertEquals(100, n.get("uniqueSent").longValue());
        assertEquals(21, n.get("duplicateSent").longValue());
        assertEquals(121, n.get("totalSent").longValue());
        assertEquals(118, n.get("acknowledged").longValue());
        assertEquals(2, n.get("failed").longValue());
        assertEquals(1, n.get("unconfirmed").longValue());
        assertEquals(2.5, n.get("durationSeconds").doubleValue());
        assertEquals(48.4, n.get("averageRatePerSecond").doubleValue(), 0.001);
        assertEquals("tcp://localhost:1883", n.get("broker").stringValue());
    }

    @Test
    void ilkHataNedeniYalnizcaVarsaYazilir(@TempDir Path dir) throws IOException {
        SummaryWriter.write(dir.resolve("a.json"), summary(null));
        SummaryWriter.write(dir.resolve("b.json"), summary("IllegalStateException: sahte"));

        assertFalse(read(dir.resolve("a.json")).has("firstFailure"));
        assertEquals("IllegalStateException: sahte", read(dir.resolve("b.json")).get("firstFailure").stringValue());
    }

    @Test
    void varOlanDosyaUzerineYazilirVeGeciciDosyaBirakilmaz(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("ozet.json");
        Files.writeString(file, "eski içerik");

        SummaryWriter.write(file, summary(null));

        assertTrue(Files.readString(file).contains("uniqueSent"));
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(1, files.count(), "geçici dosya kalmamalı");
        }
    }

    @Test
    void olmayanKlasorOlusturulur(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("alt/klasor/ozet.json");

        SummaryWriter.write(file, summary(null));

        assertTrue(Files.exists(file));
    }

    @Test
    void dosyaGizliBilgiIcermez(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("ozet.json");

        SummaryWriter.write(file, summary(null));

        String text = Files.readString(file).toLowerCase();
        assertFalse(text.contains("password") || text.contains("parola") || text.contains("secret"));
    }
}
