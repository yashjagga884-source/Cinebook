package model;

import repository.PersistedSeat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Represents a temporary time-limited seat hold prior to booking confirmation. */
public class SeatHold {
    private final String holdId;
    private final String customerId;
    private final String customerName;
    private final String customerEmail;
    private final String showId;
    private final List<PersistedSeat> seats;
    private final double totalPrice;
    private final Instant createdAt;
    private final long expiresAtEpochMs;

    public SeatHold(
            String holdId,
            String customerId,
            String customerName,
            String customerEmail,
            String showId,
            List<PersistedSeat> seats,
            Instant createdAt,
            long expiresAtEpochMs) {
        this.holdId = holdId;
        this.customerId = customerId;
        this.customerName = customerName;
        this.customerEmail = customerEmail;
        this.showId = showId;
        this.seats = Collections.unmodifiableList(new ArrayList<>(seats));
        this.totalPrice = seats.stream().mapToDouble(s -> s.price).sum();
        this.createdAt = createdAt != null ? createdAt : Instant.now();
        this.expiresAtEpochMs = expiresAtEpochMs;
    }

    public String getHoldId() { return holdId; }
    public String getCustomerId() { return customerId; }
    public String getCustomerName() { return customerName; }
    public String getCustomerEmail() { return customerEmail; }
    public String getShowId() { return showId; }
    public List<PersistedSeat> getSeats() { return seats; }
    public double getTotalPrice() { return totalPrice; }
    public Instant getCreatedAt() { return createdAt; }
    public long getExpiresAtEpochMs() { return expiresAtEpochMs; }

    public List<String> getSeatNumbers() {
        List<String> numbers = new ArrayList<>(seats.size());
        for (PersistedSeat seat : seats) {
            numbers.add(seat.seatNumber);
        }
        return numbers;
    }

    public boolean isExpiredAt(long nowEpochMs) {
        return expiresAtEpochMs <= nowEpochMs;
    }

    public long remainingSecondsAt(long nowEpochMs) {
        long diffMs = expiresAtEpochMs - nowEpochMs;
        return diffMs <= 0 ? 0L : (diffMs + 999L) / 1000L;
    }
}
