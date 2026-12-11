package com.enigcode.frozen_backend.common.security;

import com.enigcode.frozen_backend.production_phases.repository.ProductionPhaseRepository;
import com.enigcode.frozen_backend.users.model.Role;
import com.enigcode.frozen_backend.users.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SecurityService {
    private static final String DEMO_AUTHORITY = "ROLE_" + Role.DEMO.name();

    private final ProductionPhaseRepository productionPhaseRepository;

    public boolean isSupervisorOfPhase(Authentication authentication, Long phaseId) {
        // El rol DEMO supervisa todas las fases
        if (isDemo(authentication)) {
            return true;
        }
        User user = (User) authentication.getPrincipal();
        Long userId = user.getId();

        return productionPhaseRepository.existsByIdAndSector_Supervisor_Id(phaseId, userId);
    }

    private static boolean isDemo(Authentication authentication) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return false;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (DEMO_AUTHORITY.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
