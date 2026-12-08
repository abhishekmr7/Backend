package com.bank.customer;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies Swagger UI is served and exports the OpenAPI document to target/openapi.yaml. */
class OpenApiExportIT extends AbstractIntegrationTest {

    @Test
    void servesSwaggerUiAndExportsSpec() throws IOException {
        ResponseEntity<String> ui = rest.getForEntity("/swagger-ui/index.html", String.class);
        assertThat(ui.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<String> redirect = rest.getForEntity("/swagger-ui.html", String.class);
        assertThat(redirect.getStatusCode().is2xxSuccessful() || redirect.getStatusCode().is3xxRedirection()).isTrue();

        ResponseEntity<String> spec = rest.getForEntity("/v3/api-docs.yaml", String.class);
        assertThat(spec.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(spec.getBody()).contains("/api/customers", "/api/auth/login", "/api/customers/me");
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target", "openapi.yaml"), spec.getBody());
    }
}
