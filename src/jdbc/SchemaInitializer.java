package jdbc;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Executes idempotent MySQL 8.0 DDL statements on the target schema. */
public final class SchemaInitializer {
    private SchemaInitializer() { }

    public static void ensureSchema(JdbcConnectionManager connectionManager) throws SQLException {
        try (Connection conn = connectionManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS users (
                        user_id VARCHAR(32) PRIMARY KEY,
                        role VARCHAR(16) NOT NULL,
                        name VARCHAR(120) NOT NULL,
                        email VARCHAR(190) NOT NULL UNIQUE,
                        password_hash VARCHAR(255) NOT NULL,
                        created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        CONSTRAINT chk_users_role CHECK (role IN ('CUSTOMER', 'ADMIN'))
                    ) ENGINE=InnoDB
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS cinemas (
                        cinema_id VARCHAR(32) PRIMARY KEY,
                        name VARCHAR(120) NOT NULL,
                        location VARCHAR(120) NOT NULL
                    ) ENGINE=InnoDB
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS screens (
                        screen_id VARCHAR(32) PRIMARY KEY,
                        total_seats INT NOT NULL,
                        seat_layout VARCHAR(20) NOT NULL,
                        CONSTRAINT chk_screens_total_seats CHECK (total_seats > 0)
                    ) ENGINE=InnoDB
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS movies (
                        movie_id VARCHAR(32) PRIMARY KEY,
                        name VARCHAR(160) NOT NULL,
                        genre VARCHAR(80) NOT NULL,
                        language VARCHAR(60) NOT NULL,
                        duration INT NOT NULL,
                        rating DECIMAL(3,1) NOT NULL,
                        CONSTRAINT chk_movies_duration CHECK (duration > 0),
                        CONSTRAINT chk_movies_rating CHECK (rating >= 0.0 AND rating <= 10.0)
                    ) ENGINE=InnoDB
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS shows (
                        show_id VARCHAR(32) PRIMARY KEY,
                        movie_id VARCHAR(32) NOT NULL,
                        cinema_id VARCHAR(32) NOT NULL,
                        screen_id VARCHAR(32) NOT NULL,
                        show_date VARCHAR(20) NOT NULL,
                        show_time VARCHAR(20) NOT NULL,
                        CONSTRAINT fk_shows_movie FOREIGN KEY (movie_id) REFERENCES movies(movie_id) ON UPDATE CASCADE ON DELETE RESTRICT,
                        CONSTRAINT fk_shows_cinema FOREIGN KEY (cinema_id) REFERENCES cinemas(cinema_id) ON UPDATE CASCADE ON DELETE RESTRICT,
                        CONSTRAINT fk_shows_screen FOREIGN KEY (screen_id) REFERENCES screens(screen_id) ON UPDATE CASCADE ON DELETE RESTRICT
                    ) ENGINE=InnoDB
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS bookings (
                        booking_id VARCHAR(64) PRIMARY KEY,
                        customer_id VARCHAR(32) NOT NULL,
                        show_id VARCHAR(32) NOT NULL,
                        total_price DECIMAL(10,2) NOT NULL,
                        booked_at VARCHAR(40) NOT NULL,
                        cancelled BOOLEAN NOT NULL DEFAULT FALSE,
                        CONSTRAINT fk_bookings_customer FOREIGN KEY (customer_id) REFERENCES users(user_id) ON UPDATE CASCADE ON DELETE RESTRICT,
                        CONSTRAINT fk_bookings_show FOREIGN KEY (show_id) REFERENCES shows(show_id) ON UPDATE CASCADE ON DELETE RESTRICT
                    ) ENGINE=InnoDB
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS booking_seats (
                        booking_id VARCHAR(64) NOT NULL,
                        show_id VARCHAR(32) NOT NULL,
                        seat_number VARCHAR(16) NOT NULL,
                        seat_type VARCHAR(20) NOT NULL,
                        price DECIMAL(10,2) NOT NULL,
                        active_flag TINYINT NULL DEFAULT 1,
                        PRIMARY KEY (booking_id, seat_number),
                        UNIQUE KEY uq_active_show_seat (show_id, seat_number, active_flag),
                        CONSTRAINT fk_booking_seats_booking FOREIGN KEY (booking_id) REFERENCES bookings(booking_id) ON DELETE CASCADE,
                        CONSTRAINT fk_booking_seats_show FOREIGN KEY (show_id) REFERENCES shows(show_id) ON UPDATE CASCADE ON DELETE RESTRICT
                    ) ENGINE=InnoDB
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS seat_holds (
                        hold_id VARCHAR(64) NOT NULL,
                        customer_id VARCHAR(32) NOT NULL,
                        show_id VARCHAR(32) NOT NULL,
                        seat_number VARCHAR(16) NOT NULL,
                        seat_type VARCHAR(20) NOT NULL,
                        price DECIMAL(10,2) NOT NULL,
                        created_at VARCHAR(40) NOT NULL,
                        expires_at_ms BIGINT NOT NULL,
                        PRIMARY KEY (hold_id, seat_number),
                        UNIQUE KEY uq_held_show_seat (show_id, seat_number),
                        INDEX idx_seat_holds_expiry (expires_at_ms),
                        CONSTRAINT fk_seat_holds_customer FOREIGN KEY (customer_id) REFERENCES users(user_id) ON UPDATE CASCADE ON DELETE CASCADE,
                        CONSTRAINT fk_seat_holds_show FOREIGN KEY (show_id) REFERENCES shows(show_id) ON UPDATE CASCADE ON DELETE CASCADE
                    ) ENGINE=InnoDB
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS snacks (
                        snack_id VARCHAR(32) PRIMARY KEY,
                        name VARCHAR(120) NOT NULL,
                        category VARCHAR(60) NOT NULL,
                        price DECIMAL(10,2) NOT NULL,
                        available BOOLEAN NOT NULL DEFAULT TRUE,
                        CONSTRAINT chk_snacks_price CHECK (price >= 0)
                    ) ENGINE=InnoDB
                    """);

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS booking_addons (
                        booking_id VARCHAR(64) NOT NULL,
                        snack_id VARCHAR(32) NOT NULL,
                        snack_name VARCHAR(120) NOT NULL,
                        unit_price DECIMAL(10,2) NOT NULL,
                        quantity INT NOT NULL,
                        PRIMARY KEY (booking_id, snack_id),
                        CONSTRAINT chk_booking_addons_qty CHECK (quantity > 0),
                        CONSTRAINT fk_booking_addons_booking FOREIGN KEY (booking_id) REFERENCES bookings(booking_id) ON DELETE CASCADE,
                        CONSTRAINT fk_booking_addons_snack FOREIGN KEY (snack_id) REFERENCES snacks(snack_id) ON UPDATE CASCADE ON DELETE RESTRICT
                    ) ENGINE=InnoDB
                    """);
        }
    }
}
