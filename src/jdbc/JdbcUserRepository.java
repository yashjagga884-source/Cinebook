package jdbc;

import model.Admin;
import model.Customer;
import model.User;
import repository.UserRepository;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** MySQL JDBC persistence for Customer and Admin user accounts. */
public class JdbcUserRepository implements UserRepository {
    private final JdbcConnectionManager connectionManager;

    public JdbcUserRepository(JdbcConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    @Override
    public List<User> loadAll() throws IOException {
        String sql = "SELECT user_id, role, name, email, password_hash FROM users ORDER BY user_id";
        List<User> users = new ArrayList<>();
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                String userId = rs.getString("user_id");
                String role = rs.getString("role");
                String name = rs.getString("name");
                String email = rs.getString("email").toLowerCase(Locale.ROOT);
                String passwordHash = rs.getString("password_hash");
                if ("ADMIN".equalsIgnoreCase(role)) {
                    users.add(new Admin(userId, name, email, passwordHash));
                } else {
                    users.add(new Customer(userId, name, email, passwordHash));
                }
            }
            return users;
        } catch (SQLException ex) {
            throw new IOException("Failed to load users from MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void save(User user) throws IOException {
        String sql = "INSERT INTO users (user_id, role, name, email, password_hash) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, user.getUserId());
            stmt.setString(2, user.getRole());
            stmt.setString(3, user.getName());
            stmt.setString(4, user.getEmail().toLowerCase(Locale.ROOT));
            stmt.setString(5, user.getPassword());
            stmt.executeUpdate();
        } catch (SQLException ex) {
            if ("23000".equals(ex.getSQLState())) {
                throw new IOException("Account ID or email already exists in MySQL.", ex);
            }
            throw new IOException("Failed to save user to MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean upsert(User user) throws IOException {
        String checkSql = "SELECT 1 FROM users WHERE user_id = ? OR email = ?";
        String upsertSql = """
                INSERT INTO users (user_id, role, name, email, password_hash)
                VALUES (?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    role = VALUES(role),
                    name = VALUES(name),
                    password_hash = VALUES(password_hash)
                """;
        try (Connection conn = connectionManager.getConnection()) {
            boolean existed;
            try (PreparedStatement checkStmt = conn.prepareStatement(checkSql)) {
                checkStmt.setString(1, user.getUserId());
                checkStmt.setString(2, user.getEmail().toLowerCase(Locale.ROOT));
                try (ResultSet rs = checkStmt.executeQuery()) {
                    existed = rs.next();
                }
            }
            try (PreparedStatement stmt = conn.prepareStatement(upsertSql)) {
                stmt.setString(1, user.getUserId());
                stmt.setString(2, user.getRole());
                stmt.setString(3, user.getName());
                stmt.setString(4, user.getEmail().toLowerCase(Locale.ROOT));
                stmt.setString(5, user.getPassword());
                stmt.executeUpdate();
            }
            return !existed;
        } catch (SQLException ex) {
            throw new IOException("Failed to upsert user in MySQL: " + ex.getMessage(), ex);
        }
    }
}
