package com.enigcode.frozen_backend.demo.role;

import com.enigcode.frozen_backend.common.exceptions_configs.exceptions.BadRequestException;
import com.enigcode.frozen_backend.common.service.DataLoaderService;
import com.enigcode.frozen_backend.notifications.model.Notification;
import com.enigcode.frozen_backend.notifications.model.NotificationType;
import com.enigcode.frozen_backend.notifications.repository.NotificationRepository;
import com.enigcode.frozen_backend.sectors.DTO.SectorCreateDTO;
import com.enigcode.frozen_backend.sectors.model.SectorType;
import com.enigcode.frozen_backend.sectors.repository.SectorRepository;
import com.enigcode.frozen_backend.sectors.service.SectorService;
import com.enigcode.frozen_backend.users.model.Role;
import com.enigcode.frozen_backend.users.model.User;
import com.enigcode.frozen_backend.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * S8: checks that are not role expressions treat a DEMO user as the holder of
 * every role: role-targeted notifications and sector supervisor validation.
 */
@SpringBootTest
@Transactional
@ActiveProfiles("test")
class DemoRoleNonRoleChecksIntegrationTest {

    @MockitoBean
    private DataLoaderService dataLoaderService;

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SectorRepository sectorRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private SectorService sectorService;

    private User demo;
    private User admin;
    private User plantManager;
    private User qualityOperator;

    @BeforeEach
    void setup() {
        notificationRepository.deleteAll();
        sectorRepository.deleteAll();
        userRepository.deleteAll();
        demo = save("demo_t", Role.DEMO);
        admin = save("admin_t", Role.ADMIN);
        plantManager = save("planta_t", Role.GERENTE_DE_PLANTA);
        qualityOperator = save("opcal_t", Role.OPERARIO_DE_CALIDAD);
    }

    private User save(String username, Role role) {
        return userRepository.save(User.builder()
                .username(username).password("x").name(username)
                .email(username + "@test.com")
                .roles(new HashSet<>(Set.of(role)))
                .creationDate(OffsetDateTime.now())
                .build());
    }

    @Test
    void demoUserReceivesEveryRoleTargetedNotification() {
        for (Role role : Role.values()) {
            List<Long> ids = userRepository.findUserIdsByRole(role);
            assertThat(ids).as("targets of %s", role).contains(demo.getId()).doesNotHaveDuplicates();
        }
        assertThat(userRepository.findUserIdsByRoleName("OPERARIO_DE_CALIDAD")).contains(demo.getId());
    }

    @Test
    void roleTargetingStillExcludesOtherRoles() {
        assertThat(userRepository.findUserIdsByRole(Role.OPERARIO_DE_CALIDAD))
                .containsExactlyInAnyOrder(qualityOperator.getId(), demo.getId());
        assertThat(userRepository.findUserIdsByRole(Role.GERENTE_DE_PLANTA))
                .doesNotContain(admin.getId(), qualityOperator.getId());
    }

    @Test
    void demoUserGetsPlantManagerReminders() {
        for (User u : List.of(demo, plantManager, admin)) {
            notificationRepository.save(Notification.builder()
                    .userId(u.getId())
                    .type(NotificationType.PRODUCTION_ORDER_PENDING)
                    .message("pendiente")
                    .createdAt(OffsetDateTime.now().minusDays(2))
                    .build());
        }
        assertThat(notificationRepository.findUnreadNotificationsForPlantManagers(OffsetDateTime.now()))
                .extracting(Notification::getUserId)
                .containsExactlyInAnyOrder(demo.getId(), plantManager.getId());
        assertThat(notificationRepository.findUserIdsWithUnreadNotifications(NotificationType.PRODUCTION_ORDER_PENDING))
                .containsExactlyInAnyOrder(demo.getId(), plantManager.getId());
    }

    @Test
    void demoUserCanSuperviseAnySectorType() {
        for (SectorType type : List.of(SectorType.ALMACEN, SectorType.CALIDAD)) {
            assertThat(sectorService.createSector(SectorCreateDTO.builder()
                    .name("Sector " + type).supervisorId(demo.getId()).type(type).build()))
                    .isNotNull();
        }
    }

    @Test
    void nonSupervisorRoleStillRejectedAsSectorSupervisor() {
        assertThatThrownBy(() -> sectorService.createSector(SectorCreateDTO.builder()
                .name("Sector X").supervisorId(admin.getId()).type(SectorType.CALIDAD).build()))
                .isInstanceOf(BadRequestException.class);
    }
}
