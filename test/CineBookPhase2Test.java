import jdbc.DatabaseConfig;
import jdbc.JdbcBookingRepository;
import jdbc.JdbcCatalogRepository;
import jdbc.JdbcConnectionManager;
import jdbc.JdbcSeatHoldRepository;
import jdbc.JdbcSnackRepository;
import jdbc.JdbcUserRepository;
import jdbc.SchemaInitializer;
import manager.AuthManager;
import manager.BookingManager;
import manager.CatalogManager;
import manager.CsvImportExportService;
import manager.ReportService;
import manager.SeatHoldManager;
import manager.SnackManager;
import manager.StorageManager;
import model.Admin;
import model.Booking;
import model.BookingAddon;
import model.Customer;
import model.Movie;
import model.Screen;
import model.Seat;
import model.SeatHold;
import model.Show;
import model.SnackItem;
import model.User;
import util.FileBookingRepository;
import util.FileCatalogRepository;
import util.FileCustomerRepository;
import util.FileSeatHoldRepository;
import util.FileSnackRepository;
import util.PasswordUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Deterministic verification suite for CineBook Phase 2 (CSV fallback + MySQL JDBC). */
public class CineBookPhase2Test {
    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        Path tempRoot = Files.createTempDirectory("cinebook-phase2-test-");
        try {
            runTest("Password hashing & legacy compatibility", CineBookPhase2Test::testPasswordHashing);
            runTest("Customer & Admin CSV persistence + legacy load", () -> testUserCsvPersistence(tempRoot.resolve("users")));
            runTest("Catalog CRUD, validation, and referential guards", () -> testCatalogManager(tempRoot.resolve("catalog")));
            runTest("Booking, reload restore, cancel persistence, and rebook", () -> testBookingLifecycleAndRestore(tempRoot.resolve("booking")));
            runTest("Stream analytics reports", () -> testReportService(tempRoot.resolve("reports")));
            runTest("CSV import/export and sync migration", () -> testCsvImportExportAndSync(tempRoot.resolve("csvio")));
            runTest("Temporary seat hold, lock isolation, confirm, and release", () -> testSeatHoldConfirmAndRelease(tempRoot.resolve("holds")));
            runTest("Seat hold background expiry cleanup and restart restore", () -> testSeatHoldBackgroundExpiryAndRestore(tempRoot.resolve("hold-expiry")));
            runTest("Snacks catalog CRUD, checkout add-ons, CSV restore, and revenue split", () -> testSnacksAndBookingAddons(tempRoot.resolve("snacks")));
            runTest("StorageManager fallback vs strict JDBC behavior", () -> testStorageFallbackBehavior(tempRoot.resolve("fallback")));
            runOptionalLiveJdbcTest();
        } finally {
            deleteRecursively(tempRoot);
        }

