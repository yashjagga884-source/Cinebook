package model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Customer extends User {
    private final List<Booking> bookings = new ArrayList<>();

    public Customer(String userId, String name, String email, String password) {
        super(userId, name, email, password);
    }

    @Override
    public String getRole() {
        return "CUSTOMER";
    }

    public List<Booking> getBookings() { return Collections.unmodifiableList(bookings); }

    public void addBooking(Booking booking) {
        for (Booking existing : bookings) {
            if (existing.getBookingId().equals(booking.getBookingId())) {
                return;
            }
        }
        bookings.add(booking);
    }
}
