package io.github.thebusybiscuit.slimefun5.storage.backend.jdbc;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/** An H2 database that refuses values the way MySQL does, with its general state, and counts what is committed alone. */
public final class PickyDatabase implements ConnectionProvider {

    private final Connection connection;
    private final Predicate<String> isRefused;
    private final AtomicInteger rowsCommittedAlone = new AtomicInteger();
    private volatile boolean down;
    private volatile Runnable nextWrite = () -> {};

    public PickyDatabase(String url, Predicate<String> isRefused) {
        this.connection = new EmbeddedH2Provider(url).conn();
        this.isRefused = isRefused;
    }

    public JdbcStorage playerStorage() {
        return new JdbcStorage("test", new H2Dialect(), this);
    }

    public JdbcBackend blockStorage() {
        return new JdbcBackend(new H2Dialect(), this);
    }

    public int getRowsCommittedAlone() {
        return rowsCommittedAlone.get();
    }

    public void setDown(boolean down) {
        this.down = down;
    }

    /** Runs the action once, when the next row is written. */
    public void beforeNextWrite(Runnable action) {
        nextWrite = action;
    }

    @Override
    public Connection conn() throws SQLException {
        if (down) {
            throw new SQLException("The database does not answer");
        }

        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { Connection.class }, (proxy, method, arguments) -> {
            Object result = call(() -> method.invoke(connection, arguments));
            return result instanceof PreparedStatement ? watch((PreparedStatement) result) : result;
        });
    }

    private PreparedStatement watch(PreparedStatement statement) {
        boolean[] refused = { false };

        return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { PreparedStatement.class }, (proxy, method, arguments) -> {
            if (method.getName().equals("setString")) {
                refused[0] |= isRefused.test((String) arguments[1]);
            } else if (method.getName().equals("executeUpdate") || method.getName().equals("executeBatch")) {
                Runnable action = nextWrite;
                nextWrite = () -> {};
                action.run();

                if (refused[0]) {
                    throw new SQLException("Incorrect string value for column 'name' at row 1", "HY000", 1366);
                } else if (connection.getAutoCommit()) {
                    rowsCommittedAlone.incrementAndGet();
                }
            }

            return call(() -> method.invoke(statement, arguments));
        });
    }

    private static Object call(Callable<Object> action) throws Throwable {
        try {
            return action.call();
        } catch (InvocationTargetException x) {
            throw x.getCause();
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException x) {
            throw new IllegalStateException(x);
        }
    }
}
