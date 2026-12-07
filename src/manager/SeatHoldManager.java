package manager;

import model.Booking;
import model.BookingAddon;
import model.Customer;
import model.Seat;
import model.SeatHold;
import model.Show;
import repository.PersistedSeat;
import repository.SeatHoldRepository;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Manages temporary seat holds, startup restoration, confirmation, and scheduled expiry cleanup. */
public class SeatHoldManager implements AutoCloseable {
    public static final Duration DEFAULT_HOLD_TTL = resolveDurationEnv("CINEBOOK_HOLD_SECONDS", 120);
    public static final Duration DEFAULT_CLEANUP_INTERVAL = resolveDurationEnv("CINEBOOK_HOLD_CLEANUP_SECONDS", 5);

    private final SeatHoldRepository repository;
    private final Duration defaultTtl;
    private final Map<String, SeatHold> activeHoldsById = new LinkedHashMap<>();
    private final Map<String, List<Seat>> heldSeatsByHoldId = new LinkedHashMap<>();
    private final Map<String, Show> knownShowsById = new LinkedHashMap<>();
    private ScheduledExecutorService cleanupExecutor;

    public SeatHoldManager(SeatHoldRepository repository) {
        this(repository, DEFAULT_HOLD_TTL);
    }

    public SeatHoldManager(SeatHoldRepository repository, Duration defaultTtl) {
        this.repository = repository;
        this.defaultTtl = defaultTtl != null && !defaultTtl.isNegative() && !defaultTtl.isZero()
                ? defaultTtl
                : Duration.ofSeconds(120);
    }

