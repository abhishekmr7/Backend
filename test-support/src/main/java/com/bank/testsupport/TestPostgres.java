package com.bank.testsupport;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * One PostgreSQL 16 server per test JVM, with one database per service.
 *
 * <p>Uses Testcontainers ({@code postgres:16-alpine}) when a Docker daemon is reachable.
 * When Docker is not available it falls back to an embedded PostgreSQL 16 binary
 * (zonky embedded-postgres) so the integration tests still run against real PostgreSQL.
 * Force a backend with {@code -Dtest.postgres=testcontainers|embedded} or the
 * {@code TEST_POSTGRES} environment variable.
 */
public final class TestPostgres {

    private static final Logger log = LoggerFactory.getLogger(TestPostgres.class);
    private static final Pattern DB_NAME = Pattern.compile("[a-z][a-z0-9_]{0,40}");

    private static Server server;

    private TestPostgres() {
    }

    public record Database(String jdbcUrl, String username, String password) {
    }

    /** Returns connection details for the named database, creating it on first use. */
    public static synchronized Database database(String name) {
        if (!DB_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid database name: " + name);
        }
        Server s = server();
        try (Connection c = DriverManager.getConnection(s.jdbcUrl("postgres"), s.username(), s.password());
             PreparedStatement exists = c.prepareStatement("select 1 from pg_database where datname = ?")) {
            exists.setString(1, name);
            try (ResultSet rs = exists.executeQuery()) {
                if (!rs.next()) {
                    try (Statement st = c.createStatement()) {
                        st.execute("create database " + name);
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not create test database " + name, e);
        }
        return new Database(s.jdbcUrl(name), s.username(), s.password());
    }

    /** Registers spring.datasource.* for the named database. */
    public static void register(DynamicPropertyRegistry registry, String databaseName) {
        Database db = database(databaseName);
        registry.add("spring.datasource.url", db::jdbcUrl);
        registry.add("spring.datasource.username", db::username);
        registry.add("spring.datasource.password", db::password);
    }

    private static Server server() {
        if (server == null) {
            server = start();
        }
        return server;
    }

    private static Server start() {
        String mode = System.getProperty("test.postgres", System.getenv().getOrDefault("TEST_POSTGRES", "auto"))
                .toLowerCase(Locale.ROOT);
        boolean useDocker = switch (mode) {
            case "testcontainers" -> true;
            case "embedded" -> false;
            default -> dockerAvailable();
        };
        return useDocker ? startContainer() : startEmbedded();
    }

    private static boolean dockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    private static Server startContainer() {
        PostgreSQLContainer<?> container = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                .withUsername("postgres")
                .withPassword("postgres")
                .withDatabaseName("postgres");
        container.start();
        log.info("Integration tests use Testcontainers PostgreSQL at {}:{}", container.getHost(), container.getFirstMappedPort());
        String host = container.getHost();
        int port = container.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT);
        return new Server(host, port, container.getUsername(), container.getPassword());
    }

    private static Server startEmbedded() {
        try {
            EmbeddedPostgres pg = EmbeddedPostgres.builder().start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    pg.close();
                } catch (IOException ignored) {
                    // best effort on JVM exit
                }
            }));
            log.warn("Docker is not available: integration tests use embedded PostgreSQL on port {}", pg.getPort());
            return new Server("localhost", pg.getPort(), "postgres", "postgres");
        } catch (IOException e) {
            throw new UncheckedIOException("Could not start embedded PostgreSQL", e);
        }
    }

    private record Server(String host, int port, String username, String password) {
        String jdbcUrl(String database) {
            return "jdbc:postgresql://" + host + ":" + port + "/" + database;
        }
    }
}
