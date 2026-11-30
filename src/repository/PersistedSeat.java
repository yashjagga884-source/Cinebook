package repository;

/** Immutable persisted seat snapshot loaded from CSV or JDBC storage. */
public final class PersistedSeat {
    public final String seatNumber;
    public final String seatType;
    public final double price;

    public PersistedSeat(String seatNumber, String seatType, double price) {
        this.seatNumber = seatNumber;
        this.seatType = seatType;
        this.price = price;
    }
}
