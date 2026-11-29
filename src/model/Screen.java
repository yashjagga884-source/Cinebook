package model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class Screen {
    private String screenId;
    private int totalSeats;
    private String seatLayout;

    public Screen() {
    }

    public Screen(String screenId, int totalSeats, String seatLayout) {
        this.screenId = screenId;
        this.totalSeats = totalSeats;
        this.seatLayout = seatLayout;
    }

    public String getScreenId() {
        return screenId;
    }

    public void setScreenId(String screenId) {
        this.screenId = screenId;
    }

    public int getTotalSeats() {
        return totalSeats;
    }

    public void setTotalSeats(int totalSeats) {
        this.totalSeats = totalSeats;
    }

    public String getSeatLayout() {
        return seatLayout;
    }

    public void setSeatLayout(String seatLayout) {
        this.seatLayout = seatLayout;
    }

    /** Builds fresh unbooked seats matching this screen's layout and row pricing tiers. */
    public List<Seat> createSeats() {
        List<Seat> seats = new ArrayList<>();
        String[] dimensions = seatLayout.toLowerCase(Locale.ROOT).split("x", -1);
        int rows = Integer.parseInt(dimensions[0].trim());
        int columns = Integer.parseInt(dimensions[1].trim());
        int count = Math.min(totalSeats, rows * columns);
        for (int i = 0; i < count; i++) {
            int row = i / columns;
            int col = i % columns + 1;
            SeatType type = SeatType.values()[Math.min(row, SeatType.values().length - 1)];
            seats.add(new Seat(String.valueOf((char) ('A' + row)) + col, type));
        }
        return seats;
    }

    @Override
    public String toString() {
        return "Screen{" +
                "screenId='" + screenId + '\'' +
                ", totalSeats=" + totalSeats +
                ", seatLayout='" + seatLayout + '\'' +
                '}';
    }
}
