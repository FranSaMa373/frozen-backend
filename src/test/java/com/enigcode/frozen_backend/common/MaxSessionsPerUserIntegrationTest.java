package com.enigcode.frozen_backend.common;

import com.enigcode.frozen_backend.users.model.Role;
import com.enigcode.frozen_backend.users.model.User;
import com.enigcode.frozen_backend.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.enigcode.frozen_backend.common.service.DataLoaderService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * app.security.max-sessions-per-user feeds maximumSessions (default 1, -1 = unlimited).
 * The demo deploy sets -1 so several people can share one demo account.
 */
class MaxSessionsPerUserIntegrationTest {

    // Roll back the per-test user so it never leaks into the shared H2 database.
    @Transactional
    static abstract class Base {
        static final String PASSWORD = "Passw0rd!";

        // The sample-data loader runs PostgreSQL-only SQL; H2 tests stub it.
        @MockitoBean
        DataLoaderService dataLoaderService;

        @Autowired
        MockMvc mockMvc;
        @Autowired
        UserRepository userRepository;
        @Autowired
        PasswordEncoder passwordEncoder;

        abstract String username();

        @BeforeEach
        void ensureUser() {
            if (userRepository.findByUsername(username()).isEmpty()) {
                userRepository.save(User.builder()
                        .username(username())
                        .password(passwordEncoder.encode(PASSWORD))
                        .name("Session " + username())
                        .email(username() + "@test.com")
                        .roles(Set.of(Role.ADMIN))
                        .enabled(true)
                        .accountNonExpired(true)
                        .accountNonLocked(true)
                        .credentialsNonExpired(true)
                        .creationDate(OffsetDateTime.now())
                        .build());
            }
        }

        MockHttpSession login() throws Exception {
            MockHttpSession session = new MockHttpSession();
            mockMvc.perform(post("/auth/login")
                    .session(session)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"" + username() + "\",\"password\":\"" + PASSWORD + "\"}"))
                    .andExpect(status().isOk());
            return session;
        }

        ResultActions me(MockHttpSession session) throws Exception {
            return mockMvc.perform(get("/auth/me").session(session));
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @DisplayName("Default (property unset): today's behavior is preserved")
    class DefaultLimit extends Base {

        @Override
        String username() {
            return "session_default_user";
        }

        /*
         * Pins the behavior observed before app.security.max-sessions-per-user existed:
         * the custom /auth/login stores the SecurityContext by hand and never invokes the
         * SessionAuthenticationStrategy, so sessions are not registered in the
         * SessionRegistry and maximumSessions(1) does not expire an earlier login.
         * If login is changed to register sessions, update this test to expect 401.
         */
        @Test
        @DisplayName("A second login leaves the first session usable")
        void secondLoginKeepsFirstSession() throws Exception {
            MockHttpSession first = login();
            me(first).andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value(username()));

            MockHttpSession second = login();
            me(second).andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value(username()));

            me(first).andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value(username()));
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @TestPropertySource(properties = "app.security.max-sessions-per-user=-1")
    @DisplayName("max-sessions-per-user=-1: unlimited sessions")
    class Unlimited extends Base {

        @Override
        String username() {
            return "session_unlimited_user";
        }

        @Test
        @DisplayName("Several logins of the same user stay valid at the same time")
        void concurrentSessionsStayValid() throws Exception {
            MockHttpSession first = login();
            MockHttpSession second = login();
            MockHttpSession third = login();

            me(first).andExpect(status().isOk()).andExpect(jsonPath("$.username").value(username()));
            me(second).andExpect(status().isOk()).andExpect(jsonPath("$.username").value(username()));
            me(third).andExpect(status().isOk()).andExpect(jsonPath("$.username").value(username()));
        }
    }
}
