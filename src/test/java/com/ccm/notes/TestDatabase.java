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
 *      If TEST_DB_URL is set but unusable or refused, the tests FAIL instead of being skipped.
 *
 * On first use the "public" schema of that database is wiped. This is only allowed when the database
 * is completely empty, or carries the marker left by an earlier run of these tests.
 */
public final class TestDatabase {

    // Password of the demo account the tests create. Random per run, used only by tests.
    public static final String USERNAME_FOR_LOGIN = "test-demo";
    public static final String PASSWORD_FOR_LOGIN = "pw-" + UUID.randomUUID();

    private static final String MARKER = "mini-notes-throwaway-test-db";

    private static String url;
    private static String user;
    private static String password;
    private static String skipReason;
    private static String failure;
    private static PostgreSQLContainer container;

    static {
        try {
            init();
        } catch (Exception e) {
            String reason = "Could not prepare a test database: " + e.getMessage();
            if (System.getenv("TEST_DB_URL") != null && !System.getenv("TEST_DB_URL").isBlank()) {
                failure = reason; // a database was asked for: fail loudly, do not skip
            } else {
                skipReason = reason;
            }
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
            // Ask the server which database we are really connected to, then check it is disposable.
            requireDisposableName(single(s, "select current_database()"));
            boolean marked = MARKER.equals(single(s, "select obj_description('public'::regnamespace, 'pg_namespace')"));
            String tables = single(s, "select count(*) from pg_tables "
                    + "where schemaname not in ('pg_catalog', 'information_schema')");
            if (!marked && !"0".equals(tables)) {
                throw new IllegalStateException("Refusing to wipe a database that already contains tables "
                        + "and was not created by these tests. Create a new empty database.");
            }
            s.execute("DROP SCHEMA public CASCADE");
            s.execute("CREATE SCHEMA public");
            s.execute("COMMENT ON SCHEMA public IS '" + MARKER + "'");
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
        requireDisposableName(dbName);
    }

    private static void requireDisposableName(String dbName) {
        if (dbName.equals("notes_app") || !(dbName.contains("test") || container != null)) {
            throw new IllegalStateException("Refusing to use database '" + dbName
                    + "' for tests: the name must contain 'test' and must not be notes_app");
        }
    }

    private static String single(Statement s, String sql) throws SQLException {
        try (var rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    public static void failIfMisconfigured() {
        if (failure != null) {
            throw new IllegalStateException(failure);
        }
    }

    public static boolean available() {
        failIfMisconfigured();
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
