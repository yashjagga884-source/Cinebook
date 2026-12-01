package util;

import model.Booking;
import model.BookingAddon;
import model.Seat;
import repository.BookingRepository;
import repository.PersistedAddon;
import repository.PersistedBooking;
import repository.PersistedSeat;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** UTF-8 CSV persistence for bookings using atomic temp-file replacement. */
public class FileBookingRepository implements BookingRepository {
    private static final String HEADER = "booking_id,customer_id,customer_name,customer_email,movie_id,movie_name," +
            "cinema_id,cinema_name,show_id,show_date,show_time,total_price,booked_at,cancelled,seats,addons";
    private final Path file;

    public FileBookingRepository(Path file) throws IOException {
        this.file = CsvUtil.ensureCsvWithHeader(file, HEADER);
    }

    @Override
    public synchronized void save(Booking booking) throws IOException {
        List<PersistedBooking> existing = loadAll();
        Set<String> targetSeats = new HashSet<>();
        for (Seat seat : booking.getSeats()) {
            targetSeats.add(seat.getSeatNumber().toUpperCase(Locale.ROOT));
        }
        for (PersistedBooking current : existing) {
            if (current.bookingId.equalsIgnoreCase(booking.getBookingId())) {
                throw new IOException("Booking ID already exists in the CSV file.");
            }
            if (!current.cancelled && current.showId.equalsIgnoreCase(booking.getShow().getShowId())) {
                for (PersistedSeat ps : current.seats) {
                    if (targetSeats.contains(ps.seatNumber.toUpperCase(Locale.ROOT))) {
                        throw new IOException("Seat " + ps.seatNumber + " is already actively booked in the CSV file.");
                    }
                }
            }
        }
        String row = toCsvRow(booking);
        String oldContent = Files.readString(file, StandardCharsets.UTF_8);
        String separator = oldContent.endsWith("\n") || oldContent.endsWith("\r") ? "" : System.lineSeparator();
        String newContent = oldContent + separator + row + System.lineSeparator();
        CsvUtil.atomicWriteString(file, newContent, "bookings-");
    }

    @Override
    public synchronized boolean cancel(String bookingId) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty()) {
            return false;
        }
        boolean updated = false;
        List<String> output = new ArrayList<>();
        output.add(HEADER);
        for (int lineNumber = 1; lineNumber < lines.size(); lineNumber++) {
            String line = lines.get(lineNumber);
            if (line.isBlank()) {
                continue;
            }
            List<String> fields = parseBookingLine(line, lineNumber + 1);
            if (fields.get(0).equalsIgnoreCase(bookingId) && !Boolean.parseBoolean(fields.get(13))) {
                fields.set(13, "true");
                updated = true;
                output.add(CsvUtil.toRow(fields));
            } else {
                output.add(CsvUtil.toRow(fields));
            }
        }
        if (!updated) {
            return false;
        }
        StringBuilder content = new StringBuilder();
        for (String row : output) {
            content.append(row).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(file, content.toString(), "bookings-");
        return true;
    }

    @Override
    public synchronized PersistedBooking findById(String bookingId) throws IOException {
        for (PersistedBooking booking : loadAll()) {
            if (booking.bookingId.equalsIgnoreCase(bookingId)) {
                return booking;
            }
        }
        return null;
    }

    @Override
    public synchronized List<PersistedBooking> loadAll() throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<PersistedBooking> result = new ArrayList<>();
        for (int lineNumber = 1; lineNumber < lines.size(); lineNumber++) {
            String line = lines.get(lineNumber);
            if (line.isBlank()) {
                continue;
            }
            List<String> fields = parseBookingLine(line, lineNumber + 1);
            result.add(toPersistedBooking(fields, lineNumber + 1));
        }
        return result;
    }

    private List<String> parseBookingLine(String line, int displayLineNumber) throws IOException {
        List<String> fields;
        try {
            fields = CsvUtil.parseLine(line);
        } catch (IllegalArgumentException ex) {
            throw new IOException("Malformed CSV at line " + displayLineNumber + ".", ex);
        }
        if (fields.size() != 15 && fields.size() != 16) {
            throw new IOException("Expected 15 or 16 CSV fields at line " + displayLineNumber + ".");
        }
        if (fields.size() == 15) {
            fields.add("");
        }
        return fields;
    }

    private String toCsvRow(Booking booking) {
        List<String> fields = new ArrayList<>();
        fields.add(booking.getBookingId());
        fields.add(booking.getCustomer().getUserId());
        fields.add(booking.getCustomer().getName());
        fields.add(booking.getCustomer().getEmail());
        fields.add(booking.getShow().getMovie().getMovieId());
        fields.add(booking.getShow().getMovie().getName());
        fields.add(booking.getShow().getCinema().getCinemaId());
        fields.add(booking.getShow().getCinema().getName());
        fields.add(booking.getShow().getShowId());
        fields.add(booking.getShow().getDate());
        fields.add(booking.getShow().getTime());
        fields.add(Double.toString(booking.getTotalPrice()));
        fields.add(booking.getBookedAt().toString());
        fields.add(Boolean.toString(booking.isCancelled()));
        List<String> seats = new ArrayList<>();
        for (Seat seat : booking.getSeats()) {
            seats.add(seat.getSeatNumber() + ":" + seat.getSeatType().name() + ":" + seat.getPrice());
        }
        fields.add(String.join(";", seats));
        fields.add(encodeAddons(booking.getAddons()));
        return CsvUtil.toRow(fields);
    }

    public static String encodeAddons(List<BookingAddon> addons) {
        if (addons == null || addons.isEmpty()) {
            return "";
        }
        List<String> tokens = new ArrayList<>(addons.size());
        for (BookingAddon addon : addons) {
            String safeName = URLEncoder.encode(addon.getSnackName(), StandardCharsets.UTF_8);
            tokens.add(addon.getSnackId() + ":" + safeName + ":" + addon.getUnitPrice() + ":" + addon.getQuantity());
        }
        return String.join(";", tokens);
    }

    private PersistedBooking toPersistedBooking(List<String> f, int lineNumber) throws IOException {
        try {
            List<PersistedSeat> seats = new ArrayList<>();
            if (!f.get(14).isEmpty()) {
                for (String entry : f.get(14).split(";")) {
                    String[] seat = entry.split(":", -1);
                    if (seat.length != 3) {
                        throw new IllegalArgumentException("Invalid seat encoding.");
                    }
                    seats.add(new PersistedSeat(seat[0], seat[1], Double.parseDouble(seat[2])));
                }
            }
            List<PersistedAddon> addons = new ArrayList<>();
            if (f.size() >= 16 && !f.get(15).isEmpty()) {
                for (String entry : f.get(15).split(";")) {
                    String[] parts = entry.split(":", -1);
                    if (parts.length != 4) {
                        throw new IllegalArgumentException("Invalid addon encoding.");
                    }
                    String name = URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
                    addons.add(new PersistedAddon(
                            parts[0], name, Double.parseDouble(parts[2]), Integer.parseInt(parts[3])
                    ));
                }
            }
            return new PersistedBooking(
                    f.get(0), f.get(1), f.get(2), f.get(3),
                    f.get(4), f.get(5), f.get(6), f.get(7),
                    f.get(8), f.get(9), f.get(10),
                    Double.parseDouble(f.get(11)),
                    f.get(12),
                    Boolean.parseBoolean(f.get(13)),
                    seats,
                    addons
            );
        } catch (RuntimeException ex) {
            throw new IOException("Invalid booking data at CSV line " + lineNumber + ".", ex);
        }
    }
}
