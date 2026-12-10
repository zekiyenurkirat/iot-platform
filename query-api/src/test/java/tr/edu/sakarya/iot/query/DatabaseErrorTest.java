package tr.edu.sakarya.iot.query;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.jdbc.BadSqlGrammarException;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Yalnızca "veritabanına ulaşılamıyor" hataları 503'tür; programlama hataları 503'e dönüştürülmez. */
class DatabaseErrorTest extends ApiTestBase {

    @Test
    void baglanti_islem_sirasinda_koparsa_503() throws Exception {
        when(devices.findAll()).thenThrow(new DataAccessResourceFailureException("bağlantı koptu (sahte)"));

        mvc.perform(get("/api/devices").header("Authorization", viewer())).andExpect(status().isServiceUnavailable());
    }

    @Test
    void gecici_kaynak_hatasi_503() throws Exception {
        when(devices.findAll()).thenThrow(new TransientDataAccessResourceException("havuz zaman aşımı (sahte)"));

        mvc.perform(get("/api/devices").header("Authorization", viewer())).andExpect(status().isServiceUnavailable());
    }

    @Test
    void sql_hatasi_503_degildir() {
        when(devices.findAll()).thenThrow(new BadSqlGrammarException("sorgu", "SELECT yok", new SQLException("yok", "42703")));

        // MockMvc yakalanmayan hatayı istisna olarak verir (çalışan sunucuda 500)
        assertThrows(ServletException.class, () -> mvc.perform(get("/api/devices").header("Authorization", viewer())));
    }
}