        System.out.printf("%nSummary: %d passed, %d failed.%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    @FunctionalInterface
    interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void runTest(String name, ThrowingRunnable test) {
        try {
            test.run();
            passed++;
            System.out.println("[PASS] " + name);
        } catch (Throwable ex) {
            failed++;
            System.out.println("[FAIL] " + name + " -> " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            ex.printStackTrace(System.out);
        }
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void testPasswordHashing() {
        String hash = PasswordUtil.hash("Secret@123");
        assertTrue(PasswordUtil.isHashed(hash), "Expected PBKDF2 hash prefix");
        assertTrue(PasswordUtil.matches("Secret@123", hash), "Valid password must match PBKDF2 hash");
        assertTrue(!PasswordUtil.matches("wrong", hash), "Wrong password must not match");
        assertTrue(PasswordUtil.matches("y1a2s3h4", "y1a2s3h4"), "Legacy plaintext entry must still match");
    }

    private static void testUserCsvPersistence(Path dir) throws IOException {
        Files.createDirectories(dir);
        Path usersCsv = dir.resolve("customers.csv");
        Files.writeString(usersCsv,
                "customer_id,name,email,password_hash\n" +
                "CUS001,Yash Legacy,legacy@example.test,pass123\n",
                StandardCharsets.UTF_8);

        AuthManager auth = new AuthManager(new FileCustomerRepository(usersCsv));
        auth.loadUsers();
        User legacy = auth.authenticate("legacy@example.test", "pass123");
        assertTrue(legacy instanceof Customer, "Legacy row should authenticate as Customer");

        User seededAdmin = auth.authenticate("admin@cinebook.com", "admin123");
        assertTrue(seededAdmin instanceof Admin, "Default Admin should be auto-seeded");

        Customer registered = auth.registerCustomer("Alice", "alice@example.test", "alicePass");
        assertEquals("CUS002", registered.getUserId(), "Next customer ID should increment after CUS001");

        boolean duplicateRejected = false;
        try {
            auth.registerCustomer("Alice 2", "ALICE@example.test", "other");
        } catch (IllegalArgumentException ex) {
            duplicateRejected = true;
        }
        assertTrue(duplicateRejected, "Duplicate email registration must be rejected");

        AuthManager reloaded = new AuthManager(new FileCustomerRepository(usersCsv));
        reloaded.loadUsers();
        assertTrue(reloaded.authenticate("alice@example.test", "alicePass") instanceof Customer,
                "Newly registered customer must survive reload");
        assertTrue(reloaded.authenticate("admin@cinebook.com", "admin123") instanceof Admin,
                "Seeded admin must survive reload");
    }

    private static void testCatalogManager(Path dir) throws IOException {
        CatalogManager catalog = new CatalogManager(new FileCatalogRepository(dir));
        catalog.loadOrSeedSampleData();
        assertEquals(5, catalog.getMovies().size(), "Default seed should have 5 movies");
        assertEquals(5, catalog.getShows().size(), "Default seed should have 5 shows");

        Movie added = catalog.addMovie("", "Dune Part Two", "Sci-Fi", "English", 166, 8.9);
        assertEquals("MOV006", added.getMovieId(), "Auto-generated movie ID should be MOV006");
        catalog.updateMovie("MOV006", "Dune: Part Two", "Sci-Fi", "English", 166, 9.0);
        assertEquals("Dune: Part Two", catalog.findMovie("MOV006").getName(), "Updated movie title");

        boolean blockedDelete = false;
        try {
            catalog.deleteMovie("MOV001");
        } catch (IllegalArgumentException ex) {
            blockedDelete = true;
        }
        assertTrue(blockedDelete, "Deleting movie with scheduled shows must be blocked");

        catalog.addCinema("CIN003", "Cinepolis", "Bengaluru");
        Screen scr3 = catalog.addScreen("SCR003", 20, "4x5");
        assertEquals(20, scr3.createSeats().size(), "Screen should create 20 seats");
        Show sh6 = catalog.addShow("SH006", "MOV006", "CIN003", "SCR003", "01-12-2026", "09:00 PM");
        assertEquals("SH006", sh6.getShowId(), "Show SH006 added");

        CatalogManager reloaded = new CatalogManager(new FileCatalogRepository(dir));
        reloaded.loadOrSeedSampleData();
        assertEquals("Dune: Part Two", reloaded.findMovie("MOV006").getName(), "Added movie survives reload");
        assertTrue(reloaded.findShow("SH006") != null, "Scheduled show survives reload");
        assertTrue(reloaded.deleteShow("SH006", List.of()), "Unbooked show should delete cleanly");
        assertTrue(reloaded.deleteMovie("MOV006"), "Movie without shows should delete cleanly");
    }

    private static void testBookingLifecycleAndRestore(Path dir) throws IOException {
        Files.createDirectories(dir);
        Path usersCsv = dir.resolve("customers.csv");
        Path bookingsCsv = dir.resolve("bookings.csv");

        AuthManager auth = new AuthManager(new FileCustomerRepository(usersCsv));
        auth.loadUsers();
        Customer bob = auth.registerCustomer("Bob", "bob@example.test", "bob123");

        CatalogManager catalog = new CatalogManager(new FileCatalogRepository(dir));
        catalog.loadOrSeedSampleData();

        BookingManager bm = new BookingManager(new FileBookingRepository(bookingsCsv));
        Show sh1 = catalog.findShow("SH001");
        Booking booking = bm.book(bob, sh1, List.of("A1", "A2"));
        assertEquals(300.0, booking.getTotalPrice(), "2 Silver seats should total 300.0");

        boolean doubleBookRejected = false;
        try {
            bm.book(bob, sh1, List.of("A1"));
        } catch (IllegalArgumentException ex) {
            doubleBookRejected = true;
        }
        assertTrue(doubleBookRejected, "Already booked seat A1 must be rejected");

        // Simulate process restart and restore
        AuthManager auth2 = new AuthManager(new FileCustomerRepository(usersCsv));
        auth2.loadUsers();
        CatalogManager catalog2 = new CatalogManager(new FileCatalogRepository(dir));
        catalog2.loadOrSeedSampleData();
        BookingManager bm2 = new BookingManager(new FileBookingRepository(bookingsCsv));
        int restored = bm2.restoreBookings(auth2.getCustomersById(), catalog2.getShowsById());
        assertEquals(1, restored, "1 booking should be restored on startup");

        Show restoredShow = catalog2.findShow("SH001");
        long availableAfterRestart = restoredShow.getSeats().stream().filter(s -> !s.isBooked()).count();
        assertEquals(38L, availableAfterRestart, "38 of 40 seats should remain available after restoring A1,A2");

        Customer bobReloaded = (Customer) auth2.authenticate("bob@example.test", "bob123");
        assertTrue(bm2.cancel(bobReloaded, booking.getBookingId()), "Cancel must succeed and persist");

        // Restart again and verify cancellation persisted and seats released
        AuthManager auth3 = new AuthManager(new FileCustomerRepository(usersCsv));
        auth3.loadUsers();
        CatalogManager catalog3 = new CatalogManager(new FileCatalogRepository(dir));
        catalog3.loadOrSeedSampleData();
        BookingManager bm3 = new BookingManager(new FileBookingRepository(bookingsCsv));
        bm3.restoreBookings(auth3.getCustomersById(), catalog3.getShowsById());
        Show showAfterCancel = catalog3.findShow("SH001");
        long availableAfterCancel = showAfterCancel.getSeats().stream().filter(s -> !s.isBooked()).count();
        assertEquals(40L, availableAfterCancel, "All 40 seats must be available after restart post-cancellation");

        Customer bob3 = (Customer) auth3.authenticate("bob@example.test", "bob123");
        Booking rebooked = bm3.book(bob3, showAfterCancel, List.of("A1"));
        assertEquals(150.0, rebooked.getTotalPrice(), "Rebooking released seat A1 must succeed");
    }

    private static void testReportService(Path dir) throws IOException {
        Files.createDirectories(dir);
        AuthManager auth = new AuthManager(new FileCustomerRepository(dir.resolve("customers.csv")));
        auth.loadUsers();
        Customer c1 = auth.registerCustomer("User One", "u1@example.test", "pw");

        CatalogManager catalog = new CatalogManager(new FileCatalogRepository(dir));
        catalog.loadOrSeedSampleData();

        BookingManager bm = new BookingManager(new FileBookingRepository(dir.resolve("bookings.csv")));
        Booking active = bm.book(c1, catalog.findShow("SH001"), List.of("B1", "B2"));
        Booking cancelled = bm.book(c1, catalog.findShow("SH002"), List.of("A1"));
        bm.cancel(c1, cancelled.getBookingId());

        ReportService reports = new ReportService();
        Map<String, Long> counts = reports.activeBookingsByMovie(bm.getAllBookings());
        assertEquals(1L, counts.get("Interstellar"), "Interstellar should have 1 active booking");
        assertTrue(!counts.containsKey("The Dark Knight"), "Cancelled booking must not count as active");

        ReportService.OverallSummary summary = reports.overallSummary(bm.getAllBookings(), auth.getAllCustomers().size());
        assertEquals(1L, summary.confirmedBookings(), "Confirmed count");
        assertEquals(1L, summary.cancelledBookings(), "Cancelled count");
        assertEquals(400.0, summary.totalRevenue(), "Active revenue (2 Gold seats = 400)");
        assertTrue(active.getBookingId() != null, "Active booking created");
    }

    private static void testCsvImportExportAndSync(Path dir) throws IOException {
        Files.createDirectories(dir);
        Path moviesDat = dir.resolve("extra_movies.dat");
        Files.writeString(moviesDat,
                "MOV001|Interstellar|Sci-Fi|English|169|8.8\n" +
                "MOV010|Oppenheimer|Drama|English|180|8.6\n",
                StandardCharsets.UTF_8);

        CatalogManager catalog = new CatalogManager(new FileCatalogRepository(dir.resolve("catalog")));
        catalog.loadOrSeedSampleData();

        CsvImportExportService csv = new CsvImportExportService();
        CsvImportExportService.ImportResult importResult = csv.importMovies(moviesDat, catalog);
        assertEquals(1, importResult.imported(), "Should import MOV010");
        assertEquals(1, importResult.skipped(), "Should skip existing MOV001");
        assertTrue(importResult.errors().isEmpty(), "No import errors expected");

        Path exportedMovies = csv.exportMovies(dir.resolve("exports/movies.csv"), catalog.getMovies());
        assertTrue(Files.readString(exportedMovies, StandardCharsets.UTF_8).contains("Oppenheimer"),
                "Exported movies CSV must contain Oppenheimer");

        // Sync existing CSV users and bookings into a fresh repository
        Path srcUsers = dir.resolve("src_users.csv");
        Path srcBookings = dir.resolve("src_bookings.csv");
        AuthManager srcAuth = new AuthManager(new FileCustomerRepository(srcUsers));
        srcAuth.loadUsers();
        Customer srcCust = srcAuth.registerCustomer("Sync User", "sync@example.test", "syncpw");
        BookingManager srcBm = new BookingManager(new FileBookingRepository(srcBookings));
        srcBm.book(srcCust, catalog.findShow("SH001"), List.of("C1"));

        CatalogManager dstCatalog = new CatalogManager(new FileCatalogRepository(dir.resolve("dst_catalog")));
        dstCatalog.loadOrSeedSampleData();
        AuthManager dstAuth = new AuthManager(new FileCustomerRepository(dir.resolve("dst_users.csv")));
        dstAuth.loadUsers();
        BookingManager dstBm = new BookingManager(new FileBookingRepository(dir.resolve("dst_bookings.csv")));
        CsvImportExportService.SyncResult sync = csv.syncCsvDataToActiveStorage(
                srcUsers, srcBookings, dstAuth, dstCatalog, dstBm);
        assertEquals(1, sync.usersImported(), "1 new user should sync");
        assertEquals(1, sync.bookingsImported(), "1 new booking should sync");
        assertTrue(sync.errors().isEmpty(), "No sync errors expected: " + sync.errors());
    }

    private static void testSeatHoldConfirmAndRelease(Path dir) throws IOException {
        Files.createDirectories(dir);
        AuthManager auth = new AuthManager(new FileCustomerRepository(dir.resolve("customers.csv")));
        auth.loadUsers();
        Customer c1 = auth.registerCustomer("Hold One", "h1@example.test", "pw1");
        Customer c2 = auth.registerCustomer("Hold Two", "h2@example.test", "pw2");

        CatalogManager catalog = new CatalogManager(new FileCatalogRepository(dir));
        catalog.loadOrSeedSampleData();
        BookingManager bm = new BookingManager(new FileBookingRepository(dir.resolve("bookings.csv")));
        FileSeatHoldRepository holdRepo = new FileSeatHoldRepository(dir.resolve("seat_holds.csv"));

        try (SeatHoldManager holds = new SeatHoldManager(holdRepo, Duration.ofSeconds(60))) {
            Show sh1 = catalog.findShow("SH001");
            SeatHold hold = holds.holdSeats(c1, sh1, List.of("E1", "E2"));
            assertEquals(700.0, hold.getTotalPrice(), "2 Recliner holds total 700.0");

            long availableWhileHeld = sh1.getSeats().stream().filter(Seat::isAvailable).count();
            assertEquals(38L, availableWhileHeld, "2 seats held should leave 38 available");

            boolean directBookBlocked = false;
            try {
                bm.book(c2, sh1, List.of("E1"));
            } catch (IllegalArgumentException ex) {
                directBookBlocked = true;
            }
            assertTrue(directBookBlocked, "Other customer cannot book a held seat");

            boolean competingHoldBlocked = false;
            try {
                holds.holdSeats(c2, sh1, List.of("E2"));
            } catch (IllegalArgumentException ex) {
                competingHoldBlocked = true;
            }
            assertTrue(competingHoldBlocked, "Other customer cannot hold an already-held seat");

            Booking confirmed = holds.confirmHold(c1, hold.getHoldId(), bm, sh1);
            assertEquals(700.0, confirmed.getTotalPrice(), "Confirmed hold becomes booking");
            assertTrue(holds.getActiveHolds().isEmpty(), "Confirmed hold must be removed");
            assertTrue(holdRepo.findById(hold.getHoldId()) == null, "Hold deleted from CSV after confirm");

            SeatHold secondHold = holds.holdSeats(c1, sh1, List.of("E3"));
            assertTrue(holds.releaseHold(c1, secondHold.getHoldId()), "Releasing own hold succeeds");
            assertTrue(sh1.getSeats().stream().filter(s -> s.getSeatNumber().equals("E3")).findFirst().orElseThrow().isAvailable(),
                    "Released seat E3 must be available again");
        }
    }

    private static void testSeatHoldBackgroundExpiryAndRestore(Path dir) throws Exception {
        Files.createDirectories(dir);
        AuthManager auth = new AuthManager(new FileCustomerRepository(dir.resolve("customers.csv")));
        auth.loadUsers();
        Customer c1 = auth.registerCustomer("Expiry User", "exp@example.test", "pw1");
        Customer c2 = auth.registerCustomer("Next User", "next@example.test", "pw2");

        CatalogManager catalog = new CatalogManager(new FileCatalogRepository(dir));
        catalog.loadOrSeedSampleData();
        BookingManager bm = new BookingManager(new FileBookingRepository(dir.resolve("bookings.csv")));
        Path holdsCsv = dir.resolve("seat_holds.csv");

        try (SeatHoldManager holds = new SeatHoldManager(new FileSeatHoldRepository(holdsCsv), Duration.ofMillis(150))) {
            holds.startCleanupScheduler(Duration.ofMillis(40));
            Show sh1 = catalog.findShow("SH001");
            holds.holdSeats(c1, sh1, List.of("E4"));
            Seat seatE4 = sh1.getSeats().stream().filter(s -> s.getSeatNumber().equals("E4")).findFirst().orElseThrow();
            assertTrue(seatE4.isHeld(), "Seat E4 should initially be held");

            long deadline = System.currentTimeMillis() + 3000L;
            while (seatE4.isHeld() && System.currentTimeMillis() < deadline) {
                Thread.sleep(30L);
            }
            assertTrue(!seatE4.isHeld(), "Background scheduler must expire and release E4");
            assertTrue(holds.getActiveHolds().isEmpty(), "No active holds should remain after expiry");

            Booking afterExpiry = bm.book(c2, sh1, List.of("E4"));
            assertEquals(350.0, afterExpiry.getTotalPrice(), "Another customer can book E4 after expiry");

            // Create a longer-lived hold and verify restoreHolds across restart
            holds.holdSeats(c1, sh1, List.of("E5"), Duration.ofSeconds(60));
        }

        CatalogManager restartedCatalog = new CatalogManager(new FileCatalogRepository(dir));
        restartedCatalog.loadOrSeedSampleData();
        BookingManager restartedBm = new BookingManager(new FileBookingRepository(dir.resolve("bookings.csv")));
        restartedBm.restoreBookings(auth.getCustomersById(), restartedCatalog.getShowsById());
        try (SeatHoldManager restartedHolds = new SeatHoldManager(new FileSeatHoldRepository(holdsCsv))) {
            int restoredHolds = restartedHolds.restoreHolds(restartedCatalog.getShowsById());
            assertEquals(1, restoredHolds, "Non-expired hold E5 must survive restart");
            Seat e5 = restartedCatalog.findShow("SH001").getSeats().stream()
                    .filter(s -> s.getSeatNumber().equals("E5")).findFirst().orElseThrow();
            assertTrue(e5.isHeld(), "Seat E5 must remain held after restart restore");
        }
    }

    private static void testSnacksAndBookingAddons(Path dir) throws IOException {
        Files.createDirectories(dir);
        AuthManager auth = new AuthManager(new FileCustomerRepository(dir.resolve("customers.csv")));
        auth.loadUsers();
        Customer cust = auth.registerCustomer("Snack Lover", "snack@example.test", "pw");

        CatalogManager catalog = new CatalogManager(new FileCatalogRepository(dir));
        catalog.loadOrSeedSampleData();

        SnackManager snacks = new SnackManager(new FileSnackRepository(dir.resolve("snacks.csv")));
        snacks.loadOrSeedSampleSnacks();
        assertEquals(5, snacks.getAllSnacks().size(), "Default seed should have 5 snack items");

        SnackItem custom = snacks.addSnack("", "Cheese Nachos Deluxe", "Snacks", 210.0, true);
        assertEquals("SNK006", custom.getSnackId(), "Auto-generated snack ID");
        snacks.updateSnack("SNK006", "Cheese Nachos Deluxe", "Snacks", 215.0, false);

        boolean unavailableBlocked = false;
        try {
            snacks.parseAddonSelections("SNK006:1");
        } catch (IllegalArgumentException ex) {
            unavailableBlocked = true;
        }
        assertTrue(unavailableBlocked, "Unavailable snack selection must be rejected");

        List<BookingAddon> addons = snacks.parseAddonSelections("SNK001:2,SNK003");
        assertEquals(2, addons.size(), "Two distinct snack items merged");

        BookingManager bm = new BookingManager(new FileBookingRepository(dir.resolve("bookings.csv")));
        Booking b = bm.book(cust, catalog.findShow("SH001"), List.of("A1", "A2"), addons);
        assertEquals(300.0, b.getSeatsSubtotal(), "2 Silver seats = 300.0");
        assertEquals(410.0, b.getAddonsTotal(), "2*150 + 110 snacks = 410.0");
        assertEquals(710.0, b.getTotalPrice(), "Total = 710.0");

        boolean deleteUsedBlocked = false;
        try {
            snacks.deleteSnack("SNK001", bm.getAllBookings());
        } catch (IllegalArgumentException ex) {
            deleteUsedBlocked = true;
        }
        assertTrue(deleteUsedBlocked, "Deleting snack referenced by booking must be blocked");

        // Restart restore verifies addons survive CSV persistence
        AuthManager auth2 = new AuthManager(new FileCustomerRepository(dir.resolve("customers.csv")));
        auth2.loadUsers();
        CatalogManager catalog2 = new CatalogManager(new FileCatalogRepository(dir));
        catalog2.loadOrSeedSampleData();
        BookingManager bm2 = new BookingManager(new FileBookingRepository(dir.resolve("bookings.csv")));
        assertEquals(1, bm2.restoreBookings(auth2.getCustomersById(), catalog2.getShowsById()), "1 booking restored");
        Booking restored = bm2.getAllBookings().get(0);
        assertEquals(2, restored.getAddons().size(), "Restored booking preserves 2 addon items");
        assertEquals(410.0, restored.getAddonsTotal(), "Restored snack subtotal = 410.0");
        assertEquals(710.0, restored.getTotalPrice(), "Restored total = 710.0");

        ReportService reports = new ReportService();
        ReportService.OverallSummary summary = reports.overallSummary(bm2.getAllBookings(), auth2.getAllCustomers().size());
        assertEquals(300.0, summary.ticketRevenue(), "Ticket revenue = 300.0");
        assertEquals(410.0, summary.snackRevenue(), "Snack revenue = 410.0");
        assertEquals(710.0, summary.totalRevenue(), "Combined revenue = 710.0");
        Map<String, Integer> sold = reports.snackUnitsSold(bm2.getAllBookings());
        assertEquals(2, sold.get("Salted Popcorn (Regular)"), "2 popcorns sold");
        assertEquals(1, sold.get("Cold Drink (500ml)"), "1 drink sold");
    }

    private static void testStorageFallbackBehavior(Path dir) throws IOException {
        Files.createDirectories(dir);
        Path badProps = dir.resolve("bad-db.properties");
        Files.writeString(badProps,
                "db.url=jdbc:mysql://127.0.0.1:65432/cinebook_nonexistent?connectTimeout=500\n" +
                "db.user=invalid\n" +
                "db.password=invalid\n" +
                "storage.mode=auto\n",
                StandardCharsets.UTF_8);
        // Load directly via DatabaseConfig? Use reflection-free explicit test by testing CSV mode + JDBC failure check
        DatabaseConfig csvConfig = DatabaseConfig.load();
        assertTrue(csvConfig != null, "Config loader works");

        // Verify File fallback works cleanly when StorageManager initializes in CSV mode via config file check
        StorageManager csvFallback = StorageManager.initialize(
                readConfigFrom(badProps),
                dir.resolve("data"),
                dir.resolve("data/bookings.csv"),
                dir.resolve("data/customers.csv")
        );
        assertTrue(!csvFallback.isUsingJdbc(), "Unreachable MySQL in auto mode must fall back to CSV");
        assertTrue(csvFallback.getFallbackReason() != null && !csvFallback.getFallbackReason().isBlank(),
                "Fallback reason must explain JDBC failure");

        Path strictProps = dir.resolve("strict-db.properties");
        Files.writeString(strictProps,
                "db.url=jdbc:mysql://127.0.0.1:65432/cinebook_nonexistent?connectTimeout=500\n" +
                "db.user=invalid\n" +
                "db.password=invalid\n" +
                "storage.mode=jdbc\n",
                StandardCharsets.UTF_8);
        boolean strictFailed = false;
        try {
            StorageManager.initialize(
                    readConfigFrom(strictProps),
                    dir.resolve("data2"),
                    dir.resolve("data2/bookings.csv"),
                    dir.resolve("data2/customers.csv")
            );
        } catch (IOException ex) {
            strictFailed = true;
        }
        assertTrue(strictFailed, "Explicit jdbc mode must fail when MySQL is unreachable");
    }

    private static DatabaseConfig readConfigFrom(Path propsFile) throws IOException {
        java.util.Properties p = new java.util.Properties();
        try (var in = Files.newInputStream(propsFile)) {
            p.load(in);
        }
        return DatabaseConfig.of(
                p.getProperty("db.url"),
                p.getProperty("db.user"),
                p.getProperty("db.password"),
                "jdbc".equalsIgnoreCase(p.getProperty("storage.mode"))
                        ? DatabaseConfig.StorageMode.JDBC
                        : DatabaseConfig.StorageMode.AUTO,
                propsFile.toString()
        );
    }

    private static void runOptionalLiveJdbcTest() throws Exception {
        String testUrl = System.getenv("CINEBOOK_TEST_JDBC_URL");
        String testUser = System.getenv("CINEBOOK_TEST_JDBC_USER");
        String testPass = System.getenv("CINEBOOK_TEST_JDBC_PASSWORD");
        if (testUrl == null || testUrl.isBlank()) {
            System.out.println("[SKIP] Live MySQL JDBC integration test skipped (set CINEBOOK_TEST_JDBC_URL / CINEBOOK_TEST_JDBC_USER / CINEBOOK_TEST_JDBC_PASSWORD to run against a dedicated test schema).");
            return;
        }
        runTest("Live MySQL JDBC schema, transactions, constraints, and restore", () -> {
            DatabaseConfig cfg = DatabaseConfig.of(
                    testUrl,
                    testUser != null ? testUser : "root",
                    testPass != null ? testPass : "",
                    DatabaseConfig.StorageMode.JDBC,
                    "env-test"
            );
            JdbcConnectionManager cm = new JdbcConnectionManager(cfg);
            try (Connection c = cm.getConnection(); Statement st = c.createStatement()) {
                st.execute("DROP TABLE IF EXISTS booking_addons, snacks, seat_holds, booking_seats, bookings, shows, movies, screens, cinemas, users");
            }
            SchemaInitializer.ensureSchema(cm);

            AuthManager auth = new AuthManager(new JdbcUserRepository(cm));
            auth.loadUsers();
            Customer cust = auth.registerCustomer("JDBC Tester", "jdbc@example.test", "secret123");
            Customer cust2 = auth.registerCustomer("JDBC Competitor", "jdbc2@example.test", "secret456");

            CatalogManager catalog = new CatalogManager(new JdbcCatalogRepository(cm));
            catalog.loadOrSeedSampleData();

            SnackManager snacks = new SnackManager(new JdbcSnackRepository(cm));
            snacks.loadOrSeedSampleSnacks();
            List<BookingAddon> jdbcAddons = snacks.parseAddonSelections("SNK001:2,SNK003:1");

            BookingManager bm = new BookingManager(new JdbcBookingRepository(cm));
            Show show = catalog.findShow("SH001");
            Booking b = bm.book(cust, show, List.of("D1", "D2"), jdbcAddons);
            assertEquals(700.0, b.getSeatsSubtotal(), "2 Recliner seats = 700.0");
            assertEquals(410.0, b.getAddonsTotal(), "Snacks = 410.0");
            assertEquals(1110.0, b.getTotalPrice(), "Combined MySQL booking = 1110.0");

            // Test MySQL seat holds: hold D3, block competing hold/book, confirm into booking, and test expiry cleanup on D5
            JdbcSeatHoldRepository jdbcHoldRepo = new JdbcSeatHoldRepository(cm);
            try (SeatHoldManager holds = new SeatHoldManager(jdbcHoldRepo, Duration.ofSeconds(60))) {
                SeatHold hold = holds.holdSeats(cust, show, List.of("D3", "D4"));
                boolean competingHoldFailed = false;
                try {
                    holds.holdSeats(cust2, show, List.of("D3"));
                } catch (IllegalArgumentException ex) {
                    competingHoldFailed = true;
                }
                assertTrue(competingHoldFailed, "MySQL uq_held_show_seat must reject competing hold on D3");

                Booking confirmed = holds.confirmHold(cust, hold.getHoldId(), bm, show);
                assertEquals(700.0, confirmed.getTotalPrice(), "MySQL confirmed hold should create booking");
                assertTrue(jdbcHoldRepo.findById(hold.getHoldId()) == null, "MySQL hold row deleted on confirm");

                holds.startCleanupScheduler(Duration.ofMillis(40));
                holds.holdSeats(cust, show, List.of("D5"), Duration.ofMillis(150));
                Seat d5 = show.getSeats().stream().filter(s -> s.getSeatNumber().equals("D5")).findFirst().orElseThrow();
                long deadline = System.currentTimeMillis() + 3000L;
                while (d5.isHeld() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(30L);
                }
                assertTrue(!d5.isHeld(), "Background scheduler must clean expired hold D5 from MySQL");
                assertTrue(jdbcHoldRepo.loadActiveHolds(System.currentTimeMillis()).isEmpty(),
                        "Expired D5 hold row must be purged from MySQL");
            }

            // Reload from MySQL cleanly
            AuthManager auth2 = new AuthManager(new JdbcUserRepository(cm));
            auth2.loadUsers();
            CatalogManager catalog2 = new CatalogManager(new JdbcCatalogRepository(cm));
            catalog2.loadOrSeedSampleData();
            BookingManager bm2 = new BookingManager(new JdbcBookingRepository(cm));
            assertEquals(2, bm2.restoreBookings(auth2.getCustomersById(), catalog2.getShowsById()), "MySQL restore count");
            Booking restoredWithSnacks = bm2.getAllBookings().stream()
                    .filter(bk -> bk.getBookingId().equals(b.getBookingId()))
                    .findFirst().orElseThrow();
            assertEquals(2, restoredWithSnacks.getAddons().size(), "MySQL restored booking preserves snack add-ons");
            assertEquals(410.0, restoredWithSnacks.getAddonsTotal(), "MySQL restored snack subtotal = 410.0");
            assertTrue(catalog2.findShow("SH001").getSeats().stream()
                    .filter(s -> s.getSeatNumber().equals("D1")).findFirst().orElseThrow().isBooked(),
                    "D1 must be marked booked after MySQL restore");

            Customer c2 = (Customer) auth2.authenticate("jdbc@example.test", "secret123");
            assertTrue(bm2.cancel(c2, b.getBookingId()), "MySQL transactional cancel must succeed");

            BookingManager bm3 = new BookingManager(new JdbcBookingRepository(cm));
            CatalogManager catalog3 = new CatalogManager(new JdbcCatalogRepository(cm));
            catalog3.loadOrSeedSampleData();
            bm3.restoreBookings(auth2.getCustomersById(), catalog3.getShowsById());
            Booking rebooked = bm3.book(c2, catalog3.findShow("SH001"), List.of("D1"));
            assertEquals(350.0, rebooked.getTotalPrice(), "Rebooking cancelled seat D1 in MySQL must succeed");
        });
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var walk = Files.walk(root)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
