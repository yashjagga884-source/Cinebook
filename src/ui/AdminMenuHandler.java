package ui;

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
import model.Cinema;
import model.Movie;
import model.Screen;
import model.SeatHold;
import model.Show;
import model.SnackItem;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.function.Function;

/** Handles all Phase 2 administrative workflows: catalog, bookings, reports, and CSV import/export. */
public class AdminMenuHandler {
    private final StorageManager storageManager;
    private final AuthManager authManager;
    private final CatalogManager catalogManager;
    private final BookingManager bookingManager;
    private final ReportService reportService;
    private final CsvImportExportService csvService;
    private final SeatHoldManager seatHoldManager;
    private final SnackManager snackManager;
    private final Function<String, String> prompt;

    public AdminMenuHandler(
            StorageManager storageManager,
            AuthManager authManager,
            CatalogManager catalogManager,
            BookingManager bookingManager,
            ReportService reportService,
            CsvImportExportService csvService,
            SeatHoldManager seatHoldManager,
            SnackManager snackManager,
            Function<String, String> prompt) {
        this.storageManager = storageManager;
        this.authManager = authManager;
        this.catalogManager = catalogManager;
        this.bookingManager = bookingManager;
        this.reportService = reportService;
        this.csvService = csvService;
        this.seatHoldManager = seatHoldManager;
        this.snackManager = snackManager;
        this.prompt = prompt;
    }

    public void run(Admin admin) {
        while (true) {
            System.out.println("\n========== ADMIN MENU (" + admin.getName() + ") ==========");
            System.out.println("Storage: " + storageManager.getBackendSummary());
            System.out.println("1. View Catalog & Shows\n2. Add Movie\n3. Update Movie\n4. Delete Movie\n" +
                    "5. Add Cinema / Screen\n6. Schedule Show\n7. Delete Show\n8. View / Cancel All Bookings\n" +
                    "9. Analytics & Stream Reports\n10. CSV Import / Export\n11. Active Seat Holds & Expiry Cleanup\n" +
                    "12. Manage Snacks / Concessions\n13. Logout");
            String choice = prompt.apply("Choose an option: ");
            if (choice == null) {
                return;
            }
            switch (choice) {
                case "1": viewCatalog(); break;
                case "2": addMovie(); break;
                case "3": updateMovie(); break;
                case "4": deleteMovie(); break;
                case "5": addCinemaOrScreen(); break;
                case "6": scheduleShow(); break;
                case "7": deleteShow(); break;
                case "8": manageAllBookings(); break;
                case "9": ConsolePrinter.printReports(reportService, catalogManager, bookingManager, authManager); break;
                case "10": csvMenu(); break;
                case "11": manageSeatHolds(); break;
                case "12": manageSnacks(); break;
                case "13": System.out.println("Admin logged out."); return;
                default: System.out.println("Invalid option.");
            }
        }
    }

    private void viewCatalog() {
        ConsolePrinter.printMovies(catalogManager.getMovies());
        ConsolePrinter.printCinemas(catalogManager.getCinemas());
        ConsolePrinter.printScreens(catalogManager.getScreens());
        ConsolePrinter.printShows(catalogManager.getShows());
        ConsolePrinter.printSnacks(snackManager.getAllSnacks(), true);
    }

    private void addMovie() {
        String id = prompt.apply("Movie ID (leave blank to auto-generate): ");
        String name = prompt.apply("Title: ");
        String genre = prompt.apply("Genre: ");
        String language = prompt.apply("Language: ");
        String durationStr = prompt.apply("Duration (minutes): ");
        String ratingStr = prompt.apply("Rating (0.0 - 10.0): ");
        try {
            Movie movie = catalogManager.addMovie(
                    id, name, genre, language,
                    Integer.parseInt(durationStr),
                    Double.parseDouble(ratingStr)
            );
            System.out.println("Added movie: " + movie.getMovieId() + " - " + movie.getName());
        } catch (NumberFormatException ex) {
            System.out.println("Invalid numeric duration or rating.");
        } catch (IllegalArgumentException | IOException ex) {
            System.out.println("Could not add movie: " + ex.getMessage());
        }
    }

