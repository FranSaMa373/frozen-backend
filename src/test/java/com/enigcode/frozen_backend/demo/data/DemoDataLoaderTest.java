package com.enigcode.frozen_backend.demo.data;

import com.enigcode.frozen_backend.common.service.demo.DemoDataLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;

import javax.sql.DataSource;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.*;

/**
 * S9: the demo dataset loader runs its scripts once, guarded by the demo_data_marker table,
 * and never crashes the application when loading fails.
 */
class DemoDataLoaderTest {

    private static final String SCRIPT_A = "-- script a";
    private static final String SCRIPT_B = "-- script b";

    private DataSource dataSource;
    private Connection connection;
    private Statement statement;
    private PreparedStatement findMarker;
    private PreparedStatement insertMarker;
    private ResultSet markerRows;
    private ResourcePatternResolver resolver;
    private DemoDataLoader loader;

    @BeforeEach
    void setUp() throws Exception {
        dataSource = mock(DataSource.class);
        connection = mock(Connection.class);
        statement = mock(Statement.class);
        findMarker = mock(PreparedStatement.class);
        insertMarker = mock(PreparedStatement.class);
        markerRows = mock(ResultSet.class);
        resolver = mock(ResourcePatternResolver.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(statement);
        when(connection.prepareStatement(startsWith("SELECT"))).thenReturn(findMarker);
        when(connection.prepareStatement(startsWith("INSERT"))).thenReturn(insertMarker);
        when(findMarker.executeQuery()).thenReturn(markerRows);
        // Returned out of order on purpose: the loader must run them sorted by file name
        when(resolver.getResources("classpath:demo/*.sql"))
                .thenReturn(new Resource[] { script("02-b.sql", SCRIPT_B), script("01-a.sql", SCRIPT_A) });

        Constructor<DemoDataLoader> ctor =
                DemoDataLoader.class.getDeclaredConstructor(DataSource.class, ResourcePatternResolver.class);
        ctor.setAccessible(true);
        loader = ctor.newInstance(dataSource, resolver);
    }

    @Test
    void firstRun_executesScriptsInOrderAndWritesMarkerInOneTransaction() throws Exception {
        when(markerRows.next()).thenReturn(false);

        assertThat(loader.loadDemoData()).isEqualTo(DemoDataLoader.Outcome.LOADED);

        InOrder order = inOrder(connection, statement, insertMarker);
        order.verify(connection).setAutoCommit(false);
        order.verify(statement).execute(startsWith("CREATE TABLE IF NOT EXISTS demo_data_marker"));
        order.verify(statement).execute(startsWith("LOCK TABLE demo_data_marker"));
        order.verify(statement).execute(SCRIPT_A);
        order.verify(statement).execute(SCRIPT_B);
        order.verify(insertMarker).setString(1, "demo-production-history-v1");
        order.verify(insertMarker).executeUpdate();
        order.verify(connection).commit();
        order.verify(connection).setAutoCommit(true);
        verify(connection, never()).rollback();
    }

    @Test
    void markerPresent_skipsScriptsAndDoesNotInsertAgain() throws Exception {
        when(markerRows.next()).thenReturn(true);

        assertThat(loader.loadDemoData()).isEqualTo(DemoDataLoader.Outcome.ALREADY_LOADED);

        verify(findMarker).setString(1, "demo-production-history-v1");
        verify(statement, never()).execute(SCRIPT_A);
        verify(statement, never()).execute(SCRIPT_B);
        verify(insertMarker, never()).executeUpdate();
        verify(resolver, never()).getResources(anyString());
        verify(connection).commit();
    }

    @Test
    void scriptFailure_rollsBackWithoutMarkerAndDoesNotThrow() throws Exception {
        when(markerRows.next()).thenReturn(false);
        when(statement.execute(SCRIPT_B)).thenThrow(new SQLException("boom"));

        assertThat(loader.loadDemoData()).isEqualTo(DemoDataLoader.Outcome.FAILED);

        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(insertMarker, never()).executeUpdate();
        verify(connection).setAutoCommit(true);
    }

    @Test
    void noConnection_isLoggedNotThrown() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("db down"));
        assertThatCode(() -> loader.onApplicationReady()).doesNotThrowAnyException();
        assertThat(loader.loadDemoData()).isEqualTo(DemoDataLoader.Outcome.FAILED);
    }

    @Test
    void beanExistsOnlyWhenDemoIsEnabled() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withBean(DataSource.class, () -> mock(DataSource.class))
                .withUserConfiguration(DemoDataLoader.class);

        runner.run(ctx -> assertThat(ctx).doesNotHaveBean(DemoDataLoader.class));
        runner.withPropertyValues("app.demo.enabled=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(DemoDataLoader.class));
        runner.withPropertyValues("app.demo.enabled=true")
                .run(ctx -> assertThat(ctx).hasSingleBean(DemoDataLoader.class));
    }

    private static Resource script(String name, String sql) {
        return new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return name;
            }
        };
    }
}
