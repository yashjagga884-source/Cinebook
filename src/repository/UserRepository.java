package repository;

import java.io.IOException;
import java.util.List;
import model.User;

/** Persistence contract for customer and admin accounts. */
public interface UserRepository {
    List<User> loadAll() throws IOException;

    void save(User user) throws IOException;

    boolean upsert(User user) throws IOException;
}
