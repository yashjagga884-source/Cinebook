package util;

import model.SeatHold;
import repository.PersistedSeat;
import repository.SeatHoldRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** UTF-8 CSV persistence for temporary seat holds in CSV fallback mode. */
public class FileSeatHoldRepository implements SeatHoldRepository {
    private static final String HEADER = "hold_id,customer_id,customer_name,customer_email,show_id,created_at,expires_at_ms,seats";
    private final Path file;

    public FileSeatHoldRepository(Path file) throws IOException {
        this.file = CsvUtil.ensureCsvWithHeader(file, HEADER);
    }

    @Override
    public synchronized void saveHold(SeatHold hold) throws IOException {
        long now = System.currentTimeMillis();
        List<SeatHold> active = readAndPruneExpired(now, false);
        Set<String> targetSeats = new HashSet<>();
        for (PersistedSeat seat : hold.getSeats()) {
            targetSeats.add(seat.seatNumber.toUpperCase(Locale.ROOT));
        }
        for (SeatHold existing : active) {
            if (existing.getHoldId().equalsIgnoreCase(hold.getHoldId())) {
                throw new IOException("Hold ID already exists: " + hold.getHoldId());
            }
            if (existing.getShowId().equalsIgnoreCase(hold.getShowId())) {
                for (PersistedSeat ps : existing.getSeats()) {
                    if (targetSeats.contains(ps.seatNumber.toUpperCase(Locale.ROOT))) {
                        throw new IOException("Seat " + ps.seatNumber + " is already temporarily held.");
                    }
                }
            }
        }
        active.add(hold);
        rewriteAll(active);
    }

    @Override
    public synchronized boolean deleteHold(String holdId) throws IOException {
        List<SeatHold> all = readAllRaw();
        boolean removed = all.removeIf(h -> h.getHoldId().equalsIgnoreCase(holdId));
        if (removed) {
            rewriteAll(all);
        }
        return removed;
    }

    @Override
    public synchronized int deleteExpiredHolds(long nowEpochMs) throws IOException {
        List<SeatHold> all = readAllRaw();
        int before = all.size();
        all.removeIf(h -> h.isExpiredAt(nowEpochMs));
        int removed = before - all.size();
        if (removed > 0) {
            rewriteAll(all);
        }
        return removed;
    }

    @Override
    public synchronized List<SeatHold> loadActiveHolds(long nowEpochMs) throws IOException {
        return readAndPruneExpired(nowEpochMs, true);
    }

    @Override
    public synchronized SeatHold findById(String holdId) throws IOException {
        for (SeatHold hold : readAllRaw()) {
            if (hold.getHoldId().equalsIgnoreCase(holdId)) {
                return hold;
            }
        }
        return null;
    }

    private List<SeatHold> readAndPruneExpired(long nowEpochMs, boolean rewriteIfChanged) throws IOException {
        List<SeatHold> all = readAllRaw();
        int before = all.size();
        all.removeIf(h -> h.isExpiredAt(nowEpochMs));
        if (rewriteIfChanged && all.size() != before) {
            rewriteAll(all);
        }
        return all;
    }

    private List<SeatHold> readAllRaw() throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<SeatHold> holds = new ArrayList<>();
        for (int lineNumber = 1; lineNumber < lines.size(); lineNumber++) {
            String line = lines.get(lineNumber);
            if (line.isBlank()) {
                continue;
            }
            List<String> f;
            try {
                f = CsvUtil.parseLine(line);
            } catch (IllegalArgumentException ex) {
                throw new IOException("Malformed CSV at line " + (lineNumber + 1) + ".", ex);
            }
            if (f.size() != 8) {
                throw new IOException("Expected 8 CSV fields at line " + (lineNumber + 1) + ".");
            }
            try {
                List<PersistedSeat> seats = new ArrayList<>();
                if (!f.get(7).isEmpty()) {
                    for (String entry : f.get(7).split(";")) {
                        String[] seat = entry.split(":", -1);
                        if (seat.length != 3) {
                            throw new IllegalArgumentException("Invalid seat encoding.");
                        }
                        seats.add(new PersistedSeat(seat[0], seat[1], Double.parseDouble(seat[2])));
                    }
                }
                holds.add(new SeatHold(
                        f.get(0), f.get(1), f.get(2), f.get(3), f.get(4),
                        seats,
                        Instant.parse(f.get(5)),
                        Long.parseLong(f.get(6))
                ));
            } catch (RuntimeException ex) {
                throw new IOException("Invalid seat hold data at CSV line " + (lineNumber + 1) + ".", ex);
            }
        }
        return holds;
    }

    private void rewriteAll(List<SeatHold> holds) throws IOException {
        StringBuilder sb = new StringBuilder(HEADER).append(System.lineSeparator());
        for (SeatHold h : holds) {
            List<String> seatTokens = new ArrayList<>();
            for (PersistedSeat ps : h.getSeats()) {
                seatTokens.add(ps.seatNumber + ":" + ps.seatType + ":" + ps.price);
            }
            sb.append(CsvUtil.toRow(
                    h.getHoldId(),
                    h.getCustomerId(),
                    h.getCustomerName(),
                    h.getCustomerEmail(),
                    h.getShowId(),
                    h.getCreatedAt().toString(),
                    Long.toString(h.getExpiresAtEpochMs()),
                    String.join(";", seatTokens)
            )).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(file, sb.toString(), "seat-holds-");
    }
}
