package manager;

import model.Booking;
import model.BookingAddon;
import model.Customer;
import model.Seat;
import model.SeatType;
import model.Show;
import repository.BookingRepository;
import repository.PersistedAddon;
import repository.PersistedBooking;
import repository.PersistedSeat;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Manages ticket booking, startup restoration, seat verification, and cancellation. */
public class BookingManager {
    private final List<Booking> bookings = new ArrayList<>();
    private final BookingRepository repository;

    public BookingManager() {
        this(null);
    }

    public BookingManager(BookingRepository repository) {
        this.repository = repository;
    }

    /** Restores persisted bookings on startup and reserves seats for active bookings. */
    public synchronized int restoreBookings(Map<String, Customer> customersById, Map<String, Show> showsById)
            throws IOException {
        if (repository == null) {
            return 0;
        }
        bookings.clear();
        for (Show show : showsById.values()) {
            for (Seat seat : show.getSeats()) {
                seat.setBooked(false);
            }
        }
        List<PersistedBooking> persisted = repository.loadAll();
        int restoredCount = 0;
        for (PersistedBooking pb : persisted) {
            Show show = showsById.get(pb.showId);
            if (show == null) {
                continue;
            }
            Customer customer = customersById.get(pb.customerId);
            if (customer == null) {
                customer = new Customer(pb.customerId, pb.customerName, pb.customerEmail, "");
            }
            Booking booking = toDomainBooking(pb, customer, show);
            bookings.add(booking);
            customer.addBooking(booking);
            if (!pb.cancelled) {
                for (Seat seat : booking.getSeats()) {
                    seat.setBooked(true);
                }
            }
            restoredCount++;
        }
        return restoredCount;
    }

    public synchronized Booking book(Customer customer, Show show, List<String> seatNumbers) {
        return book(customer, show, seatNumbers, List.of());
    }

    public synchronized Booking book(
            Customer customer, Show show, List<String> seatNumbers, List<BookingAddon> addons) {
        return bookInternal(customer, show, seatNumbers, addons, false);
    }

    /** Atomically converts actively held seats into a confirmed booking without releasing the hold lock gap. */
    public synchronized Booking bookFromHold(Customer customer, Show show, List<String> seatNumbers) {
        return bookFromHold(customer, show, seatNumbers, List.of());
    }

    public synchronized Booking bookFromHold(
            Customer customer, Show show, List<String> seatNumbers, List<BookingAddon> addons) {
        return bookInternal(customer, show, seatNumbers, addons, true);
    }

    private Booking bookInternal(
            Customer customer, Show show, List<String> seatNumbers, List<BookingAddon> addons, boolean fromHold) {
        if (customer == null) throw new IllegalArgumentException("Customer is required.");
        if (show == null) throw new IllegalArgumentException("Show is required.");
        if (seatNumbers == null || seatNumbers.isEmpty()) throw new IllegalArgumentException("Select at least one seat.");

        Set<String> requested = new LinkedHashSet<>();
        for (String number : seatNumbers) {
            String normalized = number.trim().toUpperCase(Locale.ROOT);
            if (normalized.isEmpty() || !requested.add(normalized)) {
                throw new IllegalArgumentException("Seat selection is empty or contains duplicates.");
            }
        }

        List<Seat> selected = new ArrayList<>();
        for (String number : requested) {
            Seat seat = show.getSeats().stream()
                    .filter(s -> s.getSeatNumber().equalsIgnoreCase(number))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Seat " + number + " does not exist."));
            if (seat.isBooked()) {
                throw new IllegalArgumentException("Seat " + number + " is already booked.");
            }
            if (!fromHold && seat.isHeld()) {
                throw new IllegalArgumentException("Seat " + number + " is temporarily held.");
            }
            if (fromHold && !seat.isHeld()) {
                throw new IllegalArgumentException("Seat " + number + " is no longer held.");
            }
            selected.add(seat);
        }

        List<BookingAddon> safeAddons = addons == null ? List.of() : new ArrayList<>(addons);
        selected.forEach(seat -> seat.setBooked(true));
        Booking booking = new Booking(
                "CB-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT),
                customer,
                show,
                selected,
                safeAddons
        );

        if (repository != null) {
            try {
                repository.save(booking);
                PersistedBooking restored = repository.findById(booking.getBookingId());
                if (restored == null
                        || !restored.bookingId.equals(booking.getBookingId())
                        || restored.seats.size() != booking.getSeats().size()
                        || restored.addons.size() != booking.getAddons().size()
                        || Math.abs(restored.totalPrice - booking.getTotalPrice()) > 0.001) {
                    throw new IOException("Saved booking did not match its storage reload.");
                }
            } catch (IOException ex) {
                selected.forEach(seat -> {
                    seat.setBooked(false);
                    if (fromHold) {
                        seat.setHeld(true);
                    }
                });
                throw new IllegalArgumentException("Could not save and verify booking: " + ex.getMessage(), ex);
            }
        }

        bookings.add(booking);
        customer.addBooking(booking);
        return booking;
    }

