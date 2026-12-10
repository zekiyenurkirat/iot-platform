package tr.edu.sakarya.iot.query;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

/** Tarayıcının ön denetim (preflight) isteği: yalnızca izinli kaynak kabul edilir. */
class CorsTest extends ApiTestBase {

    @Test
    void izinli_kaynak_icin_on_denetim_kabul_edilir() throws Exception {
        mvc.perform(options("/api/readings")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    void baska_kaynak_reddedilir() throws Exception {
        mvc.perform(options("/api/readings")
                        .header("Origin", "http://kotu.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }
}
