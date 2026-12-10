package tr.edu.sakarya.iot.query;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** SWAGGER_ENABLED=false ile hem arayüz hem API tanımı kapanır. */
@TestPropertySource(properties = "SWAGGER_ENABLED=false")
class SwaggerDisabledTest extends ApiTestBase {

    @Test
    void swagger_ve_api_tanimi_404() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isNotFound());
    }
}
