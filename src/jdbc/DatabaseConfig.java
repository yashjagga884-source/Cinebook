package jdbc;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Properties;

/** Resolves MySQL JDBC settings from config file and environment variables. */
public final class DatabaseConfig {
    public enum StorageMode {
        AUTO, JDBC, CSV
    }

    public static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/cinebook?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    public static final String DEFAULT_USER = "root";

    private final String url;
    private final String user;
    private final String password;
    private final StorageMode storageMode;
    private final String configSource;

    private DatabaseConfig(String url, String user, String password, StorageMode storageMode, String configSource) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.storageMode = storageMode;
        this.configSource = configSource;
    }

    public static DatabaseConfig of(
            String url, String user, String password, StorageMode storageMode, String configSource) {
        return new DatabaseConfig(url, user, password, storageMode, configSource);
    }

    public static DatabaseConfig load() {
        String configPathEnv = System.getenv("CINEBOOK_DB_CONFIG");
        Path configPath = Paths.get(configPathEnv != null && !configPathEnv.isBlank()
                ? configPathEnv.trim()
                : "config/db.properties");

        Properties props = new Properties();
        String source = "defaults";
        if (Files.isRegularFile(configPath)) {
            try (InputStream in = Files.newInputStream(configPath)) {
                props.load(in);
                source = configPath.toAbsolutePath().normalize().toString();
            } catch (IOException ex) {
                source = "defaults (failed to read " + configPath + ": " + ex.getMessage() + ")";
            }
        }

        String url = firstNonBlank(System.getenv("CINEBOOK_DB_URL"), props.getProperty("db.url"), DEFAULT_URL);
        String user = firstNonBlank(System.getenv("CINEBOOK_DB_USER"), props.getProperty("db.user"), DEFAULT_USER);
        String envPassword = System.getenv("CINEBOOK_DB_PASSWORD");
        String propPassword = props.getProperty("db.password");
        String password = envPassword != null ? envPassword : (propPassword != null ? propPassword : "");

        String rawMode = firstNonBlank(System.getenv("CINEBOOK_STORAGE_MODE"), props.getProperty("storage.mode"), "auto");
        StorageMode mode = parseMode(rawMode);
        if (System.getenv("CINEBOOK_DB_URL") != null || System.getenv("CINEBOOK_DB_USER") != null) {
            source = source + " + env";
        }
        return new DatabaseConfig(url, user, password, mode, source);
    }

    private static StorageMode parseMode(String raw) {
        String normalized = raw == null ? "auto" : raw.trim().toLowerCase(Locale.ROOT);
        switch (normalized) {
            case "jdbc": return StorageMode.JDBC;
            case "csv": return StorageMode.CSV;
            default: return StorageMode.AUTO;
        }
    }

    private static String firstNonBlank(String a, String b, String fallback) {
        if (a != null && !a.isBlank()) return a.trim();
        if (b != null && !b.isBlank()) return b.trim();
        return fallback;
    }

    public String getUrl() { return url; }
    public String getUser() { return user; }
    public String getPassword() { return password; }
    public StorageMode getStorageMode() { return storageMode; }
    public String getConfigSource() { return configSource; }

    public String getRedactedSummary() {
        int queryIdx = url.indexOf('?');
        String baseUrl = queryIdx >= 0 ? url.substring(0, queryIdx) : url;
        return baseUrl + " (user=" + user + ", source=" + configSource + ")";
    }
}
