package com.enigcode.frozen_backend.demo.role;

import com.enigcode.frozen_backend.sectors.repository.SectorRepository;
import com.enigcode.frozen_backend.notifications.repository.NotificationRepository;
import com.enigcode.frozen_backend.users.model.Role;
import com.enigcode.frozen_backend.users.model.User;
import com.enigcode.frozen_backend.users.repository.UserRepository;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.Set;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Shared fixture for the demo-account protection tests (on and off). */
final class DemoAccountProtectionTestSupport {

    static final String MESSAGE = "Las cuentas de demostración no se pueden modificar.";
    static final String PASSWORD_PAYLOAD = """
            { "password": "NewPassword123", "passwordConfirmacion": "NewPassword123" }
            """;
    static final String ROLES_PAYLOAD = """
            { "roles": ["OPERARIO_DE_CALIDAD"] }
            """;

    private final MockMvc mockMvc;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    User demo;
    User admin;
    User gerenteGeneral;
    User other;

    DemoAccountProtectionTestSupport(MockMvc mockMvc, UserRepository userRepository,
            SectorRepository sectorRepository, NotificationRepository notificationRepository,
            PasswordEncoder passwordEncoder) {
        this.mockMvc = mockMvc;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        notificationRepository.deleteAll();
        sectorRepository.deleteAll();
        userRepository.deleteAll();
        // Seeded accounts (same usernames as UserDataLoaderService) plus a user created later.
        demo = save("demo", Role.DEMO);
        admin = save("admin", Role.ADMIN);
        gerenteGeneral = save("gerentegeneral", Role.GERENTE_GENERAL);
        other = save("otro", Role.OPERARIO_DE_ALMACEN);
    }

    private User save(String username, Role role) {
        return userRepository.save(User.builder()
                .username(username).password(passwordEncoder.encode("EnigCode123")).name(username)
                .email(username + "@test.com")
                .roles(new HashSet<>(Set.of(role)))
                .creationDate(OffsetDateTime.now())
                .build());
    }

    User reload(User u) {
        return userRepository.findById(u.getId()).orElseThrow();
    }

    MockMvc mockMvc() {
        return mockMvc;
    }

    ResultActions toggle(User actor, User target) throws Exception {
        return mockMvc.perform(patch("/users/{id}/toggle-active", target.getId()).with(user(actor)));
    }

    ResultActions changeRoles(User actor, User target) throws Exception {
        return mockMvc.perform(patch("/users/{id}/roles", target.getId()).with(user(actor))
                .contentType(MediaType.APPLICATION_JSON).content(ROLES_PAYLOAD));
    }

    ResultActions changePassword(User actor, User target) throws Exception {
        return mockMvc.perform(patch("/users/{id}/password", target.getId()).with(user(actor))
                .contentType(MediaType.APPLICATION_JSON).content(PASSWORD_PAYLOAD));
    }

    ResultActions createUser(User actor) throws Exception {
        return mockMvc.perform(post("/users").with(user(actor))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "username": "nuevo",
                          "password": "Password123",
                          "name": "Nuevo Usuario",
                          "roles": ["OPERARIO_DE_ALMACEN"],
                          "email": "nuevo@test.com",
                          "phoneNumber": "1234567890"
                        }
                        """));
    }

    boolean passwordStill(User u, String raw) {
        return passwordEncoder.matches(raw, reload(u).getPassword());
    }
}
