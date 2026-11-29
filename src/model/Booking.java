package model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Booking {
    private final String bookingId;
    private final Customer customer;
    private final Show show;
    private final List<Seat> seats;
    private final List<BookingAddon> addons;
    private final double totalPrice;
    private final LocalDateTime bookedAt;
    private boolean cancelled;

    public Booking(String bookingId, Customer customer, Show show, List<Seat> seats) {
        this(bookingId, customer, show, seats, List.of());
    }

    public Booking(String bookingId, Customer customer, Show show, List<Seat> seats, List<BookingAddon> addons) {
        this(bookingId, customer, show, seats, addons,
                seats.stream().mapToDouble(Seat::getPrice).sum()
                        + (addons == null ? 0.0 : addons.stream().mapToDouble(BookingAddon::getSubtotal).sum()),
                LocalDateTime.now(),
                false);
    }

    public Booking(
            String bookingId,
            Customer customer,
            Show show,
            List<Seat> seats,
            double totalPrice,
            LocalDateTime bookedAt,
            boolean cancelled) {
        this(bookingId, customer, show, seats, List.of(), totalPrice, bookedAt, cancelled);
    }

    public Booking(
            String bookingId,
            Customer customer,
            Show show,
            List<Seat> seats,
            List<BookingAddon> addons,
            double totalPrice,
            LocalDateTime bookedAt,
            boolean cancelled) {
        this.bookingId = bookingId;
        this.customer = customer;
        this.show = show;
        this.seats = new ArrayList<>(seats);
        this.addons = addons != null ? new ArrayList<>(addons) : new ArrayList<>();
        this.totalPrice = totalPrice;
        this.bookedAt = bookedAt != null ? bookedAt : LocalDateTime.now();
        this.cancelled = cancelled;
    }

    public String getBookingId() { return bookingId; }
    public Customer getCustomer() { return customer; }
    public Show getShow() { return show; }
    public List<Seat> getSeats() { return Collections.unmodifiableList(seats); }
    public List<BookingAddon> getAddons() { return Collections.unmodifiableList(addons); }
    public double getSeatsSubtotal() { return seats.stream().mapToDouble(Seat::getPrice).sum(); }
    public double getAddonsTotal() { return addons.stream().mapToDouble(BookingAddon::getSubtotal).sum(); }
    public double getTotalPrice() { return totalPrice; }
    public LocalDateTime getBookedAt() { return bookedAt; }
    public boolean isCancelled() { return cancelled; }
    public void cancel() { cancelled = true; }
}
