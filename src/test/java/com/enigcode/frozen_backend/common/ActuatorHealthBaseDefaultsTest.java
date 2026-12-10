package com.enigcode.frozen_backend.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.enigcode.frozen_backend.common.service.DataLoaderService;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /actuator/health is public in every profile, so the base (non-prod)
 * management settings must not hand database or disk details to anonymous callers.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(locations = "classpath:actuator-base-defaults.properties")
class ActuatorHealthBaseDefaultsTest {

    // The sample-data loader runs PostgreSQL-only SQL; H2 tests stub it.
    @MockitoBean
    private DataLoaderService dataLoaderService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("Without the prod profile, anonymous health calls still get only the status")
    void baseHealthHidesDetailsFromAnonymousCallers() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
    }
}
