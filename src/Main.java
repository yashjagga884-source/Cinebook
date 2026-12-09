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
import model.SeatHold;
import model.Show;
import model.User;
import ui.AdminMenuHandler;
import ui.ConsolePrinter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

/** Console entry point for CineBook (MySQL JDBC with automatic CSV fallback). */
public class Main {
    private static final Scanner scanner = new Scanner(System.in);

    private static StorageManager storageManager;
    private static AuthManager authManager;
    private static CatalogManager catalogManager;
    private static BookingManager bookingManager;
    private static ReportService reportService;
    private static CsvImportExportService csvService;
    private static SeatHoldManager seatHoldManager;
    private static SnackManager snackManager;
    private static AdminMenuHandler adminMenuHandler;

    public static void main(String[] args) {
        if (!initializeApplication()) {
            return;
        }
        try {
            while (true) {
                System.out.println("\n========== CINEBOOK ==========");
                System.out.println("Storage: " + storageManager.getBackendSummary());
                System.out.println("1. Register (Customer)\n2. Login (Customer / Admin)\n3. Storage Status\n4. Exit");
                String choice = prompt("Choose an option: ");
                if (choice == null) {
                    return;
                }
                switch (choice) {
                    case "1": register(); break;
                    case "2": login(); break;
                    case "3": printStorageStatus(); break;
                    case "4": System.out.println("Goodbye!"); return;
                    default: System.out.println("Invalid option.");
                }
            }
        } finally {
            if (seatHoldManager != null) {
                seatHoldManager.close();
            }
        }
    }

    private static boolean initializeApplication() {
        try {
            storageManager = StorageManager.initialize();
            System.out.println("Storage mode: " + storageManager.getBackendSummary());
            if (!storageManager.isUsingJdbc() && storageManager.getFallbackReason() != null) {
                System.out.println("JDBC notice: " + storageManager.getFallbackReason());
            }

            authManager = new AuthManager(storageManager.getUserRepository());
            authManager.loadUsers();

            catalogManager = new CatalogManager(storageManager.getCatalogRepository());
            catalogManager.loadOrSeedSampleData();

            bookingManager = new BookingManager(storageManager.getBookingRepository());
            int restored = bookingManager.restoreBookings(
                    authManager.getCustomersById(),
                    catalogManager.getShowsById()
            );

            seatHoldManager = new SeatHoldManager(storageManager.getSeatHoldRepository());
            int restoredHolds = seatHoldManager.restoreHolds(catalogManager.getShowsById());
            seatHoldManager.startCleanupScheduler(SeatHoldManager.DEFAULT_CLEANUP_INTERVAL);
            System.out.println("Restored " + restored + " booking record(s) and "
                    + restoredHolds + " active seat hold(s) from storage.");

            snackManager = new SnackManager(storageManager.getSnackRepository());
            snackManager.loadOrSeedSampleSnacks();

            reportService = new ReportService();
            csvService = new CsvImportExportService();
            adminMenuHandler = new AdminMenuHandler(
                    storageManager, authManager, catalogManager, bookingManager,
                    reportService, csvService, seatHoldManager, snackManager, Main::prompt
            );
            return true;
        } catch (IOException ex) {
            System.out.println("Fatal startup error: " + ex.getMessage());
            return false;
        }
    }

    private static void printStorageStatus() {
        System.out.println("\n========== STORAGE STATUS ==========");
        System.out.println("Active Backend: " + (storageManager.isUsingJdbc() ? "MySQL JDBC" : "CSV Fallback"));
        System.out.println("Details: " + storageManager.getBackendSummary());
        if (!storageManager.isUsingJdbc() && storageManager.getFallbackReason() != null) {
            System.out.println("Fallback reason: " + storageManager.getFallbackReason());
            System.out.println("To enable MySQL JDBC, copy config/db.properties.example to config/db.properties or set CINEBOOK_DB_URL / CINEBOOK_DB_USER / CINEBOOK_DB_PASSWORD.");
        }
    }

    private static void register() {
        System.out.println("\n========== CUSTOMER REGISTRATION ==========");
        String name = prompt("Name: ");
        String email = prompt("Email: ");
        String password = prompt("Password: ");
        if (name == null || email == null || password == null) {
            return;
        }
        try {
            authManager.registerCustomer(name, email, password);
            System.out.println("Registration successful. You can now log in.");
        } catch (IllegalArgumentException | IOException ex) {
            System.out.println("Registration failed: " + ex.getMessage());
        }
    }

    private static void login() {
        String email = prompt("Email: ");
        String password = prompt("Password: ");
        if (email == null || password == null) {
            return;
        }
        User user = authManager.authenticate(email, password);
        if (user == null) {
            System.out.println("Invalid email or password.");
            return;
        }
        System.out.println("Welcome, " + user.getName() + " (" + user.getRole() + ")!");
        if (user instanceof Admin admin) {
            adminMenuHandler.run(admin);
        } else if (user instanceof Customer customer) {
            customerMenu(customer);
        }
    }

