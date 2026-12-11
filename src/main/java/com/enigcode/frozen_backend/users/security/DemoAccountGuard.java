package com.enigcode.frozen_backend.users.security;

import com.enigcode.frozen_backend.common.exceptions_configs.exceptions.DemoAccountProtectedException;
import com.enigcode.frozen_backend.users.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Protege las cuentas sembradas de la demo pública. Con app.demo.enabled=true
 * nadie puede desactivarlas, cambiarles los roles ni la contraseña, para que
 * los visitantes siempre puedan entrar con las credenciales publicadas. Con la
 * propiedad en false (por defecto) no cambia nada.
 */
@Component
public class DemoAccountGuard {

    /** Usuarios creados por UserDataLoaderService (los 10 originales + demo). */
    public static final Set<String> SEEDED_USERNAMES = Set.of(
            "admin", "gerentegeneral", "gerenteplanta",
            "supervisorproduccion", "supervisorcalidad", "supervisoralmacen",
            "operarioproduccion", "operariocalidad", "operarioalmacen",
            "super", "demo");

    private final boolean demoEnabled;

    public DemoAccountGuard(@Value("${app.demo.enabled:false}") boolean demoEnabled) {
        this.demoEnabled = demoEnabled;
    }

    public boolean isProtected(User user) {
        return demoEnabled && user != null && SEEDED_USERNAMES.contains(user.getUsername());
    }

    /** @throws DemoAccountProtectedException si la cuenta está protegida */
    public void assertModifiable(User user) {
        if (isProtected(user)) {
            throw new DemoAccountProtectedException();
        }
    }
}
