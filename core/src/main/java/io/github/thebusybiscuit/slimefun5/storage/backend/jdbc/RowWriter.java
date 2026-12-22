package io.github.thebusybiscuit.slimefun5.storage.backend.jdbc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;

/**
 * Writes rows within a transaction and leaves out alone the ones the database refuses for their values, such as a
 * character its charset lacks.
 *
 * @implNote Databases report that in states of their own. MySQL has the same general one for it as for a full disk, so
 *           whether the values are at fault is found out by storing plain ones.
 */
final class RowWriter {

    private RowWriter() {}

    /**
     * @return The refused rows with the reason, which are not written, while all others are
     *
     * @throws SQLException
     *             When the database does not store anything now
     */
    @Nonnull
    @ParametersAreNonnullByDefault
    static <R> Map<R, SQLException> write(Connection connection, List<R> rows, Action<R> action) throws SQLException {
        Map<R, SQLException> refused = new LinkedHashMap<>();
        write(connection, rows, action, refused);
        return refused;
    }

    private static <R> void write(Connection connection, List<R> rows, Action<R> action, Map<R, SQLException> refused) throws SQLException {
        Savepoint before = connection.setSavepoint();

        try {
            action.write(rows);
        } catch (SQLException x) {
            connection.rollback(before);
            writePlainRow(connection);
            connection.rollback(before);

            if (rows.size() == 1) {
                refused.put(rows.get(0), x);
            } else {
                int half = rows.size() / 2;
                write(connection, rows.subList(0, half), action, refused);
                write(connection, rows.subList(half, rows.size()), action, refused);
            }
        }
    }

    static void writePlainRow(@Nonnull Connection connection) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("INSERT INTO storage_meta(k, v) VALUES(?, ?)")) {
            st.setString(1, "probe." + UUID.randomUUID());
            st.setString(2, "probe");
            st.executeUpdate();
        }
    }

    interface Action<R> {

        void write(@Nonnull List<R> rows) throws SQLException;
    }
}