    private static void customerMenu(Customer customer) {
        while (true) {
            System.out.println("\n========== CUSTOMER MENU ==========");
            System.out.println("1. Browse Movies\n2. Search Movies\n3. View Shows\n4. Book Tickets\n" +
                    "5. My Bookings\n6. Cancel Booking\n7. My Seat Holds (Confirm / Release)\n" +
                    "8. Snacks & Concessions Menu\n9. Logout");
            String choice = prompt("Choose an option: ");
            if (choice == null) {
                return;
            }
            switch (choice) {
                case "1": ConsolePrinter.printMovies(catalogManager.getMovies()); break;
                case "2": searchMovies(); break;
                case "3": ConsolePrinter.printShows(catalogManager.getShows()); break;
                case "4": bookTickets(customer); break;
                case "5": showBookings(customer); break;
                case "6": cancelBooking(customer); break;
                case "7": manageCustomerHolds(customer); break;
                case "8": ConsolePrinter.printSnacks(snackManager.getAvailableSnacks(), false); break;
                case "9": System.out.println("Logged out."); return;
                default: System.out.println("Invalid option.");
            }
        }
    }

    private static void searchMovies() {
        String query = prompt("Enter movie name, genre, or language: ");
        if (query == null || query.isBlank()) {
            System.out.println("Enter a movie name, genre, or language to search.");
            return;
        }
        List<Movie> matches = catalogManager.searchMovies(query);
        if (matches.isEmpty()) {
            System.out.println("No movies found matching: " + query);
        } else {
            matches.forEach(ConsolePrinter::printMovie);
        }
    }

    private static void bookTickets(Customer customer) {
        ConsolePrinter.printMovies(catalogManager.getMovies());
        String movieId = prompt("Select movie ID: ");
        if (movieId == null) return;
        Movie movie = catalogManager.findMovie(movieId);
        if (movie == null) {
            System.out.println("Movie not found.");
            return;
        }

        List<Show> movieShows = new ArrayList<>();
        for (Show s : catalogManager.getShows()) {
            if (s.getMovie().getMovieId().equalsIgnoreCase(movie.getMovieId())) {
                movieShows.add(s);
            }
        }
        if (movieShows.isEmpty()) {
            System.out.println("No shows scheduled for " + movie.getName() + ".");
            return;
        }

        Set<String> cinemaIds = new LinkedHashSet<>();
        for (Show s : movieShows) {
            cinemaIds.add(s.getCinema().getCinemaId());
        }
        System.out.println("\nCinemas showing " + movie.getName() + ":");
        for (Show s : movieShows) {
            if (cinemaIds.remove(s.getCinema().getCinemaId())) {
                System.out.printf("[%s] %s (%s)%n",
                        s.getCinema().getCinemaId(), s.getCinema().getName(), s.getCinema().getLocation());
            }
        }

        String cinemaId = prompt("Select cinema ID: ");
        if (cinemaId == null) return;
        List<Show> cinemaShows = new ArrayList<>();
        for (Show s : movieShows) {
            if (s.getCinema().getCinemaId().equalsIgnoreCase(cinemaId.trim())) {
                cinemaShows.add(s);
            }
        }
        if (cinemaShows.isEmpty()) {
            System.out.println("No shows for that cinema and movie.");
            return;
        }

        ConsolePrinter.printShows(cinemaShows);
        String showId = prompt("Select show ID: ");
        if (showId == null) return;
        Show show = null;
        for (Show s : cinemaShows) {
            if (s.getShowId().equalsIgnoreCase(showId.trim())) {
                show = s;
                break;
            }
        }
        if (show == null) {
            System.out.println("Show not found.");
            return;
        }

        try {
            seatHoldManager.cleanupExpiredHolds();
        } catch (IOException ex) {
            System.out.println("Warning: could not refresh expired holds: " + ex.getMessage());
        }
        ConsolePrinter.printSeats(show);
        String input = prompt("Enter seat numbers separated by commas (for example A1,A2): ");
        if (input == null) return;
        List<String> seatNumbers = Arrays.asList(input.split(","));
        try {
            SeatHold hold = seatHoldManager.holdSeats(customer, show, seatNumbers);
            System.out.println("\n========== SEATS TEMPORARILY HELD ==========");
            ConsolePrinter.printSeatHold(hold, show);
            System.out.println("1. Confirm Booking Now\n2. Keep Temporary Hold (Confirm Later)\n3. Release Hold");
            String decision = prompt("Choose an option [1]: ");
            if (decision == null || decision.isBlank() || "1".equals(decision)) {
                confirmHoldWithAddons(customer, hold.getHoldId(), show);
            } else if ("3".equals(decision)) {
                seatHoldManager.releaseHold(customer, hold.getHoldId());
                System.out.println("Temporary seat hold released. Seats are available again.");
            } else {
                System.out.println("Temporary hold " + hold.getHoldId()
                        + " kept active. Use Customer Menu option 7 before it expires.");
            }
        } catch (IllegalArgumentException | IOException ex) {
            System.out.println("Booking failed: " + ex.getMessage());
        }
    }

