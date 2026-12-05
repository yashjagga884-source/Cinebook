package jdbc;

import model.SeatHold;
import repository.PersistedSeat;
import repository.SeatHoldRepository;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** MySQL JDBC persistence for temporary seat holds with active-seat uniqueness. */
public class JdbcSeatHoldRepository implements SeatHoldRepository {
    private final JdbcConnectionManager connectionManager;

    public JdbcSeatHoldRepository(JdbcConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    @Override
    public void saveHold(SeatHold hold) throws IOException {
        String purgeSql = "DELETE FROM seat_holds WHERE expires_at_ms <= ?";
        String checkBookedSql = """
                SELECT 1 FROM booking_seats
                WHERE show_id = ? AND seat_number = ? AND active_flag = 1
                LIMIT 1
                """;
        String insertSql = """
                INSERT INTO seat_holds (hold_id, customer_id, show_id, seat_number, seat_type, price, created_at, expires_at_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        long now = System.currentTimeMillis();
        try (Connection conn = connectionManager.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement purgeStmt = conn.prepareStatement(purgeSql)) {
                    purgeStmt.setLong(1, now);
                    purgeStmt.executeUpdate();
                }

                try (PreparedStatement checkStmt = conn.prepareStatement(checkBookedSql)) {
                    for (PersistedSeat seat : hold.getSeats()) {
                        checkStmt.setString(1, hold.getShowId());
                        checkStmt.setString(2, seat.seatNumber);
                        try (ResultSet rs = checkStmt.executeQuery()) {
                            if (rs.next()) {
                                throw new SQLException(
                                        "Seat " + seat.seatNumber + " is already booked.",
                                        "23000"
                                );
                            }
                        }
                    }
                }

                try (PreparedStatement insertStmt = conn.prepareStatement(insertSql)) {
                    for (PersistedSeat seat : hold.getSeats()) {
                        insertStmt.setString(1, hold.getHoldId());
                        insertStmt.setString(2, hold.getCustomerId());
                        insertStmt.setString(3, hold.getShowId());
                        insertStmt.setString(4, seat.seatNumber);
                        insertStmt.setString(5, seat.seatType);
                        insertStmt.setDouble(6, seat.price);
                        insertStmt.setString(7, hold.getCreatedAt().toString());
                        insertStmt.setLong(8, hold.getExpiresAtEpochMs());
                        insertStmt.addBatch();
                    }
                    insertStmt.executeBatch();
                }

                conn.commit();
            } catch (SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    ex.addSuppressed(rollbackEx);
                }
                if ("23000".equals(ex.getSQLState())) {
                    throw new IOException("Selected seat(s) are already booked or held: " + ex.getMessage(), ex);
                }
                throw new IOException("Failed to save seat hold to MySQL: " + ex.getMessage(), ex);
            } finally {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw new IOException("Database connection failed while saving seat hold: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean deleteHold(String holdId) throws IOException {
        String sql = "DELETE FROM seat_holds WHERE hold_id = ?";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, holdId);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new IOException("Failed to delete seat hold from MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public int deleteExpiredHolds(long nowEpochMs) throws IOException {
        String countSql = "SELECT COUNT(DISTINCT hold_id) AS hold_count FROM seat_holds WHERE expires_at_ms <= ?";
        String deleteSql = "DELETE FROM seat_holds WHERE expires_at_ms <= ?";
        try (Connection conn = connectionManager.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                int holdCount = 0;
                try (PreparedStatement countStmt = conn.prepareStatement(countSql)) {
                    countStmt.setLong(1, nowEpochMs);
                    try (ResultSet rs = countStmt.executeQuery()) {
                        if (rs.next()) {
                            holdCount = rs.getInt("hold_count");
                        }
                    }
                }
                if (holdCount > 0) {
                    try (PreparedStatement delStmt = conn.prepareStatement(deleteSql)) {
                        delStmt.setLong(1, nowEpochMs);
                        delStmt.executeUpdate();
                    }
                }
                conn.commit();
                return holdCount;
            } catch (SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    ex.addSuppressed(rollbackEx);
                }
                throw new IOException("Failed to purge expired seat holds in MySQL: " + ex.getMessage(), ex);
            } finally {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw new IOException("Database connection failed while purging expired seat holds: " + ex.getMessage(), ex);
        }
    }

    @Override
    public List<SeatHold> loadActiveHolds(long nowEpochMs) throws IOException {
        deleteExpiredHolds(nowEpochMs);
        return queryHolds(null);
    }

    @Override
    public SeatHold findById(String holdId) throws IOException {
        List<SeatHold> rows = queryHolds(holdId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private List<SeatHold> queryHolds(String filterHoldId) throws IOException {
        String baseSql = """
                SELECT sh.hold_id, sh.customer_id, u.name AS customer_name, u.email AS customer_email,
                       sh.show_id, sh.seat_number, sh.seat_type, sh.price, sh.created_at, sh.expires_at_ms
                FROM seat_holds sh
                JOIN users u ON sh.customer_id = u.user_id
                """;
        String sql = (filterHoldId != null
                ? baseSql + " WHERE sh.hold_id = ?"
                : baseSql) + " ORDER BY sh.created_at, sh.hold_id, sh.seat_number";

        Map<String, HoldAccumulator> grouped = new LinkedHashMap<>();
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            if (filterHoldId != null) {
                stmt.setString(1, filterHoldId);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String holdId = rs.getString("hold_id");
                    HoldAccumulator acc = grouped.get(holdId);
                    if (acc == null) {
                        acc = new HoldAccumulator(
                                holdId,
                                rs.getString("customer_id"),
                                rs.getString("customer_name"),
                                rs.getString("customer_email"),
                                rs.getString("show_id"),
                                Instant.parse(rs.getString("created_at")),
                                rs.getLong("expires_at_ms")
                        );
                        grouped.put(holdId, acc);
                    }
                    acc.seats.add(new PersistedSeat(
                            rs.getString("seat_number"),
                            rs.getString("seat_type"),
                            rs.getDouble("price")
                    ));
                }
            }
            List<SeatHold> result = new ArrayList<>(grouped.size());
            for (HoldAccumulator acc : grouped.values()) {
                result.add(acc.toSeatHold());
            }
            return result;
        } catch (SQLException ex) {
            throw new IOException("Failed to query seat holds from MySQL: " + ex.getMessage(), ex);
        }
    }

    private static final class HoldAccumulator {
        final String holdId, customerId, customerName, customerEmail, showId;
        final Instant createdAt;
        final long expiresAtEpochMs;
        final List<PersistedSeat> seats = new ArrayList<>();

        HoldAccumulator(
                String holdId, String customerId, String customerName, String customerEmail,
                String showId, Instant createdAt, long expiresAtEpochMs) {
            this.holdId = holdId;
            this.customerId = customerId;
            this.customerName = customerName;
            this.customerEmail = customerEmail;
            this.showId = showId;
            this.createdAt = createdAt;
            this.expiresAtEpochMs = expiresAtEpochMs;
        }

        SeatHold toSeatHold() {
            return new SeatHold(
                    holdId, customerId, customerName, customerEmail,
                    showId, seats, createdAt, expiresAtEpochMs
            );
        }
    }
}
