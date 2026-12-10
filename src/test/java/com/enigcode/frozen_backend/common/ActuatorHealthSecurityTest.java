package com.enigcode.frozen_backend.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.enigcode.frozen_backend.common.service.DataLoaderService;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Render probes GET /api/actuator/health without credentials. Under the prod
 * management settings the probe must succeed, expose no details, and every
 * other actuator endpoint must stay closed.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(
        // Later locations win: prod overrides the base management settings.
        locations = { "classpath:actuator-base-defaults.properties", "classpath:application-prod.properties" },
        // Keep the H2 test schema lifecycle instead of prod's ddl-auto=update.
        properties = { "spring.jpa.hibernate.ddl-auto=create-drop" })
class ActuatorHealthSecurityTest {

    // The sample-data loader runs PostgreSQL-only SQL; H2 tests stub it.
    @MockitoBean
    private DataLoaderService dataLoaderService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("GET /actuator/health is public and returns only the status")
    void healthIsPublicWithoutDetails() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    @DisplayName("Only GET is opened on /actuator/health")
    void nonGetHealthStillRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/actuator/health"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Other actuator endpoints still require authentication")
    void otherActuatorEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health/db")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser
    @DisplayName("Under prod settings only health is exposed, even to authenticated users")
    void prodExposesOnlyHealth() throws Exception {
        // Unexposed endpoints fall through to the app's generic error handling
        // (no actuator handler), so assert "not served" rather than a specific code.
        for (String path : new String[] { "/actuator/info", "/actuator/metrics" }) {
            mockMvc.perform(get(path))
                    .andExpect(result -> assertNotEquals(200, result.getResponse().getStatus(),
                            path + " must not be exposed under prod settings"))
                    .andExpect(jsonPath("$.names").doesNotExist());
        }
    }
}