    private void updateMovie() {
        ConsolePrinter.printMovies(catalogManager.getMovies());
        String id = prompt.apply("Movie ID to update: ");
        Movie existing = catalogManager.findMovie(id);
        if (existing == null) {
            System.out.println("Movie not found.");
            return;
        }
        String name = defaultIfBlank(prompt.apply("Title [" + existing.getName() + "]: "), existing.getName());
        String genre = defaultIfBlank(prompt.apply("Genre [" + existing.getGenre() + "]: "), existing.getGenre());
        String language = defaultIfBlank(prompt.apply("Language [" + existing.getLanguage() + "]: "), existing.getLanguage());
        String durStr = defaultIfBlank(prompt.apply("Duration [" + existing.getDuration() + "]: "), Integer.toString(existing.getDuration()));
        String ratStr = defaultIfBlank(prompt.apply("Rating [" + existing.getRating() + "]: "), Double.toString(existing.getRating()));
        try {
            Movie updated = catalogManager.updateMovie(
                    id, name, genre, language,
                    Integer.parseInt(durStr),
                    Double.parseDouble(ratStr)
            );
            System.out.println("Updated movie: " + updated.getMovieId() + " - " + updated.getName());
        } catch (NumberFormatException ex) {
            System.out.println("Invalid numeric duration or rating.");
        } catch (IllegalArgumentException | IOException ex) {
            System.out.println("Could not update movie: " + ex.getMessage());
        }
    }

    private void deleteMovie() {
        ConsolePrinter.printMovies(catalogManager.getMovies());
        String id = prompt.apply("Movie ID to delete: ");
        try {
            if (catalogManager.deleteMovie(id)) {
                System.out.println("Deleted movie " + id + ".");
            } else {
                System.out.println("Movie not found.");
            }
        } catch (IllegalArgumentException | IOException ex) {
            System.out.println("Could not delete movie: " + ex.getMessage());
        }
    }

    private void addCinemaOrScreen() {
        System.out.println("1. Add Cinema\n2. Add Screen");
        String option = prompt.apply("Choose an option: ");
        if ("1".equals(option)) {
            String id = prompt.apply("Cinema ID (blank to auto-generate): ");
            String name = prompt.apply("Cinema Name: ");
            String location = prompt.apply("Location: ");
            try {
                Cinema cinema = catalogManager.addCinema(id, name, location);
                System.out.println("Added cinema: " + cinema.getCinemaId() + " - " + cinema.getName());
            } catch (IllegalArgumentException | IOException ex) {
                System.out.println("Could not add cinema: " + ex.getMessage());
            }
        } else if ("2".equals(option)) {
            String id = prompt.apply("Screen ID (blank to auto-generate): ");
            String totalStr = prompt.apply("Total Seats: ");
            String layout = prompt.apply("Seat Layout (e.g. 5x8): ");
            try {
                Screen screen = catalogManager.addScreen(id, Integer.parseInt(totalStr), layout);
                System.out.println("Added screen: " + screen.getScreenId() + " (" + screen.getSeatLayout() + ")");
            } catch (NumberFormatException ex) {
                System.out.println("Invalid seat count.");
            } catch (IllegalArgumentException | IOException ex) {
                System.out.println("Could not add screen: " + ex.getMessage());
            }
        } else {
            System.out.println("Invalid option.");
        }
    }

    private void scheduleShow() {
        ConsolePrinter.printMovies(catalogManager.getMovies());
        ConsolePrinter.printCinemas(catalogManager.getCinemas());
        ConsolePrinter.printScreens(catalogManager.getScreens());
        String showId = prompt.apply("Show ID (blank to auto-generate): ");
        String movieId = prompt.apply("Movie ID: ");
        String cinemaId = prompt.apply("Cinema ID: ");
        String screenId = prompt.apply("Screen ID: ");
        String date = prompt.apply("Show Date (e.g. 01-12-2026): ");
        String time = prompt.apply("Show Time (e.g. 08:00 PM): ");
        try {
            Show show = catalogManager.addShow(showId, movieId, cinemaId, screenId, date, time);
            System.out.println("Scheduled show: " + show.getShowId() + " (" + show.getMovie().getName() + ")");
        } catch (IllegalArgumentException | IOException ex) {
            System.out.println("Could not schedule show: " + ex.getMessage());
        }
    }

