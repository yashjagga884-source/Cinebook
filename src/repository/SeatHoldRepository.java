package repository;

import model.SeatHold;

import java.io.IOException;
import java.util.List;

/** Persistence contract for temporary seat holds across MySQL JDBC and CSV fallback. */
public interface SeatHoldRepository {
    void saveHold(SeatHold hold) throws IOException;

    boolean deleteHold(String holdId) throws IOException;

    int deleteExpiredHolds(long nowEpochMs) throws IOException;

    List<SeatHold> loadActiveHolds(long nowEpochMs) throws IOException;

    SeatHold findById(String holdId) throws IOException;
}
