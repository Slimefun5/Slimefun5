package io.github.thebusybiscuit.slimefun5.storage.backend.jdbc;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

import javax.annotation.Nonnull;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/**
 * {@link ConnectionProvider} for MySQL: a single validated {@link Connection}, no pool. Unlike
 * {@link EmbeddedH2Provider}, a MySQL connection can legitimately drop (network blip, server
 * restart, idle timeout), so {@link #conn()} re-validates and reopens as needed instead of handing
 * out one connection for the whole plugin lifetime.
 *
 * <p>
 * The MySQL driver is not shaded into the jar; it (and its protobuf dependency) is loaded from the
 * classpath if present, else downloaded once into {@code plugins/Slimefun/libraries} by
 * {@link StorageDriverLoader}. We connect through the {@link Driver} instance directly, since
 * {@link java.sql.DriverManager} cannot see a driver loaded by a child classloader.
 */
public class MySqlProvider implements ConnectionProvider {

    private static final String SOCKET_TIMEOUT = "socketTimeout";
    private static final String OPENING_MILLIS = "10000";

    /** Above the 50 seconds MySQL itself waits for a locked row, so a slow database is not taken for a dead one. */
    private static final int ANSWER_MILLIS = 60_000;
    private static final long PAUSE_AFTER_FAILURE = TimeUnit.SECONDS.toNanos(5);

    private final String url;
    private final Properties properties;
    private final Driver driver;
    private Connection connection;
    private SQLException lastFailure;
    private long failedAt;

    public MySqlProvider(@Nonnull String url, @Nonnull String user, @Nonnull String password) {
        this.url = url;
        this.properties = new Properties();
        this.properties.setProperty("user", user);
        this.properties.setProperty("password", password);
        setUnlessConfigured("connectTimeout", OPENING_MILLIS);
        setUnlessConfigured(SOCKET_TIMEOUT, OPENING_MILLIS);
        // Without it a batch is sent row by row
        setUnlessConfigured("rewriteBatchedStatements", "true");
        this.driver = StorageDriverLoader.loadDriver("com.mysql.cj.jdbc.Driver",
                Arrays.asList("com.mysql:mysql-connector-j:8.0.33", "com.google.protobuf:protobuf-java:3.21.9"));
    }

    @Override
    @Nonnull
    public Connection conn() throws SQLException {
        if (connection == null || connection.isClosed() || !connection.isValid(2)) {
            close();
            connection = connect();

            if (connection == null) {
                throw new SQLException("MySQL driver did not accept the URL " + url);
            }

            connection.setAutoCommit(true);
        }

        return connection;
    }

    private void setUnlessConfigured(String property, String value) {
        if (!isConfigured(property)) {
            properties.setProperty(property, value);
        }
    }

    private boolean isConfigured(String property) {
        return url.contains(property + '=');
    }

    /**
     * @implNote Fails at once for a moment after it failed, or at shutdown each player and world would wait for a database
     *           that does not answer.
     */
    private Connection connect() throws SQLException {
        if (lastFailure != null && System.nanoTime() - failedAt < PAUSE_AFTER_FAILURE) {
            throw new SQLException("The database did not answer a moment ago", lastFailure);
        }

        try {
            Connection opened = driver.connect(url, properties);

            if (opened != null && !isConfigured(SOCKET_TIMEOUT)) {
                opened.setNetworkTimeout(Runnable::run, ANSWER_MILLIS);
            }

            lastFailure = null;
            return opened;
        } catch (SQLException x) {
            lastFailure = x;
            failedAt = System.nanoTime();
            throw x;
        }
    }

    @Override
    public void close() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
            }
        } catch (SQLException e) {
            Slimefun.logger().log(Level.WARNING, "Error closing MySQL storage connection", e);
        } finally {
            connection = null;
        }
    }
}