    private static void manageCustomerHolds(Customer customer) {
        try {
            List<SeatHold> holds = seatHoldManager.getCustomerHolds(customer);
            if (holds.isEmpty()) {
                System.out.println("You have no active seat holds.");
                return;
            }
            System.out.println("\n========== YOUR ACTIVE SEAT HOLDS ==========");
            for (SeatHold hold : holds) {
                ConsolePrinter.printSeatHold(hold, catalogManager.findShow(hold.getShowId()));
            }
            String holdId = prompt("Enter Hold ID to confirm/release (or press Enter to go back): ");
            if (holdId == null || holdId.isBlank()) {
                return;
            }
            String action = prompt("Type C to Confirm booking or R to Release hold: ");
            if ("C".equalsIgnoreCase(action)) {
                confirmHoldWithAddons(customer, holdId, null);
            } else if ("R".equalsIgnoreCase(action)) {
                if (seatHoldManager.releaseHold(customer, holdId)) {
                    System.out.println("Hold released. Seats are available again.");
                } else {
                    System.out.println("Active hold not found.");
                }
            } else {
                System.out.println("No changes made.");
            }
        } catch (IllegalArgumentException | IOException ex) {
            System.out.println("Seat hold operation failed: " + ex.getMessage());
        }
    }

    private static void confirmHoldWithAddons(Customer customer, String holdId, Show show) throws IOException {
        List<BookingAddon> addons = promptForSnackAddons();
        Booking booking = seatHoldManager.confirmHold(customer, holdId, bookingManager, show, addons);
        ConsolePrinter.printBooking(booking);
        if (bookingManager.usesPersistence()) {
            System.out.println("Persistence save and reload verified ("
                    + (storageManager.isUsingJdbc() ? "MySQL JDBC" : "CSV") + ").");
        }
    }

    private static List<BookingAddon> promptForSnackAddons() {
        List<model.SnackItem> available = snackManager.getAvailableSnacks();
        if (available.isEmpty()) {
            return List.of();
        }
        String wantSnacks = prompt("Add snacks/concessions before checkout? (y/N): ");
        if (wantSnacks == null || !wantSnacks.trim().equalsIgnoreCase("y")) {
            return List.of();
        }
        ConsolePrinter.printSnacks(available, false);
        while (true) {
            String selection = prompt("Enter snack codes with quantities (e.g. SNK001:2,SNK003) or Enter to skip: ");
            if (selection == null || selection.isBlank()) {
                return List.of();
            }
            try {
                return snackManager.parseAddonSelections(selection);
            } catch (IllegalArgumentException ex) {
                System.out.println("Invalid snack selection: " + ex.getMessage());
            }
        }
    }

    private static void showBookings(Customer customer) {
        List<Booking> bookings = bookingManager.getBookings(customer);
        if (bookings.isEmpty()) {
            System.out.println("You have no bookings.");
            return;
        }
        for (Booking booking : bookings) {
            ConsolePrinter.printBooking(booking);
        }
    }

    private static void cancelBooking(Customer customer) {
        List<Booking> active = new ArrayList<>();
        for (Booking b : bookingManager.getBookings(customer)) {
            if (!b.isCancelled()) {
                active.add(b);
            }
        }
        if (active.isEmpty()) {
            System.out.println("You have no active bookings to cancel.");
            return;
        }
        for (Booking b : active) {
            System.out.printf("%s | %s | %s | Seats: %s | Rs. %.2f%n",
                    b.getBookingId(), b.getShow().getMovie().getName(),
                    b.getShow().getDate(), ConsolePrinter.seatList(b), b.getTotalPrice());
        }
        String id = prompt("Enter booking ID to cancel (or press Enter to go back): ");
        if (id == null || id.isBlank()) {
            return;
        }
        try {
            if (bookingManager.cancel(customer, id)) {
                System.out.println("Booking cancelled and persisted. Its seats are available again.");
            } else {
                System.out.println("Active booking not found.");
            }
        } catch (IllegalStateException ex) {
            System.out.println("Cancellation failed: " + ex.getMessage());
        }
    }

    private static String prompt(String message) {
        System.out.print(message);
        if (!scanner.hasNextLine()) {
            return null;
        }
        return scanner.nextLine().trim();
    }
}