    public synchronized void startCleanupScheduler(Duration interval) {
        if (cleanupExecutor != null && !cleanupExecutor.isShutdown()) {
            return;
        }
        Duration effective = interval != null && !interval.isNegative() && !interval.isZero()
                ? interval
                : DEFAULT_CLEANUP_INTERVAL;
        long periodMs = Math.max(25L, effective.toMillis());
        cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "cinebook-hold-cleanup");
            t.setDaemon(true);
            return t;
        });
        cleanupExecutor.scheduleAtFixedRate(() -> {
            try {
                cleanupExpiredHolds();
            } catch (RuntimeException | IOException ignored) {
            }
        }, periodMs, periodMs, TimeUnit.MILLISECONDS);
    }

    @Override
    public synchronized void close() {
        if (cleanupExecutor != null) {
            cleanupExecutor.shutdownNow();
            cleanupExecutor = null;
        }
    }

    public synchronized int restoreHolds(Map<String, Show> showsById) throws IOException {
        knownShowsById.clear();
        knownShowsById.putAll(showsById);
        activeHoldsById.clear();
        heldSeatsByHoldId.clear();
        for (Show show : showsById.values()) {
            for (Seat seat : show.getSeats()) {
                seat.setHeld(false);
            }
        }
        if (repository == null) {
            return 0;
        }
        long now = System.currentTimeMillis();
        List<SeatHold> active = repository.loadActiveHolds(now);
        int restored = 0;
        for (SeatHold hold : active) {
            Show show = showsById.get(hold.getShowId());
            if (show == null || hold.isExpiredAt(now)) {
                continue;
            }
            List<Seat> matchedSeats = new ArrayList<>();
            boolean conflict = false;
            for (PersistedSeat ps : hold.getSeats()) {
                Seat seat = findSeat(show, ps.seatNumber);
                if (seat == null || seat.isBooked()) {
                    conflict = true;
                    break;
                }
                matchedSeats.add(seat);
            }
            if (conflict) {
                repository.deleteHold(hold.getHoldId());
                continue;
            }
            matchedSeats.forEach(seat -> seat.setHeld(true));
            activeHoldsById.put(hold.getHoldId(), hold);
            heldSeatsByHoldId.put(hold.getHoldId(), matchedSeats);
            restored++;
        }
        return restored;
    }

    public synchronized SeatHold holdSeats(Customer customer, Show show, List<String> seatNumbers) throws IOException {
        return holdSeats(customer, show, seatNumbers, defaultTtl);
    }

    public synchronized SeatHold holdSeats(
            Customer customer, Show show, List<String> seatNumbers, Duration ttl) throws IOException {
        if (customer == null) throw new IllegalArgumentException("Customer is required.");
        if (show == null) throw new IllegalArgumentException("Show is required.");
        if (seatNumbers == null || seatNumbers.isEmpty()) {
            throw new IllegalArgumentException("Select at least one seat.");
        }
        Duration effectiveTtl = ttl != null && !ttl.isNegative() && !ttl.isZero() ? ttl : defaultTtl;
        cleanupExpiredHolds();
        knownShowsById.put(show.getShowId(), show);

        Set<String> requested = new LinkedHashSet<>();
        for (String number : seatNumbers) {
            String normalized = number.trim().toUpperCase(Locale.ROOT);
            if (normalized.isEmpty() || !requested.add(normalized)) {
                throw new IllegalArgumentException("Seat selection is empty or contains duplicates.");
            }
        }

        List<Seat> selectedSeats = new ArrayList<>();
        List<PersistedSeat> persistedSeats = new ArrayList<>();
        for (String number : requested) {
            Seat seat = findSeat(show, number);
            if (seat == null) {
                throw new IllegalArgumentException("Seat " + number + " does not exist.");
            }
            if (seat.isBooked()) {
                throw new IllegalArgumentException("Seat " + number + " is already booked.");
            }
            if (seat.isHeld()) {
                throw new IllegalArgumentException("Seat " + number + " is already temporarily held.");
            }
            selectedSeats.add(seat);
            persistedSeats.add(new PersistedSeat(seat.getSeatNumber(), seat.getSeatType().name(), seat.getPrice()));
        }

        Instant createdAt = Instant.now();
        long expiresAtMs = createdAt.toEpochMilli() + effectiveTtl.toMillis();
        String holdId = "HLD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        SeatHold hold = new SeatHold(
                holdId,
                customer.getUserId(),
                customer.getName(),
                customer.getEmail(),
                show.getShowId(),
                persistedSeats,
                createdAt,
                expiresAtMs
        );

        selectedSeats.forEach(seat -> seat.setHeld(true));
        if (repository != null) {
            try {
                repository.saveHold(hold);
            } catch (IOException ex) {
                selectedSeats.forEach(seat -> seat.setHeld(false));
                throw new IllegalArgumentException("Could not save temporary seat hold: " + ex.getMessage(), ex);
            }
        }
        activeHoldsById.put(holdId, hold);
        heldSeatsByHoldId.put(holdId, selectedSeats);
        return hold;
    }

    public synchronized Booking confirmHold(
            Customer customer, String holdId, BookingManager bookingManager, Show show) throws IOException {
        return confirmHold(customer, holdId, bookingManager, show, List.of());
    }

    public synchronized Booking confirmHold(
            Customer customer,
            String holdId,
            BookingManager bookingManager,
            Show show,
            List<BookingAddon> addons) throws IOException {
        if (customer == null) throw new IllegalArgumentException("Customer is required.");
        if (holdId == null || holdId.isBlank()) throw new IllegalArgumentException("Hold ID is required.");
        cleanupExpiredHolds();

        SeatHold hold = findHoldIgnoreCase(holdId);
        if (hold == null || !hold.getCustomerId().equalsIgnoreCase(customer.getUserId())) {
            throw new IllegalArgumentException("Active seat hold not found or expired: " + holdId);
        }
        Show targetShow = show != null ? show : knownShowsById.get(hold.getShowId());
        if (targetShow == null) {
            throw new IllegalArgumentException("Show for hold " + hold.getHoldId() + " no longer exists.");
        }

        Booking booking = bookingManager.bookFromHold(customer, targetShow, hold.getSeatNumbers(), addons);
        activeHoldsById.remove(hold.getHoldId());
        heldSeatsByHoldId.remove(hold.getHoldId());
        if (repository != null) {
            repository.deleteHold(hold.getHoldId());
        }
        return booking;
    }

    public synchronized boolean releaseHold(Customer customer, String holdId) throws IOException {
        cleanupExpiredHolds();
        SeatHold hold = findHoldIgnoreCase(holdId);
        if (hold == null || customer == null || !hold.getCustomerId().equalsIgnoreCase(customer.getUserId())) {
            return false;
        }
        return releaseHoldInternal(hold.getHoldId());
    }

    public synchronized boolean releaseHoldById(String holdId) throws IOException {
        cleanupExpiredHolds();
        SeatHold hold = findHoldIgnoreCase(holdId);
        if (hold == null) {
            return false;
        }
        return releaseHoldInternal(hold.getHoldId());
    }

    private boolean releaseHoldInternal(String exactHoldId) throws IOException {
        if (repository != null) {
            repository.deleteHold(exactHoldId);
        }
        activeHoldsById.remove(exactHoldId);
        List<Seat> seats = heldSeatsByHoldId.remove(exactHoldId);
        if (seats != null) {
            for (Seat seat : seats) {
                if (!seat.isBooked()) {
                    seat.setHeld(false);
                }
            }
        }
        return true;
    }

    public synchronized int cleanupExpiredHolds() throws IOException {
        long now = System.currentTimeMillis();
        int expiredCount = 0;
        Iterator<Map.Entry<String, SeatHold>> it = activeHoldsById.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, SeatHold> entry = it.next();
            if (entry.getValue().isExpiredAt(now)) {
                List<Seat> seats = heldSeatsByHoldId.remove(entry.getKey());
                if (seats != null) {
                    for (Seat seat : seats) {
                        if (!seat.isBooked()) {
                            seat.setHeld(false);
                        }
                    }
                }
                it.remove();
                expiredCount++;
            }
        }
        if (repository != null) {
            int repoDeleted = repository.deleteExpiredHolds(now);
            expiredCount = Math.max(expiredCount, repoDeleted);
        }
        return expiredCount;
    }

    public synchronized List<SeatHold> getActiveHolds() throws IOException {
        cleanupExpiredHolds();
        return Collections.unmodifiableList(new ArrayList<>(activeHoldsById.values()));
    }

    public synchronized List<SeatHold> getCustomerHolds(Customer customer) throws IOException {
        cleanupExpiredHolds();
        if (customer == null) {
            return List.of();
        }
        List<SeatHold> result = new ArrayList<>();
        for (SeatHold hold : activeHoldsById.values()) {
            if (hold.getCustomerId().equalsIgnoreCase(customer.getUserId())) {
                result.add(hold);
            }
        }
        return Collections.unmodifiableList(result);
    }

    public Duration getDefaultTtl() {
        return defaultTtl;
    }

    private SeatHold findHoldIgnoreCase(String holdId) {
        if (holdId == null) return null;
        String needle = holdId.trim();
        for (SeatHold hold : activeHoldsById.values()) {
            if (hold.getHoldId().equalsIgnoreCase(needle)) {
                return hold;
            }
        }
        return null;
    }

    private static Seat findSeat(Show show, String seatNumber) {
        for (Seat seat : show.getSeats()) {
            if (seat.getSeatNumber().equalsIgnoreCase(seatNumber)) {
                return seat;
            }
        }
        return null;
    }

    private static Duration resolveDurationEnv(String envName, long defaultSeconds) {
        String raw = System.getenv(envName);
        if (raw != null && !raw.isBlank()) {
            try {
                long parsed = Long.parseLong(raw.trim());
                if (parsed > 0) {
                    return Duration.ofSeconds(parsed);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return Duration.ofSeconds(defaultSeconds);
    }
}