    private void deleteShow() {
        ConsolePrinter.printShows(catalogManager.getShows());
        String id = prompt.apply("Show ID to delete: ");
        try {
            boolean hasActiveHold = seatHoldManager.getActiveHolds().stream()
                    .anyMatch(h -> h.getShowId().equalsIgnoreCase(id == null ? "" : id.trim()));
            if (hasActiveHold) {
                System.out.println("Cannot delete show " + id + " while seats are temporarily held.");
                return;
            }
            if (catalogManager.deleteShow(id, bookingManager.getAllBookings())) {
                System.out.println("Deleted show " + id + ".");
            } else {
                System.out.println("Show not found.");
            }
        } catch (IllegalArgumentException | IOException ex) {
            System.out.println("Could not delete show: " + ex.getMessage());
        }
    }

    private void manageSeatHolds() {
        System.out.println("\n========== SEAT HOLDS & EXPIRY CLEANUP ==========");
        try {
            int cleaned = seatHoldManager.cleanupExpiredHolds();
            if (cleaned > 0) {
                System.out.println("Cleaned up " + cleaned + " expired seat hold(s).");
            }
            List<SeatHold> active = seatHoldManager.getActiveHolds();
            if (active.isEmpty()) {
                System.out.println("No active temporary seat holds.");
                return;
            }
            long now = System.currentTimeMillis();
            for (SeatHold hold : active) {
                System.out.printf("%s | %s (%s) | Show: %s | Seats: %s | Rs. %.2f | %ds left%n",
                        hold.getHoldId(),
                        hold.getCustomerName(),
                        hold.getCustomerEmail(),
                        hold.getShowId(),
                        String.join(", ", hold.getSeatNumbers()),
                        hold.getTotalPrice(),
                        hold.remainingSecondsAt(now));
            }
            String releaseId = prompt.apply("Enter Hold ID to release (or press Enter to go back): ");
            if (releaseId != null && !releaseId.isBlank()) {
                if (seatHoldManager.releaseHoldById(releaseId)) {
                    System.out.println("Released seat hold " + releaseId + ".");
                } else {
                    System.out.println("Active hold not found.");
                }
            }
        } catch (IOException ex) {
            System.out.println("Could not inspect or clean up seat holds: " + ex.getMessage());
        }
    }

    private void manageAllBookings() {
        List<Booking> all = bookingManager.getAllBookings();
        if (all.isEmpty()) {
            System.out.println("No bookings found.");
            return;
        }
        for (Booking b : all) {
            System.out.printf("%s | %s (%s) | %s | %s | Seats: %s | Rs. %.2f | %s%n",
                    b.getBookingId(),
                    b.getCustomer().getName(),
                    b.getCustomer().getEmail(),
                    b.getShow().getMovie().getName(),
                    b.getShow().getShowId(),
                    ConsolePrinter.seatList(b),
                    b.getTotalPrice(),
                    b.isCancelled() ? "CANCELLED" : "CONFIRMED");
        }
        String cancelId = prompt.apply("Enter booking ID to cancel (or press Enter to go back): ");
        if (cancelId != null && !cancelId.isBlank()) {
            try {
                if (bookingManager.cancelById(cancelId)) {
                    System.out.println("Booking cancelled and seats released.");
                } else {
                    System.out.println("Active booking not found.");
                }
            } catch (IllegalStateException ex) {
                System.out.println("Cancellation failed: " + ex.getMessage());
            }
        }
    }

