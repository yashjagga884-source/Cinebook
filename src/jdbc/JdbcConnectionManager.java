package jdbc;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/** Manages MySQL DriverManager connections and driver verification. */
public final class JdbcConnectionManager {
    private static final String MYSQL_DRIVER = "com.mysql.cj.jdbc.Driver";
    private final DatabaseConfig config;

    public JdbcConnectionManager(DatabaseConfig config) {
        this.config = config;
    }

    public void verifyDriverPresent() throws SQLException {
        try {
            Class.forName(MYSQL_DRIVER);
        } catch (ClassNotFoundException ex) {
            throw new SQLException(
                    "MySQL JDBC driver (" + MYSQL_DRIVER + ") not found on classpath. Include lib\\mysql-connector-j-8.4.0.jar.",
                    ex);
        }
    }

    public Connection getConnection() throws SQLException {
        verifyDriverPresent();
        Properties props = new Properties();
        props.setProperty("user", config.getUser());
        props.setProperty("password", config.getPassword());
        props.setProperty("connectTimeout", "4000");
        props.setProperty("socketTimeout", "15000");
        return DriverManager.getConnection(config.getUrl(), props);
    }

    public DatabaseConfig getConfig() {
        return config;
    }
}
