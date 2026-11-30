package repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable persisted booking snapshot loaded from CSV or JDBC storage. */
public final class PersistedBooking {
    public final String bookingId;
    public final String customerId;
    public final String customerName;
    public final String customerEmail;
    public final String movieId;
    public final String movieName;
    public final String cinemaId;
    public final String cinemaName;
    public final String showId;
    public final String showDate;
    public final String showTime;
    public final double totalPrice;
    public final String bookedAt;
    public final boolean cancelled;
    public final List<PersistedSeat> seats;
    public final List<PersistedAddon> addons;

    public PersistedBooking(
            String bookingId,
            String customerId,
            String customerName,
            String customerEmail,
            String movieId,
            String movieName,
            String cinemaId,
            String cinemaName,
            String showId,
            String showDate,
            String showTime,
            double totalPrice,
            String bookedAt,
            boolean cancelled,
            List<PersistedSeat> seats) {
        this(bookingId, customerId, customerName, customerEmail, movieId, movieName,
                cinemaId, cinemaName, showId, showDate, showTime, totalPrice, bookedAt, cancelled,
                seats, List.of());
    }

    public PersistedBooking(
            String bookingId,
            String customerId,
            String customerName,
            String customerEmail,
            String movieId,
            String movieName,
            String cinemaId,
            String cinemaName,
            String showId,
            String showDate,
            String showTime,
            double totalPrice,
            String bookedAt,
            boolean cancelled,
            List<PersistedSeat> seats,
            List<PersistedAddon> addons) {
        this.bookingId = bookingId;
        this.customerId = customerId;
        this.customerName = customerName;
        this.customerEmail = customerEmail;
        this.movieId = movieId;
        this.movieName = movieName;
        this.cinemaId = cinemaId;
        this.cinemaName = cinemaName;
        this.showId = showId;
        this.showDate = showDate;
        this.showTime = showTime;
        this.totalPrice = totalPrice;
        this.bookedAt = bookedAt;
        this.cancelled = cancelled;
        this.seats = Collections.unmodifiableList(new ArrayList<>(seats));
        this.addons = addons != null
                ? Collections.unmodifiableList(new ArrayList<>(addons))
                : List.of();
    }
}
