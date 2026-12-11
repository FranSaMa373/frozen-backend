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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S8 with app.demo.enabled unset (default false): the seeded accounts are
 * managed exactly as before.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class DemoAccountProtectionDisabledTest {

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
    void seededAccountsAreManagedAsBefore() throws Exception {
        f.toggle(f.demo, f.admin).andExpect(status().isOk());
        f.changeRoles(f.admin, f.gerenteGeneral).andExpect(status().isCreated());
        f.changePassword(f.demo, f.demo).andExpect(status().isCreated());
        assertThat(f.reload(f.admin).getIsActive()).isFalse();
        assertThat(f.reload(f.gerenteGeneral).getRoles()).isEqualTo(Set.of(Role.OPERARIO_DE_CALIDAD));
        assertThat(f.passwordStill(f.demo, "NewPassword123")).isTrue();
    }
}
