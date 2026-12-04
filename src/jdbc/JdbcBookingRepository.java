package jdbc;

import model.Booking;
import model.BookingAddon;
import model.Seat;
import repository.BookingRepository;
import repository.PersistedAddon;
import repository.PersistedBooking;
import repository.PersistedSeat;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Transactional MySQL JDBC persistence for bookings and occupied seats. */
public class JdbcBookingRepository implements BookingRepository {
    private final JdbcConnectionManager connectionManager;

    public JdbcBookingRepository(JdbcConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    @Override
    public void save(Booking booking) throws IOException {
        String insertBooking = """
                INSERT INTO bookings (booking_id, customer_id, show_id, total_price, booked_at, cancelled)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        String insertSeat = """
                INSERT INTO booking_seats (booking_id, show_id, seat_number, seat_type, price, active_flag)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        String insertAddon = """
                INSERT INTO booking_addons (booking_id, snack_id, snack_name, unit_price, quantity)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (Connection conn = connectionManager.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement bStmt = conn.prepareStatement(insertBooking)) {
                    bStmt.setString(1, booking.getBookingId());
                    bStmt.setString(2, booking.getCustomer().getUserId());
                    bStmt.setString(3, booking.getShow().getShowId());
                    bStmt.setDouble(4, booking.getTotalPrice());
                    bStmt.setString(5, booking.getBookedAt().toString());
                    bStmt.setBoolean(6, booking.isCancelled());
                    bStmt.executeUpdate();
                }

                try (PreparedStatement sStmt = conn.prepareStatement(insertSeat)) {
                    for (Seat seat : booking.getSeats()) {
                        sStmt.setString(1, booking.getBookingId());
                        sStmt.setString(2, booking.getShow().getShowId());
                        sStmt.setString(3, seat.getSeatNumber());
                        sStmt.setString(4, seat.getSeatType().name());
                        sStmt.setDouble(5, seat.getPrice());
                        if (booking.isCancelled()) {
                            sStmt.setNull(6, java.sql.Types.TINYINT);
                        } else {
                            sStmt.setInt(6, 1);
                        }
                        sStmt.addBatch();
                    }
                    sStmt.executeBatch();
                }

                if (!booking.getAddons().isEmpty()) {
                    try (PreparedStatement aStmt = conn.prepareStatement(insertAddon)) {
                        for (BookingAddon addon : booking.getAddons()) {
                            aStmt.setString(1, booking.getBookingId());
                            aStmt.setString(2, addon.getSnackId());
                            aStmt.setString(3, addon.getSnackName());
                            aStmt.setDouble(4, addon.getUnitPrice());
                            aStmt.setInt(5, addon.getQuantity());
                            aStmt.addBatch();
                        }
                        aStmt.executeBatch();
                    }
                }

                conn.commit();
            } catch (SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    ex.addSuppressed(rollbackEx);
                }
                if ("23000".equals(ex.getSQLState())) {
                    throw new IOException("Booking failed database uniqueness check (duplicate booking ID or seat already actively booked).", ex);
                }
                throw new IOException("Failed to save booking to MySQL: " + ex.getMessage(), ex);
            } finally {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw new IOException("Database connection failed while saving booking: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean cancel(String bookingId) throws IOException {
        String updateBooking = "UPDATE bookings SET cancelled = TRUE WHERE booking_id = ? AND cancelled = FALSE";
        String releaseSeats = "UPDATE booking_seats SET active_flag = NULL WHERE booking_id = ?";
        try (Connection conn = connectionManager.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                int updated;
                try (PreparedStatement bStmt = conn.prepareStatement(updateBooking)) {
                    bStmt.setString(1, bookingId);
                    updated = bStmt.executeUpdate();
                }
                if (updated == 0) {
                    conn.rollback();
                    return false;
                }
                try (PreparedStatement sStmt = conn.prepareStatement(releaseSeats)) {
                    sStmt.setString(1, bookingId);
                    sStmt.executeUpdate();
                }
                conn.commit();
                return true;
            } catch (SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    ex.addSuppressed(rollbackEx);
                }
                throw new IOException("Failed to cancel booking in MySQL: " + ex.getMessage(), ex);
            } finally {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw new IOException("Database connection failed while cancelling booking: " + ex.getMessage(), ex);
        }
    }

    @Override
    public PersistedBooking findById(String bookingId) throws IOException {
        List<PersistedBooking> rows = queryBookings(bookingId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public List<PersistedBooking> loadAll() throws IOException {
        return queryBookings(null);
    }

    private List<PersistedBooking> queryBookings(String filterBookingId) throws IOException {
        String baseSql = """
                SELECT b.booking_id, b.customer_id, u.name AS customer_name, u.email AS customer_email,
                       s.movie_id, m.name AS movie_name, s.cinema_id, c.name AS cinema_name,
                       b.show_id, s.show_date, s.show_time, b.total_price, b.booked_at, b.cancelled,
                       bs.seat_number, bs.seat_type, bs.price AS seat_price
                FROM bookings b
                JOIN users u ON b.customer_id = u.user_id
                JOIN shows s ON b.show_id = s.show_id
                JOIN movies m ON s.movie_id = m.movie_id
                JOIN cinemas c ON s.cinema_id = c.cinema_id
                LEFT JOIN booking_seats bs ON b.booking_id = bs.booking_id
                """;
        String sql = (filterBookingId != null
                ? baseSql + " WHERE b.booking_id = ?"
                : baseSql) + " ORDER BY b.booked_at, b.booking_id, bs.seat_number";

        Map<String, BookingAccumulator> grouped = new LinkedHashMap<>();
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            if (filterBookingId != null) {
                stmt.setString(1, filterBookingId);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String id = rs.getString("booking_id");
                    BookingAccumulator acc = grouped.get(id);
                    if (acc == null) {
                        acc = new BookingAccumulator(
                                id,
                                rs.getString("customer_id"),
                                rs.getString("customer_name"),
                                rs.getString("customer_email"),
                                rs.getString("movie_id"),
                                rs.getString("movie_name"),
                                rs.getString("cinema_id"),
                                rs.getString("cinema_name"),
                                rs.getString("show_id"),
                                rs.getString("show_date"),
                                rs.getString("show_time"),
                                rs.getDouble("total_price"),
                                rs.getString("booked_at"),
                                rs.getBoolean("cancelled")
                        );
                        grouped.put(id, acc);
                    }
                    String seatNumber = rs.getString("seat_number");
                    if (seatNumber != null) {
                        acc.seats.add(new PersistedSeat(
                                seatNumber,
                                rs.getString("seat_type"),
                                rs.getDouble("seat_price")
                        ));
                    }
                }
            }
            if (!grouped.isEmpty()) {
                loadAddonsInto(conn, grouped, filterBookingId);
            }
            List<PersistedBooking> result = new ArrayList<>(grouped.size());
            for (BookingAccumulator acc : grouped.values()) {
                result.add(acc.toPersistedBooking());
            }
            return result;
        } catch (SQLException ex) {
            throw new IOException("Failed to query bookings from MySQL: " + ex.getMessage(), ex);
        }
    }

    private void loadAddonsInto(
            Connection conn, Map<String, BookingAccumulator> grouped, String filterBookingId) throws SQLException {
        String addonSql = filterBookingId != null
                ? "SELECT booking_id, snack_id, snack_name, unit_price, quantity FROM booking_addons WHERE booking_id = ? ORDER BY snack_id"
                : "SELECT booking_id, snack_id, snack_name, unit_price, quantity FROM booking_addons ORDER BY booking_id, snack_id";
        try (PreparedStatement stmt = conn.prepareStatement(addonSql)) {
            if (filterBookingId != null) {
                stmt.setString(1, filterBookingId);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    BookingAccumulator acc = grouped.get(rs.getString("booking_id"));
                    if (acc != null) {
                        acc.addons.add(new PersistedAddon(
                                rs.getString("snack_id"),
                                rs.getString("snack_name"),
                                rs.getDouble("unit_price"),
                                rs.getInt("quantity")
                        ));
                    }
                }
            }
        }
    }

    private static final class BookingAccumulator {
        final String bookingId, customerId, customerName, customerEmail, movieId, movieName;
        final String cinemaId, cinemaName, showId, showDate, showTime, bookedAt;
        final double totalPrice;
        final boolean cancelled;
        final List<PersistedSeat> seats = new ArrayList<>();
        final List<PersistedAddon> addons = new ArrayList<>();

        BookingAccumulator(
                String bookingId, String customerId, String customerName, String customerEmail,
                String movieId, String movieName, String cinemaId, String cinemaName,
                String showId, String showDate, String showTime, double totalPrice,
                String bookedAt, boolean cancelled) {
            this.bookingId = bookingId;
            this.customerId = customerId;
            this.customerName = customerName;
            this.customerEmail = customerEmail;
            this.movieId = movieId;
            this.movieName = movieName;
            this.cinemaId = cinemaId;
            this.cinemaName = cinemaName;
            this.showId = showId;
            this.showDate = showDate;
            this.showTime = showTime;
            this.totalPrice = totalPrice;
            this.bookedAt = bookedAt;
            this.cancelled = cancelled;
        }

        PersistedBooking toPersistedBooking() {
            return new PersistedBooking(
                    bookingId, customerId, customerName, customerEmail,
                    movieId, movieName, cinemaId, cinemaName,
                    showId, showDate, showTime, totalPrice, bookedAt, cancelled, seats, addons
            );
        }
    }
}
