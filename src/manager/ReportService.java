package manager;

import model.Booking;
import model.BookingAddon;
import model.Seat;
import model.Show;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Java Stream-based analytics and summary reporting for bookings, shows, and concessions. */
public class ReportService {
    public Map<String, Long> activeBookingsByMovie(List<Booking> bookings) {
        return bookings.stream()
                .filter(b -> !b.isCancelled())
                .collect(Collectors.groupingBy(
                        b -> b.getShow().getMovie().getName(),
                        LinkedHashMap::new,
                        Collectors.counting()
                ));
    }

    public Map<String, Double> revenueByMovie(List<Booking> bookings) {
        return bookings.stream()
                .filter(b -> !b.isCancelled())
                .collect(Collectors.groupingBy(
                        b -> b.getShow().getMovie().getName(),
                        LinkedHashMap::new,
                        Collectors.summingDouble(Booking::getTotalPrice)
                ));
    }

    public Map<String, Integer> snackUnitsSold(List<Booking> bookings) {
        return bookings.stream()
                .filter(b -> !b.isCancelled())
                .flatMap(b -> b.getAddons().stream())
                .collect(Collectors.groupingBy(
                        BookingAddon::getSnackName,
                        LinkedHashMap::new,
                        Collectors.summingInt(BookingAddon::getQuantity)
                ));
    }

    public List<ShowOccupancyRow> showOccupancySummaries(List<Show> shows, List<Booking> bookings) {
        Map<String, Double> revenueByShow = bookings.stream()
                .filter(b -> !b.isCancelled())
                .collect(Collectors.groupingBy(
                        b -> b.getShow().getShowId(),
                        Collectors.summingDouble(Booking::getTotalPrice)
                ));
        Map<String, Long> activeCountByShow = bookings.stream()
                .filter(b -> !b.isCancelled())
                .collect(Collectors.groupingBy(
                        b -> b.getShow().getShowId(),
                        Collectors.counting()
                ));

        List<ShowOccupancyRow> rows = new ArrayList<>(shows.size());
        for (Show show : shows) {
            int totalSeats = show.getSeats().size();
            int bookedSeats = (int) show.getSeats().stream().filter(Seat::isBooked).count();
            double occupancy = totalSeats == 0 ? 0.0 : (bookedSeats * 100.0) / totalSeats;
            rows.add(new ShowOccupancyRow(
                    show.getShowId(),
                    show.getMovie().getName(),
                    show.getCinema().getName() + " (" + show.getCinema().getLocation() + ")",
                    show.getDate() + " " + show.getTime(),
                    bookedSeats,
                    totalSeats,
                    occupancy,
                    activeCountByShow.getOrDefault(show.getShowId(), 0L),
                    revenueByShow.getOrDefault(show.getShowId(), 0.0)
            ));
        }
        return rows;
    }

    public OverallSummary overallSummary(List<Booking> bookings, int customerCount) {
        long confirmedCount = bookings.stream().filter(b -> !b.isCancelled()).count();
        long cancelledCount = bookings.stream().filter(Booking::isCancelled).count();
        int activeSeatsSold = bookings.stream()
                .filter(b -> !b.isCancelled())
                .mapToInt(b -> b.getSeats().size())
                .sum();
        double ticketRevenue = bookings.stream()
                .filter(b -> !b.isCancelled())
                .mapToDouble(Booking::getSeatsSubtotal)
                .sum();
        double snackRevenue = bookings.stream()
                .filter(b -> !b.isCancelled())
                .mapToDouble(Booking::getAddonsTotal)
                .sum();
        double totalRevenue = bookings.stream()
                .filter(b -> !b.isCancelled())
                .mapToDouble(Booking::getTotalPrice)
                .sum();
        return new OverallSummary(
                confirmedCount, cancelledCount, activeSeatsSold,
                ticketRevenue, snackRevenue, totalRevenue, customerCount
        );
    }

    public record ShowOccupancyRow(
            String showId,
            String movieName,
            String cinemaLabel,
            String dateTime,
            int bookedSeats,
            int totalSeats,
            double occupancyPercent,
            long activeBookings,
            double revenue) {
    }

    public record OverallSummary(
            long confirmedBookings,
            long cancelledBookings,
            int activeSeatsSold,
            double ticketRevenue,
            double snackRevenue,
            double totalRevenue,
            int registeredCustomers) {
    }
}
