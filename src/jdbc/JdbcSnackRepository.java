package jdbc;

import model.SnackItem;
import repository.SnackRepository;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** MySQL JDBC persistence for snacks and concessions catalog. */
public class JdbcSnackRepository implements SnackRepository {
    private final JdbcConnectionManager connectionManager;

    public JdbcSnackRepository(JdbcConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    @Override
    public List<SnackItem> loadAll() throws IOException {
        String sql = "SELECT snack_id, name, category, price, available FROM snacks ORDER BY snack_id";
        List<SnackItem> snacks = new ArrayList<>();
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                snacks.add(new SnackItem(
                        rs.getString("snack_id"),
                        rs.getString("name"),
                        rs.getString("category"),
                        rs.getDouble("price"),
                        rs.getBoolean("available")
                ));
            }
            return snacks;
        } catch (SQLException ex) {
            throw new IOException("Failed to load snacks from MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void save(SnackItem snack) throws IOException {
        String sql = "INSERT INTO snacks (snack_id, name, category, price, available) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, snack.getSnackId());
            stmt.setString(2, snack.getName());
            stmt.setString(3, snack.getCategory());
            stmt.setDouble(4, snack.getPrice());
            stmt.setBoolean(5, snack.isAvailable());
            stmt.executeUpdate();
        } catch (SQLException ex) {
            if ("23000".equals(ex.getSQLState())) {
                throw new IOException("Snack ID already exists in MySQL: " + snack.getSnackId(), ex);
            }
            throw new IOException("Failed to save snack to MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean update(SnackItem snack) throws IOException {
        String sql = "UPDATE snacks SET name = ?, category = ?, price = ?, available = ? WHERE snack_id = ?";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, snack.getName());
            stmt.setString(2, snack.getCategory());
            stmt.setDouble(3, snack.getPrice());
            stmt.setBoolean(4, snack.isAvailable());
            stmt.setString(5, snack.getSnackId());
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new IOException("Failed to update snack in MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean delete(String snackId) throws IOException {
        String sql = "DELETE FROM snacks WHERE snack_id = ?";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, snackId);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            if ("23000".equals(ex.getSQLState())) {
                throw new IOException("Cannot delete snack " + snackId + " because existing bookings reference it.", ex);
            }
            throw new IOException("Failed to delete snack from MySQL: " + ex.getMessage(), ex);
        }
    }
}
