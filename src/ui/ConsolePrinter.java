package ui;

import manager.AuthManager;
import manager.BookingManager;
import manager.CatalogManager;
import manager.ReportService;
import model.Booking;
import model.BookingAddon;
import model.Cinema;
import model.Movie;
import model.Screen;
import model.Seat;
import model.SeatHold;
import model.Show;
import model.SnackItem;
import repository.PersistedSeat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Shared console formatting helpers for movies, shows, seats, bookings, and reports. */
public final class ConsolePrinter {
    private ConsolePrinter() { }

    public static void printMovies(List<Movie> movies) {
        System.out.println("\n========== AVAILABLE MOVIES ==========");
        if (movies.isEmpty()) {
            System.out.println("No movies available.");
            return;
        }
        for (Movie m : movies) {
            printMovie(m);
        }
    }

    public static void printMovie(Movie m) {
        System.out.printf("[%s] %s (%s) | Genre: %s | Duration: %d min | Rating: %.1f%n",
                m.getMovieId(), m.getName(), m.getLanguage(), m.getGenre(), m.getDuration(), m.getRating());
    }

    public static void printCinemas(List<Cinema> cinemas) {
        System.out.println("\n========== CINEMAS ==========");
        if (cinemas.isEmpty()) {
            System.out.println("No cinemas available.");
            return;
        }
        for (Cinema c : cinemas) {
            System.out.printf("[%s] %s (%s)%n", c.getCinemaId(), c.getName(), c.getLocation());
        }
    }

    public static void printScreens(List<Screen> screens) {
        System.out.println("\n========== SCREENS ==========");
        if (screens.isEmpty()) {
            System.out.println("No screens available.");
            return;
        }
        for (Screen s : screens) {
            System.out.printf("[%s] Seats: %d | Layout: %s%n", s.getScreenId(), s.getTotalSeats(), s.getSeatLayout());
        }
    }

    public static void printShows(List<Show> items) {
        System.out.println("\n========== AVAILABLE SHOWS ==========");
        if (items.isEmpty()) {
            System.out.println("No shows available.");
            return;
        }
        for (Show s : items) {
            long available = s.getSeats().stream().filter(Seat::isAvailable).count();
            System.out.printf("[%s] %s | Cinema: %s (%s) | Screen: %s | Date: %s | Time: %s | Available: %d/%d%n",
                    s.getShowId(), s.getMovie().getName(), s.getCinema().getName(), s.getCinema().getLocation(),
                    s.getScreen().getScreenId(), s.getDate(), s.getTime(), available, s.getSeats().size());
        }
    }

    public static void printSeats(Show show) {
        System.out.println("Seats for " + show.getShowId() + " (O = available, H = held, X = booked):");
        int columns = Integer.parseInt(show.getScreen().getSeatLayout().split("x")[1]);
        for (int i = 0; i < show.getSeats().size(); i++) {
            Seat seat = show.getSeats().get(i);
            String marker = seat.isBooked() ? "X" : (seat.isHeld() ? "H" : "O");
            System.out.printf("%s%s ", marker, seat.getSeatNumber());
            if ((i + 1) % columns == 0 || i == show.getSeats().size() - 1) {
                System.out.println();
            }
        }
    }

    public static void printSeatHold(SeatHold hold, Show show) {
        long remaining = hold.remainingSecondsAt(System.currentTimeMillis());
        String movieName = show != null ? show.getMovie().getName() : hold.getShowId();
        List<String> seatDetails = new ArrayList<>();
        for (PersistedSeat ps : hold.getSeats()) {
            seatDetails.add(ps.seatNumber + " (" + ps.seatType + ")");
        }
        System.out.printf("Hold ID: %s | Show: %s (%s) | Seats: %s | Total: Rs. %.2f | Expires in: %ds%n",
                hold.getHoldId(), hold.getShowId(), movieName,
                String.join(", ", seatDetails), hold.getTotalPrice(), remaining);
    }

    public static void printSnacks(List<SnackItem> snacks, boolean includeStatus) {
        System.out.println("\n========== SNACKS & CONCESSIONS ==========");
        if (snacks.isEmpty()) {
            System.out.println("No snacks available.");
            return;
        }
        for (SnackItem s : snacks) {
            if (includeStatus) {
                System.out.printf("[%s] %-34s | %-10s | Rs. %.2f | %s%n",
                        s.getSnackId(), s.getName(), s.getCategory(), s.getPrice(),
                        s.isAvailable() ? "AVAILABLE" : "UNAVAILABLE");
            } else {
                System.out.printf("[%s] %-34s | %-10s | Rs. %.2f%n",
                        s.getSnackId(), s.getName(), s.getCategory(), s.getPrice());
            }
        }
    }

