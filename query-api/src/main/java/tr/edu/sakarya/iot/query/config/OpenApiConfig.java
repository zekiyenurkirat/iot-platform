package tr.edu.sakarya.iot.query.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Swagger UI'daki "Authorize" düğmesi: girişten alınan JWT yapıştırılır, sonraki istekler onunla gider. */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI iotOpenApi() {
        return new OpenAPI()
                .info(new Info().title("IoT Sorgulama API").version("v1")
                        .description("Cihazlar, okumalar, alarmlar ve eşikler. Önce POST /api/auth/login ile belirteç alın, "
                                + "sonra Authorize düğmesine yapıştırın."))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
