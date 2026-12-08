package manager;

import model.Booking;
import model.Customer;
import model.Movie;
import model.Seat;
import model.Show;
import model.User;
import repository.PersistedBooking;
import util.CsvUtil;
import util.FileBookingRepository;
import util.FileCustomerRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Imports catalog/CSV records into active storage and exports CSV reports. */
public class CsvImportExportService {
    private static final String BOOKINGS_HEADER = "booking_id,customer_id,customer_name,customer_email,movie_id,movie_name," +
            "cinema_id,cinema_name,show_id,show_date,show_time,total_price,booked_at,cancelled,seats,addons";
    private static final String MOVIES_HEADER = "movie_id,name,genre,language,duration,rating";
    private static final String REPORT_HEADER = "show_id,movie_name,cinema,date_time,booked_seats,total_seats,occupancy_pct,active_bookings,revenue";

    public Path exportBookings(Path target, List<Booking> bookings) throws IOException {
        Path normalized = target.toAbsolutePath().normalize();
        StringBuilder sb = new StringBuilder(BOOKINGS_HEADER).append(System.lineSeparator());
        for (Booking b : bookings) {
            List<String> seats = new ArrayList<>();
            for (Seat s : b.getSeats()) {
                seats.add(s.getSeatNumber() + ":" + s.getSeatType().name() + ":" + s.getPrice());
            }
            sb.append(CsvUtil.toRow(
                    b.getBookingId(),
                    b.getCustomer().getUserId(),
                    b.getCustomer().getName(),
                    b.getCustomer().getEmail(),
                    b.getShow().getMovie().getMovieId(),
                    b.getShow().getMovie().getName(),
                    b.getShow().getCinema().getCinemaId(),
                    b.getShow().getCinema().getName(),
                    b.getShow().getShowId(),
                    b.getShow().getDate(),
                    b.getShow().getTime(),
                    Double.toString(b.getTotalPrice()),
                    b.getBookedAt().toString(),
                    Boolean.toString(b.isCancelled()),
                    String.join(";", seats),
                    FileBookingRepository.encodeAddons(b.getAddons())
            )).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(normalized, sb.toString(), "export-bookings-");
        return normalized;
    }

    public Path exportMovies(Path target, List<Movie> movies) throws IOException {
        Path normalized = target.toAbsolutePath().normalize();
        StringBuilder sb = new StringBuilder(MOVIES_HEADER).append(System.lineSeparator());
        for (Movie m : movies) {
            sb.append(CsvUtil.toRow(
                    m.getMovieId(),
                    m.getName(),
                    m.getGenre(),
                    m.getLanguage(),
                    Integer.toString(m.getDuration()),
                    Double.toString(m.getRating())
            )).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(normalized, sb.toString(), "export-movies-");
        return normalized;
    }

    public Path exportReport(Path target, List<Show> shows, List<Booking> bookings, ReportService reportService)
            throws IOException {
        Path normalized = target.toAbsolutePath().normalize();
        List<ReportService.ShowOccupancyRow> rows = reportService.showOccupancySummaries(shows, bookings);
        StringBuilder sb = new StringBuilder(REPORT_HEADER).append(System.lineSeparator());
        for (ReportService.ShowOccupancyRow row : rows) {
            sb.append(CsvUtil.toRow(
                    row.showId(),
                    row.movieName(),
                    row.cinemaLabel(),
                    row.dateTime(),
                    Integer.toString(row.bookedSeats()),
                    Integer.toString(row.totalSeats()),
                    String.format(java.util.Locale.ROOT, "%.1f", row.occupancyPercent()),
                    Long.toString(row.activeBookings()),
                    String.format(java.util.Locale.ROOT, "%.2f", row.revenue())
            )).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(normalized, sb.toString(), "export-report-");
        return normalized;
    }

    /** Imports movies from either CSV (with optional header) or pipe-delimited .dat lines. */
    public ImportResult importMovies(Path source, CatalogManager catalogManager) throws IOException {
        Path normalized = source.toAbsolutePath().normalize();
        if (!Files.isRegularFile(normalized)) {
            throw new IOException("Import file not found: " + normalized);
        }
        List<String> lines = Files.readAllLines(normalized, StandardCharsets.UTF_8);
        int imported = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) {
                continue;
            }
            if (i == 0 && line.toLowerCase(java.util.Locale.ROOT).startsWith("movie_id,")) {
                continue;
            }
            try {
                List<String> fields = line.contains("|") && !line.contains(",")
                        ? List.of(line.split("\\|", -1))
                        : CsvUtil.parseLine(line);
                if (fields.size() != 6) {
                    errors.add("Line " + (i + 1) + ": expected 6 fields.");
                    continue;
                }
                String movieId = fields.get(0).trim();
                if (catalogManager.findMovie(movieId) != null) {
                    skipped++;
                    continue;
                }
                catalogManager.addMovie(
                        movieId,
                        fields.get(1).trim(),
                        fields.get(2).trim(),
                        fields.get(3).trim(),
                        Integer.parseInt(fields.get(4).trim()),
                        Double.parseDouble(fields.get(5).trim())
                );
                imported++;
            } catch (RuntimeException | IOException ex) {
                errors.add("Line " + (i + 1) + ": " + ex.getMessage());
            }
        }
        return new ImportResult(imported, skipped, errors);
    }

    /** Migrates existing CSV users and bookings into the active storage repository (e.g., MySQL JDBC). */
    public SyncResult syncCsvDataToActiveStorage(
            Path customersCsv,
            Path bookingsCsv,
            AuthManager authManager,
            CatalogManager catalogManager,
            BookingManager bookingManager) throws IOException {
        int usersImported = 0;
        int usersSkipped = 0;
        if (Files.isRegularFile(customersCsv)) {
            FileCustomerRepository csvUsers = new FileCustomerRepository(customersCsv);
            for (User u : csvUsers.loadAll()) {
                if (authManager.importUserIfAbsent(u)) {
                    usersImported++;
                } else {
                    usersSkipped++;
                }
            }
        }

        int bookingsImported = 0;
        int bookingsSkipped = 0;
        List<String> errors = new ArrayList<>();
        if (Files.isRegularFile(bookingsCsv)) {
            FileBookingRepository csvBookings = new FileBookingRepository(bookingsCsv);
            for (PersistedBooking pb : csvBookings.loadAll()) {
                User user = authManager.findByEmail(pb.customerEmail);
                Customer customer = user instanceof Customer c ? c : authManager.getCustomersById().get(pb.customerId);
                Show show = catalogManager.findShow(pb.showId);
                if (customer == null || show == null) {
                    errors.add("Booking " + pb.bookingId + ": missing customer or show.");
                    continue;
                }
                try {
                    if (bookingManager.importPersistedBookingIfMissing(pb, customer, show)) {
                        bookingsImported++;
                    } else {
                        bookingsSkipped++;
                    }
                } catch (IOException ex) {
                    errors.add("Booking " + pb.bookingId + ": " + ex.getMessage());
                }
            }
        }
        return new SyncResult(usersImported, usersSkipped, bookingsImported, bookingsSkipped, errors);
    }

    public record ImportResult(int imported, int skipped, List<String> errors) { }

    public record SyncResult(
            int usersImported,
            int usersSkipped,
            int bookingsImported,
            int bookingsSkipped,
            List<String> errors) {
    }
}