    private void csvMenu() {
        System.out.println("\n========== CSV IMPORT / EXPORT ==========");
        System.out.println("1. Export Bookings CSV\n2. Export Movies CSV\n3. Export Analytics Report CSV\n" +
                "4. Import Movies from CSV/DAT\n5. Migrate Local CSV (customers & bookings) into Active Storage\n6. Back");
        String choice = prompt.apply("Choose an option: ");
        if (choice == null || "6".equals(choice)) {
            return;
        }
        try {
            switch (choice) {
                case "1": {
                    Path target = pathOrDefault("Target file [exports/bookings_export.csv]: ", "exports/bookings_export.csv");
                    Path out = csvService.exportBookings(target, bookingManager.getAllBookings());
                    System.out.println("Exported bookings to " + out);
                    break;
                }
                case "2": {
                    Path target = pathOrDefault("Target file [exports/movies_export.csv]: ", "exports/movies_export.csv");
                    Path out = csvService.exportMovies(target, catalogManager.getMovies());
                    System.out.println("Exported movies to " + out);
                    break;
                }
                case "3": {
                    Path target = pathOrDefault("Target file [exports/revenue_report.csv]: ", "exports/revenue_report.csv");
                    Path out = csvService.exportReport(target, catalogManager.getShows(), bookingManager.getAllBookings(), reportService);
                    System.out.println("Exported analytics report to " + out);
                    break;
                }
                case "4": {
                    Path source = pathOrDefault("Source movie file [data/movies.dat]: ", "data/movies.dat");
                    CsvImportExportService.ImportResult res = csvService.importMovies(source, catalogManager);
                    System.out.printf("Movie import finished: %d imported, %d skipped (already exist).%n",
                            res.imported(), res.skipped());
                    for (String err : res.errors()) {
                        System.out.println("  Error: " + err);
                    }
                    break;
                }
                case "5": {
                    CsvImportExportService.SyncResult res = csvService.syncCsvDataToActiveStorage(
                            storageManager.getCustomersCsvPath(),
                            storageManager.getBookingsCsvPath(),
                            authManager,
                            catalogManager,
                            bookingManager
                    );
                    System.out.printf("Sync complete -> Users: %d imported, %d skipped | Bookings: %d imported, %d skipped.%n",
                            res.usersImported(), res.usersSkipped(), res.bookingsImported(), res.bookingsSkipped());
                    for (String err : res.errors()) {
                        System.out.println("  Warning: " + err);
                    }
                    break;
                }
                default:
                    System.out.println("Invalid option.");
            }
        } catch (IOException ex) {
            System.out.println("CSV operation failed: " + ex.getMessage());
        }
    }

    private void manageSnacks() {
        ConsolePrinter.printSnacks(snackManager.getAllSnacks(), true);
        System.out.println("1. Add Snack\n2. Update Snack / Availability\n3. Delete Snack\n4. Back");
        String choice = prompt.apply("Choose an option: ");
        if (choice == null || "4".equals(choice)) {
            return;
        }
        try {
            switch (choice) {
                case "1": {
                    String id = prompt.apply("Snack ID (blank to auto-generate): ");
                    String name = prompt.apply("Snack Name: ");
                    String category = prompt.apply("Category (Popcorn/Beverage/Combo/Snacks): ");
                    double price = Double.parseDouble(prompt.apply("Price (Rs.): "));
                    SnackItem created = snackManager.addSnack(id, name, category, price, true);
                    System.out.println("Added snack: " + created.getSnackId() + " - " + created.getName());
                    break;
                }
                case "2": {
                    String id = prompt.apply("Snack ID to update: ");
                    SnackItem existing = snackManager.findSnack(id);
                    if (existing == null) {
                        System.out.println("Snack not found.");
                        return;
                    }
                    String name = defaultIfBlank(prompt.apply("Name [" + existing.getName() + "]: "), existing.getName());
                    String category = defaultIfBlank(prompt.apply("Category [" + existing.getCategory() + "]: "), existing.getCategory());
                    String priceStr = defaultIfBlank(prompt.apply("Price [" + existing.getPrice() + "]: "), Double.toString(existing.getPrice()));
                    String availStr = defaultIfBlank(prompt.apply("Available (true/false) [" + existing.isAvailable() + "]: "), Boolean.toString(existing.isAvailable()));
                    SnackItem updated = snackManager.updateSnack(
                            id, name, category, Double.parseDouble(priceStr), Boolean.parseBoolean(availStr));
                    System.out.println("Updated snack: " + updated.getSnackId() + " - " + updated.getName());
                    break;
                }
                case "3": {
                    String id = prompt.apply("Snack ID to delete: ");
                    if (snackManager.deleteSnack(id, bookingManager.getAllBookings())) {
                        System.out.println("Deleted snack " + id + ".");
                    } else {
                        System.out.println("Snack not found.");
                    }
                    break;
                }
                default:
                    System.out.println("Invalid option.");
            }
        } catch (NumberFormatException ex) {
            System.out.println("Invalid numeric price.");
        } catch (IllegalArgumentException | IOException ex) {
            System.out.println("Snack operation failed: " + ex.getMessage());
        }
    }

    private Path pathOrDefault(String message, String fallback) {
        String raw = prompt.apply(message);
        return Paths.get(defaultIfBlank(raw, fallback));
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
