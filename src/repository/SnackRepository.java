package repository;

import model.SnackItem;

import java.io.IOException;
import java.util.List;

/** Persistence contract for cinema snacks and concession items. */
public interface SnackRepository {
    List<SnackItem> loadAll() throws IOException;

    void save(SnackItem snack) throws IOException;

    boolean update(SnackItem snack) throws IOException;

    boolean delete(String snackId) throws IOException;
}
