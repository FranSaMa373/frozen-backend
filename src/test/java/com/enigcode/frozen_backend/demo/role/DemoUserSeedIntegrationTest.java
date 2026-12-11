package com.enigcode.frozen_backend.demo.role;

import com.enigcode.frozen_backend.common.service.DataLoaderService;
import com.enigcode.frozen_backend.common.service.UserDataLoaderService;
import com.enigcode.frozen_backend.notifications.repository.NotificationRepository;
import com.enigcode.frozen_backend.sectors.repository.SectorRepository;
import com.enigcode.frozen_backend.users.model.Role;
import com.enigcode.frozen_backend.users.model.User;
import com.enigcode.frozen_backend.users.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S8: the seeded `demo` user (roles {DEMO}, password EnigCode123) exists both
 * on a fresh database and on one seeded before the DEMO role existed (the live
 * Neon database), without touching the 10 original users.
 */
@SpringBootTest
@ActiveProfiles("test")
class DemoUserSeedIntegrationTest {

    private static final List<String> ORIGINAL_USERNAMES = List.of("admin", "gerentegeneral", "gerenteplanta",
            "supervisorproduccion", "supervisorcalidad", "supervisoralmacen", "operarioproduccion",
            "operariocalidad", "operarioalmacen", "super");

    @MockitoBean
    private DataLoaderService dataLoaderService;

    @Autowired
    private UserDataLoaderService userDataLoaderService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SectorRepository sectorRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ConfigurableApplicationContext context;

    @AfterEach
    void dropLegacyConstraint() {
        // The H2 database is shared with other cached contexts: never leave the legacy check behind.
        jdbcTemplate.execute("ALTER TABLE \"user_roles\" DROP CONSTRAINT IF EXISTS \"user_roles_role_check\"");
        clean();
    }

    @BeforeEach
    void clean() {
        notificationRepository.deleteAll();
        sectorRepository.deleteAll();
        userRepository.deleteAll();
    }

    private void fireApplicationReady() {
        context.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0], context,
                Duration.ZERO));
    }

    private Map<String, Set<Role>> rolesByUsername() {
        return userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getUsername, User::getRoles));
    }

    private void assertDemoUser() {
        User demo = userRepository.findByUsername("demo").orElseThrow();
        assertThat(demo.getRoles()).isEqualTo(Set.of(Role.DEMO));
        assertThat(demo.getName()).isEqualTo("Usuario Demo");
        assertThat(passwordEncoder.matches("EnigCode123", demo.getPassword())).isTrue();
        assertThat(demo.getIsActive()).isTrue();
    }

    @Test
    void freshDatabaseGetsTheTenOriginalUsersPlusDemo() {
        userDataLoaderService.loadUsers();

        Map<String, Set<Role>> roles = rolesByUsername();
        assertThat(roles.keySet()).containsAll(ORIGINAL_USERNAMES).contains("demo").hasSize(11);
        assertThat(roles.get("admin")).isEqualTo(Set.of(Role.ADMIN));
        assertThat(roles.get("operarioalmacen")).isEqualTo(Set.of(Role.OPERARIO_DE_ALMACEN));
        assertThat(roles.get("super")).hasSize(9).doesNotContain(Role.DEMO);
        assertDemoUser();
    }

    @Test
    void alreadySeededDatabaseGetsDemoUserOnStartup() {
        // A database seeded before DEMO existed: the role column only accepts the 9 old roles.
        jdbcTemplate.execute("ALTER TABLE \"user_roles\" ALTER COLUMN \"role\" SET DATA TYPE VARCHAR(255)");
        jdbcTemplate.execute("ALTER TABLE \"user_roles\" ADD CONSTRAINT \"user_roles_role_check\" CHECK (\"role\" IN ("
                + "'ADMIN','GERENTE_GENERAL','GERENTE_DE_PLANTA','SUPERVISOR_DE_CALIDAD','SUPERVISOR_DE_ALMACEN',"
                + "'SUPERVISOR_DE_PRODUCCION','OPERARIO_DE_CALIDAD','OPERARIO_DE_ALMACEN','OPERARIO_DE_PRODUCCION'))");
        for (String username : ORIGINAL_USERNAMES) {
            userRepository.save(User.builder()
                    .username(username).password(passwordEncoder.encode("EnigCode123")).name(username)
                    .roles(new HashSet<>(Set.of(Role.OPERARIO_DE_ALMACEN)))
                    .creationDate(OffsetDateTime.now())
                    .build());
        }
        Map<String, Set<Role>> before = rolesByUsername();

        fireApplicationReady();
        fireApplicationReady(); // idempotent

        Map<String, Set<Role>> after = rolesByUsername();
        assertThat(after).hasSize(11);
        assertDemoUser();
        after.remove("demo");
        assertThat(after).isEqualTo(before);
    }

    @Test
    void emptyDatabaseIsLeftForTheRegularSeed() {
        fireApplicationReady();
        assertThat(userRepository.count()).isZero();
    }
}
