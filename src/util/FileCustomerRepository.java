package util;

import model.Admin;
import model.Customer;
import model.User;
import repository.UserRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Plain UTF-8 CSV persistence for customer and admin accounts. */
public class FileCustomerRepository implements UserRepository {
    private static final String HEADER = "user_id,name,email,password_hash,role";
    private final Path file;

    public FileCustomerRepository(Path file) throws IOException {
        this.file = CsvUtil.ensureCsvWithHeader(file, HEADER);
    }

    @Override
    public synchronized List<User> loadAll() throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<User> users = new ArrayList<>();
        for (int lineNumber = 1; lineNumber < lines.size(); lineNumber++) {
            String line = lines.get(lineNumber);
            if (line.isBlank()) {
                continue;
            }
            List<String> fields;
            try {
                fields = CsvUtil.parseLine(line);
            } catch (IllegalArgumentException ex) {
                throw new IOException("Malformed CSV at line " + (lineNumber + 1) + ".", ex);
            }
            if (fields.size() != 4 && fields.size() != 5) {
                throw new IOException("Expected 4 or 5 CSV fields at line " + (lineNumber + 1) + ".");
            }
            String userId = fields.get(0);
            String name = fields.get(1);
            String email = fields.get(2).toLowerCase(Locale.ROOT);
            String passwordHash = fields.get(3);
            String role = fields.size() == 5 ? fields.get(4).trim().toUpperCase(Locale.ROOT) : "CUSTOMER";
            if ("ADMIN".equals(role)) {
                users.add(new Admin(userId, name, email, passwordHash));
            } else {
                users.add(new Customer(userId, name, email, passwordHash));
            }
        }
        return users;
    }

    @Override
    public synchronized void save(User user) throws IOException {
        List<User> existing = loadAll();
        for (User current : existing) {
            if (current.getEmail().equalsIgnoreCase(user.getEmail())) {
                throw new IOException("Account email already exists in the CSV file.");
            }
            if (current.getUserId().equalsIgnoreCase(user.getUserId())) {
                throw new IOException("User ID already exists in the CSV file.");
            }
        }
        existing.add(user);
        rewriteAll(existing);
    }

    @Override
    public synchronized boolean upsert(User user) throws IOException {
        List<User> existing = loadAll();
        for (int i = 0; i < existing.size(); i++) {
            User current = existing.get(i);
            if (current.getUserId().equalsIgnoreCase(user.getUserId())
                    || current.getEmail().equalsIgnoreCase(user.getEmail())) {
                existing.set(i, user);
                rewriteAll(existing);
                return false;
            }
        }
        existing.add(user);
        rewriteAll(existing);
        return true;
    }

    private void rewriteAll(List<User> users) throws IOException {
        StringBuilder sb = new StringBuilder(HEADER).append(System.lineSeparator());
        for (User user : users) {
            sb.append(CsvUtil.toRow(
                    user.getUserId(),
                    user.getName(),
                    user.getEmail().toLowerCase(Locale.ROOT),
                    user.getPassword(),
                    user.getRole()
            )).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(file, sb.toString(), "customers-");
    }
}
