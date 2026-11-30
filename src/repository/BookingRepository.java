package repository;

import java.io.IOException;
import java.util.List;
import model.Booking;

/** Persistence contract for bookings across JDBC and CSV backends. */
public interface BookingRepository {
    void save(Booking booking) throws IOException;

    boolean cancel(String bookingId) throws IOException;

    PersistedBooking findById(String bookingId) throws IOException;

    List<PersistedBooking> loadAll() throws IOException;
}
