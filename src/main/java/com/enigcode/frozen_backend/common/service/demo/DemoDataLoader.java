package com.enigcode.frozen_backend.common.service.demo;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Carga el historial de producción de la demo pública (classpath:demo/*.sql) una sola vez.
 *
 * <p>Solo existe con {@code app.demo.enabled=true}. Corre con {@link ApplicationReadyEvent}, que
 * Spring Boot publica después de todos los runners: así queda siempre detrás de la siembra base
 * (el CommandLineRunner de {@code FrozenBackendApplication}, sin @Order, por lo que un runner con
 * el mismo orden no garantiza correr después) y funciona también sobre una base ya sembrada. Todo ocurre en una transacción: los scripts y la fila de
 * {@value #MARKER_TABLE} se confirman juntos, así que nunca se carga dos veces ni queda a medias.
 * Si algo falla se registra el error y la aplicación sigue arrancando.</p>
 */
@Component
@ConditionalOnProperty(name = "app.demo.enabled", havingValue = "true")
@Slf4j
public class DemoDataLoader {

    static final String MARKER_TABLE = "demo_data_marker";
    static final String DATASET = "demo-production-history-v1";
    static final String SCRIPTS_PATTERN = "classpath:demo/*.sql";

    static final String CREATE_MARKER_SQL = "CREATE TABLE IF NOT EXISTS " + MARKER_TABLE
            + " (dataset VARCHAR(100) PRIMARY KEY, loaded_at TIMESTAMPTZ NOT NULL DEFAULT now())";
    static final String LOCK_MARKER_SQL = "LOCK TABLE " + MARKER_TABLE + " IN SHARE ROW EXCLUSIVE MODE";
    static final String FIND_MARKER_SQL = "SELECT 1 FROM " + MARKER_TABLE + " WHERE dataset = ?";
    static final String INSERT_MARKER_SQL = "INSERT INTO " + MARKER_TABLE + " (dataset) VALUES (?)";

    /** Resultado de una ejecución, útil para registrar y para los tests. */
    public enum Outcome { LOADED, ALREADY_LOADED, FAILED }

    private final DataSource dataSource;
    private final ResourcePatternResolver resolver;

    @Autowired
    public DemoDataLoader(DataSource dataSource) {
        this(dataSource, new PathMatchingResourcePatternResolver());
    }

    DemoDataLoader(DataSource dataSource, ResourcePatternResolver resolver) {
        this.dataSource = dataSource;
        this.resolver = resolver;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        loadDemoData();
    }

    public Outcome loadDemoData() {
        try (Connection connection = dataSource.getConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                Outcome outcome = loadInTransaction(connection);
                connection.commit();
                return outcome;
            } catch (Exception e) {
                rollbackQuietly(connection);
                log.error("No se pudieron cargar los datos de la demo ({}); la aplicación sigue sin ellos: {}",
                        DATASET, e.getMessage(), e);
                return Outcome.FAILED;
            } finally {
                connection.setAutoCommit(previousAutoCommit);
            }
        } catch (SQLException e) {
            log.error("No se pudo obtener una conexión para cargar los datos de la demo: {}", e.getMessage(), e);
            return Outcome.FAILED;
        }
    }

    private Outcome loadInTransaction(Connection connection) throws SQLException, IOException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(CREATE_MARKER_SQL);
            // Evita que dos instancias carguen el mismo dataset a la vez
            statement.execute(LOCK_MARKER_SQL);
        }

        if (isAlreadyLoaded(connection)) {
            log.info("Datos de la demo ({}) ya cargados, se omite la carga.", DATASET);
            return Outcome.ALREADY_LOADED;
        }

        List<Resource> scripts = findScripts();
        if (scripts.isEmpty()) {
            throw new IllegalStateException("No se encontraron scripts en " + SCRIPTS_PATTERN);
        }

        long start = System.currentTimeMillis();
        for (Resource script : scripts) {
            String sql = new String(script.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
            log.info("Script de demo {} ejecutado.", script.getFilename());
        }

        try (PreparedStatement insert = connection.prepareStatement(INSERT_MARKER_SQL)) {
            insert.setString(1, DATASET);
            insert.executeUpdate();
        }
        log.info("Datos de la demo ({}) cargados en {} ms.", DATASET, System.currentTimeMillis() - start);
        return Outcome.LOADED;
    }

    private boolean isAlreadyLoaded(Connection connection) throws SQLException {
        try (PreparedStatement find = connection.prepareStatement(FIND_MARKER_SQL)) {
            find.setString(1, DATASET);
            try (ResultSet rs = find.executeQuery()) {
                return rs.next();
            }
        }
    }

    private List<Resource> findScripts() throws IOException {
        return Arrays.stream(resolver.getResources(SCRIPTS_PATTERN))
                .filter(Resource::isReadable)
                .sorted(Comparator.comparing(r -> Objects.requireNonNullElse(r.getFilename(), "")))
                .toList();
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException e) {
            log.warn("Rollback de la carga de demo falló: {}", e.getMessage());
        }
    }
}
