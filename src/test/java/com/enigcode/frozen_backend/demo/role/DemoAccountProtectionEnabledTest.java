package com.enigcode.frozen_backend.demo.role;

import com.enigcode.frozen_backend.common.service.DataLoaderService;
import com.enigcode.frozen_backend.notifications.repository.NotificationRepository;
import com.enigcode.frozen_backend.sectors.repository.SectorRepository;
import com.enigcode.frozen_backend.users.model.Role;
import com.enigcode.frozen_backend.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

import static com.enigcode.frozen_backend.demo.role.DemoAccountProtectionTestSupport.MESSAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S8 with app.demo.enabled=true: the seeded accounts of the public demo cannot
 * be deactivated, re-roled or have their password changed by anyone; other
 * users are still managed normally.
 */
@SpringBootTest(properties = "app.demo.enabled=true")
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class DemoAccountProtectionEnabledTest {

    @MockitoBean
    private DataLoaderService dataLoaderService;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SectorRepository sectorRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private DemoAccountProtectionTestSupport f;

    @BeforeEach
    void setup() {
        f = new DemoAccountProtectionTestSupport(mockMvc, userRepository, sectorRepository,
                notificationRepository, passwordEncoder);
    }

    @Test
    void seededAccountCannotBeDeactivated() throws Exception {
        f.toggle(f.demo, f.admin)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MESSAGE));
        assertThat(f.reload(f.admin).getIsActive()).isTrue();
        assertThat(f.reload(f.admin).isEnabled()).isTrue();
    }

    @Test
    void seededAccountRolesCannotBeChanged() throws Exception {
        f.changeRoles(f.admin, f.gerenteGeneral)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MESSAGE));
        f.changeRoles(f.demo, f.demo)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MESSAGE));
        assertThat(f.reload(f.gerenteGeneral).getRoles()).isEqualTo(Set.of(Role.GERENTE_GENERAL));
        assertThat(f.reload(f.demo).getRoles()).isEqualTo(Set.of(Role.DEMO));
    }

    @Test
    void seededAccountPasswordCannotBeChangedBySelfOrOthers() throws Exception {
        f.changePassword(f.demo, f.demo)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MESSAGE));
        f.changePassword(f.admin, f.gerenteGeneral)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MESSAGE));
        assertThat(f.passwordStill(f.demo, "EnigCode123")).isTrue();
        assertThat(f.passwordStill(f.gerenteGeneral, "EnigCode123")).isTrue();
    }

    @Test
    void seededAccountProfileCannotBeEdited() throws Exception {
        String before = f.reload(f.admin).getName();
        f.mockMvc().perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/users/{id}", f.admin.getId())
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(f.demo))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Zed Zed\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MESSAGE));
        assertThat(f.reload(f.admin).getName()).isEqualTo(before);
    }

    @Test
    void otherUsersAreStillManaged() throws Exception {
        f.createUser(f.demo).andExpect(status().isCreated());
        f.changeRoles(f.demo, f.other).andExpect(status().isCreated());
        f.changePassword(f.admin, f.other).andExpect(status().isCreated());
        f.toggle(f.demo, f.other).andExpect(status().isOk());
        assertThat(f.reload(f.other).getRoles()).isEqualTo(Set.of(Role.OPERARIO_DE_CALIDAD));
        assertThat(f.passwordStill(f.other, "NewPassword123")).isTrue();
        assertThat(f.reload(f.other).getIsActive()).isFalse();
    }
}
