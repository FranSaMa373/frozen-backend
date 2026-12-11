package com.enigcode.frozen_backend.common.exceptions_configs.exceptions;

/**
 * Se lanza cuando, con la demo pública activa (app.demo.enabled=true), alguien
 * intenta desactivar, cambiar roles o cambiar la contraseña de una cuenta
 * sembrada de demostración. Se responde con HTTP 403.
 */
public class DemoAccountProtectedException extends RuntimeException {
    public static final String MESSAGE = "Las cuentas de demostración no se pueden modificar.";

    public DemoAccountProtectedException() {
        super(MESSAGE);
    }
}