    public synchronized boolean cancel(Customer customer, String bookingId) {
        if (customer == null || bookingId == null || bookingId.isBlank()) {
            return false;
        }
        Optional<Booking> match = customer.getBookings().stream()
                .filter(b -> b.getBookingId().equalsIgnoreCase(bookingId.trim()) && !b.isCancelled())
                .findFirst();
        if (match.isEmpty()) {
            return false;
        }
        return cancelBookingInternal(match.get());
    }

    public synchronized boolean cancelById(String bookingId) {
        if (bookingId == null || bookingId.isBlank()) {
            return false;
        }
        Optional<Booking> match = bookings.stream()
                .filter(b -> b.getBookingId().equalsIgnoreCase(bookingId.trim()) && !b.isCancelled())
                .findFirst();
        if (match.isEmpty()) {
            return false;
        }
        return cancelBookingInternal(match.get());
    }

    private boolean cancelBookingInternal(Booking booking) {
        if (repository != null) {
            try {
                boolean updated = repository.cancel(booking.getBookingId());
                if (!updated) {
                    return false;
                }
            } catch (IOException ex) {
                throw new IllegalStateException("Could not persist cancellation: " + ex.getMessage(), ex);
            }
        }
        booking.getSeats().forEach(seat -> seat.setBooked(false));
        booking.cancel();
        return true;
    }

    public synchronized boolean importPersistedBookingIfMissing(
            PersistedBooking pb, Customer customer, Show show) throws IOException {
        boolean alreadyLoaded = bookings.stream()
                .anyMatch(b -> b.getBookingId().equalsIgnoreCase(pb.bookingId));
        if (alreadyLoaded) {
            return false;
        }
        if (repository != null && repository.findById(pb.bookingId) != null) {
            return false;
        }
        Booking booking = toDomainBooking(pb, customer, show);
        if (!booking.isCancelled()) {
            for (Seat seat : booking.getSeats()) {
                if (seat.isBooked()) {
                    throw new IOException("Seat " + seat.getSeatNumber() + " on show "
                            + show.getShowId() + " is already booked.");
                }
            }
        }
        if (repository != null) {
            repository.save(booking);
        }
        if (!booking.isCancelled()) {
            booking.getSeats().forEach(seat -> seat.setBooked(true));
        }
        bookings.add(booking);
        customer.addBooking(booking);
        return true;
    }

    private Booking toDomainBooking(PersistedBooking pb, Customer customer, Show show) {
        List<Seat> seats = new ArrayList<>();
        for (PersistedSeat ps : pb.seats) {
            Seat showSeat = show.getSeats().stream()
                    .filter(s -> s.getSeatNumber().equalsIgnoreCase(ps.seatNumber))
                    .findFirst()
                    .orElseGet(() -> new Seat(ps.seatNumber, parseSeatType(ps.seatType), false, ps.price));
            seats.add(showSeat);
        }
        List<BookingAddon> addons = new ArrayList<>();
        for (PersistedAddon pa : pb.addons) {
            addons.add(new BookingAddon(pa.snackId, pa.snackName, pa.unitPrice, pa.quantity));
        }
        LocalDateTime bookedAt;
        try {
            bookedAt = LocalDateTime.parse(pb.bookedAt);
        } catch (DateTimeParseException ex) {
            bookedAt = LocalDateTime.now();
        }
        return new Booking(pb.bookingId, customer, show, seats, addons, pb.totalPrice, bookedAt, pb.cancelled);
    }

    private static SeatType parseSeatType(String raw) {
        try {
            return SeatType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException ex) {
            return SeatType.SILVER;
        }
    }

    public synchronized List<Booking> getBookings(Customer customer) {
        return Collections.unmodifiableList(new ArrayList<>(customer.getBookings()));
    }

    public synchronized List<Booking> getAllBookings() {
        return Collections.unmodifiableList(new ArrayList<>(bookings));
    }

    public boolean usesPersistence() {
        return repository != null;
    }

    public boolean usesFilePersistence() {
        return repository != null;
    }
}
