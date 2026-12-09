package com.ccm.notes;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Provides an ISOLATED PostgreSQL database for tests. Never the notes_app database.
 *
 * Order of preference:
 *   1. TEST_DB_URL / TEST_DB_USERNAME / TEST_DB_PASSWORD environment variables
 *      (an empty throwaway database whose name contains "test").
 *   2. A Testcontainers PostgreSQL container, if Docker is available.
 *   3. Otherwise the database tests are SKIPPED (reported as skipped, never as passed).
 *
 * On first use the "public" schema of that database is wiped, so it must be a throwaway database.
 */
public final class TestDatabase {

    // Password of the demo account the tests create. Random per run, used only by tests.
    public static final String USERNAME_FOR_LOGIN = "test-demo";
    public static final String PASSWORD_FOR_LOGIN = "pw-" + UUID.randomUUID();

    private static String url;
    private static String user;
    private static String password;
    private static String skipReason;
    private static PostgreSQLContainer container;

    static {
        try {
            init();
        } catch (Exception e) {
            skipReason = "Could not prepare a test database: " + e.getMessage();
        }
    }

    private TestDatabase() {
    }

    private static void init() throws SQLException {
        String envUrl = System.getenv("TEST_DB_URL");
        if (envUrl != null && !envUrl.isBlank()) {
            url = envUrl;
            user = System.getenv("TEST_DB_USERNAME");
            password = System.getenv("TEST_DB_PASSWORD");
        } else if (dockerAvailable()) {
            container = new PostgreSQLContainer("postgres:16-alpine");
            container.start();
            Runtime.getRuntime().addShutdownHook(new Thread(container::stop));
            url = container.getJdbcUrl();
            user = container.getUsername();
            password = container.getPassword();
        } else {
            skipReason = "No test database: set TEST_DB_URL (+ TEST_DB_USERNAME, TEST_DB_PASSWORD) "
                    + "or start Docker for Testcontainers";
            return;
        }
        guardAgainstRealDatabase(url);
        try (Connection c = connection(); Statement s = c.createStatement()) {
            s.execute("DROP SCHEMA public CASCADE");
            s.execute("CREATE SCHEMA public");
        }
    }

    private static boolean dockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    // Refuse to ever touch the real notes database.
    private static void guardAgainstRealDatabase(String jdbcUrl) {
        String dbName = jdbcUrl.substring(jdbcUrl.lastIndexOf('/') + 1);
        int q = dbName.indexOf('?');
        if (q >= 0) dbName = dbName.substring(0, q);
        if (dbName.equals("notes_app") || !(dbName.contains("test") || container != null)) {
            throw new IllegalStateException("Refusing to use database '" + dbName
                    + "' for tests: the name must contain 'test' and must not be notes_app");
        }
    }

    public static boolean available() {
        return skipReason == null;
    }

    public static String skipReason() {
        return skipReason;
    }

    public static String url() {
        return url;
    }

    public static String user() {
        return user;
    }

    public static String password() {
        return password;
    }

    public static Connection connection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }
}
