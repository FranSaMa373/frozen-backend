package com.enigcode.frozen_backend.users.security;

import com.enigcode.frozen_backend.users.model.Role;
import com.enigcode.frozen_backend.users.model.User;
import com.enigcode.frozen_backend.users.repository.UserRepository;
import com.enigcode.frozen_backend.users.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** S8: DEMO is allowed wherever ADMIN is allowed when deactivating users. */
class UserSecurityDemoTest {

    private UserRepository userRepository;
    private UserSecurity userSecurity;

    private final User demo = user(1L, "demo", Role.DEMO);
    private final User admin = user(2L, "admin", Role.ADMIN);
    private final User otherAdmin = user(3L, "admin2", Role.ADMIN);
    private final User worker = user(4L, "worker", Role.OPERARIO_DE_ALMACEN);
    private final User otherDemo = user(5L, "demo2", Role.DEMO);

    private static User user(Long id, String username, Role role) {
        return User.builder().id(id).username(username).roles(Set.of(role)).build();
    }

    @BeforeEach
    void setup() {
        userRepository = mock(UserRepository.class);
        userSecurity = new UserSecurity(mock(UserService.class), userRepository);
        for (User u : new User[] { demo, admin, otherAdmin, worker, otherDemo }) {
            when(userRepository.findByUsername(u.getUsername())).thenReturn(Optional.of(u));
            when(userRepository.findById(u.getId())).thenReturn(Optional.of(u));
        }
    }

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    private void loginAs(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, "N/A"));
    }

    @Test
    void demoCanDeactivateNonAdminAndAdminButNotItself() {
        loginAs("demo");
        assertThat(userSecurity.canDeactivateUser(worker.getId())).isTrue();
        assertThat(userSecurity.canDeactivateUser(admin.getId())).isTrue();
        assertThat(userSecurity.canDeactivateUser(demo.getId())).isFalse();
    }

    @Test
    void adminCannotDeactivateDemoUser() {
        loginAs("admin");
        assertThat(userSecurity.canDeactivateUser(otherDemo.getId())).isFalse();
    }

    @Test
    void adminRulesUnchanged() {
        loginAs("admin");
        assertThat(userSecurity.canDeactivateUser(otherAdmin.getId())).isFalse();
        assertThat(userSecurity.canDeactivateUser(worker.getId())).isTrue();
        assertThat(userSecurity.canDeactivateUser(admin.getId())).isFalse();
    }
}