    public static void printBooking(Booking b) {
        System.out.println("\n========== BOOKING RECORD ==========");
        System.out.println("Booking ID: " + b.getBookingId());
        System.out.println("Customer: " + b.getCustomer().getName() + " (" + b.getCustomer().getEmail() + ")");
        System.out.println("Movie: " + b.getShow().getMovie().getName());
        System.out.println("Cinema: " + b.getShow().getCinema().getName() + " (" + b.getShow().getCinema().getLocation() + ")");
        System.out.println("Date / Time: " + b.getShow().getDate() + " " + b.getShow().getTime());
        System.out.println("Seats:");
        for (Seat seat : b.getSeats()) {
            System.out.printf("  %s - %s - Rs. %.2f%n", seat.getSeatNumber(), seat.getSeatType(), seat.getPrice());
        }
        if (!b.getAddons().isEmpty()) {
            System.out.println("Snacks / Add-Ons:");
            for (BookingAddon addon : b.getAddons()) {
                System.out.printf("  %s x%d @ Rs. %.2f = Rs. %.2f%n",
                        addon.getSnackName(), addon.getQuantity(), addon.getUnitPrice(), addon.getSubtotal());
            }
        }
        System.out.printf("Total: Rs. %.2f (Tickets: Rs. %.2f, Snacks: Rs. %.2f)%nStatus: %s%n",
                b.getTotalPrice(), b.getSeatsSubtotal(), b.getAddonsTotal(),
                b.isCancelled() ? "CANCELLED" : "CONFIRMED");
    }

    public static String seatList(Booking b) {
        List<String> names = new ArrayList<>();
        for (Seat seat : b.getSeats()) {
            names.add(seat.getSeatNumber());
        }
        return String.join(", ", names);
    }

    public static void printReports(
            ReportService reportService,
            CatalogManager catalogManager,
            BookingManager bookingManager,
            AuthManager authManager) {
        List<Booking> allBookings = bookingManager.getAllBookings();
        ReportService.OverallSummary summary = reportService.overallSummary(
                allBookings, authManager.getAllCustomers().size());

        System.out.println("\n========== CINEBOOK ANALYTICS REPORT ==========");
        System.out.printf("Registered Customers: %d | Confirmed Bookings: %d | Cancelled: %d | Active Seats Sold: %d%n",
                summary.registeredCustomers(),
                summary.confirmedBookings(),
                summary.cancelledBookings(),
                summary.activeSeatsSold());
        System.out.printf("Revenue -> Tickets: Rs. %.2f | Snacks: Rs. %.2f | Total: Rs. %.2f%n",
                summary.ticketRevenue(),
                summary.snackRevenue(),
                summary.totalRevenue());

        System.out.println("\n--- Active Bookings & Revenue by Movie ---");
        Map<String, Long> byMovie = reportService.activeBookingsByMovie(allBookings);
        Map<String, Double> revByMovie = reportService.revenueByMovie(allBookings);
        if (byMovie.isEmpty()) {
            System.out.println("No active bookings yet.");
        } else {
            byMovie.forEach((movie, count) -> System.out.printf("  %-22s | Active Bookings: %d | Revenue: Rs. %.2f%n",
                    movie, count, revByMovie.getOrDefault(movie, 0.0)));
        }

        System.out.println("\n--- Snacks Sold ---");
        Map<String, Integer> snacksSold = reportService.snackUnitsSold(allBookings);
        if (snacksSold.isEmpty()) {
            System.out.println("No snack add-ons sold yet.");
        } else {
            snacksSold.forEach((snack, qty) -> System.out.printf("  %-34s | Units Sold: %d%n", snack, qty));
        }

        System.out.println("\n--- Show Occupancy ---");
        for (ReportService.ShowOccupancyRow row : reportService.showOccupancySummaries(catalogManager.getShows(), allBookings)) {
            System.out.printf("  [%s] %-16s | %-18s | %s | %d/%d (%.1f%%) | Bookings: %d | Rs. %.2f%n",
                    row.showId(), row.movieName(), row.cinemaLabel(), row.dateTime(),
                    row.bookedSeats(), row.totalSeats(), row.occupancyPercent(),
                    row.activeBookings(), row.revenue());
        }
    }
}
