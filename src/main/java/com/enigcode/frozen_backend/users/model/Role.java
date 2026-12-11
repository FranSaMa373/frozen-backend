package com.enigcode.frozen_backend.users.model;

public enum Role {
    /**
     * Rol de demostración: hereda todos los demás roles (ver RoleHierarchy en
     * SecurityConfig) y se trata como titular de cada rol en las reglas que no
     * son expresiones de rol (supervisión de fases, sectores, notificaciones).
     */
    DEMO,

    ADMIN,
    GERENTE_GENERAL,
    GERENTE_DE_PLANTA,

    SUPERVISOR_DE_CALIDAD,
    SUPERVISOR_DE_ALMACEN,
    SUPERVISOR_DE_PRODUCCION,

    OPERARIO_DE_CALIDAD,
    OPERARIO_DE_ALMACEN,
    OPERARIO_DE_PRODUCCION
}
