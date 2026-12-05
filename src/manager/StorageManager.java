package manager;

import jdbc.DatabaseConfig;
import jdbc.JdbcBookingRepository;
import jdbc.JdbcCatalogRepository;
import jdbc.JdbcConnectionManager;
import jdbc.JdbcSeatHoldRepository;
import jdbc.JdbcSnackRepository;
import jdbc.JdbcUserRepository;
import jdbc.SchemaInitializer;
import repository.BookingRepository;
import repository.CatalogRepository;
import repository.SeatHoldRepository;
import repository.SnackRepository;
import repository.UserRepository;
import util.FileBookingRepository;
import util.FileCatalogRepository;
import util.FileCustomerRepository;
import util.FileSeatHoldRepository;
import util.FileSnackRepository;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;

/** Coordinates primary MySQL JDBC persistence with automatic CSV fallback. */
public final class StorageManager {
    private final Path dataDir;
    private final Path bookingsCsvPath;
    private final Path customersCsvPath;
    private final DatabaseConfig dbConfig;
    private final boolean usingJdbc;
    private final String fallbackReason;
    private final UserRepository userRepository;
    private final CatalogRepository catalogRepository;
    private final BookingRepository bookingRepository;
    private final SeatHoldRepository seatHoldRepository;
    private final SnackRepository snackRepository;

    private StorageManager(
            Path dataDir,
            Path bookingsCsvPath,
            Path customersCsvPath,
            DatabaseConfig dbConfig,
            boolean usingJdbc,
            String fallbackReason,
            UserRepository userRepository,
            CatalogRepository catalogRepository,
            BookingRepository bookingRepository,
            SeatHoldRepository seatHoldRepository,
            SnackRepository snackRepository) {
        this.dataDir = dataDir;
        this.bookingsCsvPath = bookingsCsvPath;
        this.customersCsvPath = customersCsvPath;
        this.dbConfig = dbConfig;
        this.usingJdbc = usingJdbc;
        this.fallbackReason = fallbackReason;
        this.userRepository = userRepository;
        this.catalogRepository = catalogRepository;
        this.bookingRepository = bookingRepository;
        this.seatHoldRepository = seatHoldRepository;
        this.snackRepository = snackRepository;
    }

    public static StorageManager initialize() throws IOException {
        return initialize(DatabaseConfig.load(), resolveDataDir(), resolveBookingsCsv(), resolveCustomersCsv());
    }

    public static StorageManager initialize(
            DatabaseConfig dbConfig,
            Path dataDir,
            Path bookingsCsvPath,
            Path customersCsvPath) throws IOException {
        if (dbConfig.getStorageMode() != DatabaseConfig.StorageMode.CSV) {
            JdbcConnectionManager connectionManager = new JdbcConnectionManager(dbConfig);
            try {
                SchemaInitializer.ensureSchema(connectionManager);
                return new StorageManager(
                        dataDir, bookingsCsvPath, customersCsvPath, dbConfig,
                        true, null,
                        new JdbcUserRepository(connectionManager),
                        new JdbcCatalogRepository(connectionManager),
                        new JdbcBookingRepository(connectionManager),
                        new JdbcSeatHoldRepository(connectionManager),
                        new JdbcSnackRepository(connectionManager)
                );
            } catch (SQLException ex) {
                if (dbConfig.getStorageMode() == DatabaseConfig.StorageMode.JDBC) {
                    throw new IOException("JDBC mode required, but MySQL connection failed: " + ex.getMessage(), ex);
                }
                return buildCsvFallback(dataDir, bookingsCsvPath, customersCsvPath, dbConfig, ex.getMessage());
            }
        }
        return buildCsvFallback(dataDir, bookingsCsvPath, customersCsvPath, dbConfig, "Configured for CSV mode.");
    }

    private static StorageManager buildCsvFallback(
            Path dataDir,
            Path bookingsCsvPath,
            Path customersCsvPath,
            DatabaseConfig dbConfig,
            String reason) throws IOException {
        UserRepository users = new FileCustomerRepository(customersCsvPath);
        CatalogRepository catalog = new FileCatalogRepository(dataDir);
        BookingRepository bookings = new FileBookingRepository(bookingsCsvPath);
        SeatHoldRepository seatHolds = new FileSeatHoldRepository(resolveSeatHoldsCsv(dataDir));
        SnackRepository snacks = new FileSnackRepository(dataDir.resolve("snacks.csv"));
        return new StorageManager(
                dataDir, bookingsCsvPath, customersCsvPath, dbConfig,
                false, reason,
                users, catalog, bookings, seatHolds, snacks
        );
    }

    private static Path resolveDataDir() {
        String env = System.getenv("CINEBOOK_DATA_DIR");
        return Paths.get(env != null && !env.isBlank() ? env.trim() : "data").toAbsolutePath().normalize();
    }

    private static Path resolveBookingsCsv() {
        String env = System.getenv("CINEBOOK_BOOKINGS_FILE");
        if (env != null && !env.isBlank()) {
            return Paths.get(env.trim()).toAbsolutePath().normalize();
        }
        return resolveDataDir().resolve("bookings.csv");
    }

    private static Path resolveCustomersCsv() {
        String env = System.getenv("CINEBOOK_CUSTOMERS_FILE");
        if (env != null && !env.isBlank()) {
            return Paths.get(env.trim()).toAbsolutePath().normalize();
        }
        return resolveDataDir().resolve("customers.csv");
    }

    private static Path resolveSeatHoldsCsv(Path dataDir) {
        String env = System.getenv("CINEBOOK_SEAT_HOLDS_FILE");
        if (env != null && !env.isBlank()) {
            return Paths.get(env.trim()).toAbsolutePath().normalize();
        }
        return dataDir.resolve("seat_holds.csv");
    }

    public boolean isUsingJdbc() { return usingJdbc; }
    public String getFallbackReason() { return fallbackReason; }
    public DatabaseConfig getDbConfig() { return dbConfig; }
    public Path getDataDir() { return dataDir; }
    public Path getBookingsCsvPath() { return bookingsCsvPath; }
    public Path getCustomersCsvPath() { return customersCsvPath; }
    public UserRepository getUserRepository() { return userRepository; }
    public CatalogRepository getCatalogRepository() { return catalogRepository; }
    public BookingRepository getBookingRepository() { return bookingRepository; }
    public SeatHoldRepository getSeatHoldRepository() { return seatHoldRepository; }
    public SnackRepository getSnackRepository() { return snackRepository; }

    public String getBackendSummary() {
        if (usingJdbc) {
            return "MySQL JDBC -> " + dbConfig.getRedactedSummary();
        }
        return "CSV Fallback -> " + dataDir + " (bookings: " + bookingsCsvPath.getFileName()
                + ", customers: " + customersCsvPath.getFileName() + ")";
    }
}
