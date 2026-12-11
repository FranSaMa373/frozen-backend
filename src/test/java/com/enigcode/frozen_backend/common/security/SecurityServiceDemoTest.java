package com.enigcode.frozen_backend.common.security;

import com.enigcode.frozen_backend.production_phases.repository.ProductionPhaseRepository;
import com.enigcode.frozen_backend.users.model.Role;
import com.enigcode.frozen_backend.users.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** S8: a DEMO user supervises every production phase. */
class SecurityServiceDemoTest {

    private final ProductionPhaseRepository repository = mock(ProductionPhaseRepository.class);
    private final SecurityService securityService = new SecurityService(repository);

    private Authentication authFor(Long id, Role... roles) {
        User user = User.builder().id(id).username("u" + id).password("x").name("U")
                .roles(Set.of(roles)).build();
        return new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
    }

    @Test
    void demoUserIsSupervisorOfAnyPhase() {
        assertTrue(securityService.isSupervisorOfPhase(authFor(99L, Role.DEMO), 5L));
        verifyNoInteractions(repository);
    }

    @Test
    void nonSupervisorWithoutDemoIsStillDenied() {
        when(repository.existsByIdAndSector_Supervisor_Id(5L, 7L)).thenReturn(false);
        assertFalse(securityService.isSupervisorOfPhase(authFor(7L, Role.ADMIN), 5L));
    }
}
