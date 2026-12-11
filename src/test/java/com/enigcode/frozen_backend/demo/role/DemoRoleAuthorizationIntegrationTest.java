package com.enigcode.frozen_backend.demo.role;

import com.enigcode.frozen_backend.analytics.service.AnalyticsService;
import com.enigcode.frozen_backend.common.service.DataLoaderService;
import com.enigcode.frozen_backend.movements.service.MovementService;
import com.enigcode.frozen_backend.production_orders.Service.ProductionOrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S8: a DEMO user passes every role check of the method security
 * (@PreAuthorize hasRole) through the RoleHierarchy, while the other roles keep
 * their original permissions. Services behind the endpoints are mocked: only
 * the authorization decision is under test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class DemoRoleAuthorizationIntegrationTest {

    // The sample-data loader runs PostgreSQL-only SQL; H2 tests stub it.
    @MockitoBean
    private DataLoaderService dataLoaderService;
    @MockitoBean
    private AnalyticsService analyticsService;
    @MockitoBean
    private ProductionOrderService productionOrderService;
    @MockitoBean
    private MovementService movementService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(username = "demo", roles = "DEMO")
    @DisplayName("DEMO reaches a GERENTE_GENERAL-only endpoint (analytics dashboard)")
    void demoReachesGerenteGeneralEndpoint() throws Exception {
        mockMvc.perform(get("/analytics/monthly-production")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "demo", roles = "DEMO")
    @DisplayName("DEMO reaches an ADMIN-only endpoint (users list)")
    void demoReachesAdminEndpoint() throws Exception {
        mockMvc.perform(get("/users")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "demo", roles = "DEMO")
    @DisplayName("DEMO reaches a GERENTE_DE_PLANTA-only endpoint (approve order)")
    void demoReachesGerenteDePlantaEndpoint() throws Exception {
        mockMvc.perform(patch("/production-orders/{id}/approve", 1L)).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "demo", roles = "DEMO")
    @DisplayName("DEMO reaches an OPERARIO_DE_ALMACEN-only endpoint (complete movement)")
    void demoReachesOperarioDeAlmacenEndpoint() throws Exception {
        mockMvc.perform(patch("/movements/{id}/complete", 1L)).andExpect(status().isOk());
    }

    // ---- preserve: the original roles keep their original permissions ----

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("ADMIN is still denied on the GERENTE_GENERAL-only analytics dashboard")
    void adminStillDeniedOnAnalytics() throws Exception {
        mockMvc.perform(get("/analytics/monthly-production")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "gerentegeneral", roles = "GERENTE_GENERAL")
    @DisplayName("GERENTE_GENERAL is still denied on the ADMIN-only users list")
    void gerenteGeneralStillDeniedOnUsers() throws Exception {
        mockMvc.perform(get("/users")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "operarioalmacen", roles = "OPERARIO_DE_ALMACEN")
    @DisplayName("OPERARIO_DE_ALMACEN is still denied on the GERENTE_DE_PLANTA-only approve")
    void operarioStillDeniedOnApprove() throws Exception {
        mockMvc.perform(patch("/production-orders/{id}/approve", 1L)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "gerentegeneral", roles = "GERENTE_GENERAL")
    @DisplayName("GERENTE_GENERAL still reaches its own analytics dashboard")
    void gerenteGeneralStillReachesAnalytics() throws Exception {
        mockMvc.perform(get("/analytics/monthly-production")).andExpect(status().isOk());
    }
}
