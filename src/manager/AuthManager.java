package manager;

import model.Admin;
import model.Customer;
import model.User;
import repository.UserRepository;
import util.PasswordUtil;
import util.ValidationUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Manages customer/admin registration, login, and role-based user lookup. */
public class AuthManager {
    private final UserRepository repository;
    private final Map<String, User> usersByEmail = new LinkedHashMap<>();
    private final Map<String, Customer> customersById = new LinkedHashMap<>();
    private int nextCustomerId = 1;
    private int nextAdminId = 1;

    public AuthManager(UserRepository repository) {
        this.repository = repository;
    }

    public synchronized void loadUsers() throws IOException {
        usersByEmail.clear();
        customersById.clear();
        nextCustomerId = 1;
        nextAdminId = 1;

        if (repository != null) {
            for (User user : repository.loadAll()) {
                indexUser(user);
            }
        }
        ensureDefaultAdmin();
    }

    private void ensureDefaultAdmin() throws IOException {
        boolean hasAdmin = usersByEmail.values().stream().anyMatch(u -> u instanceof Admin);
        if (hasAdmin) {
            return;
        }
        String adminEmail = firstNonBlank(System.getenv("CINEBOOK_ADMIN_EMAIL"), "admin@cinebook.com")
                .toLowerCase(Locale.ROOT);
        String adminPassword = firstNonBlank(System.getenv("CINEBOOK_ADMIN_PASSWORD"), "admin123");
        String adminId = nextAdminId();
        Admin admin = new Admin(adminId, "CineBook Admin", adminEmail, PasswordUtil.hash(adminPassword));
        if (repository != null) {
            repository.upsert(admin);
        }
        indexUser(admin);
    }

    public synchronized Customer registerCustomer(String name, String email, String rawPassword) throws IOException {
        String cleanName = name == null ? "" : name.trim();
        String cleanEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (cleanName.isEmpty() || cleanEmail.isEmpty() || rawPassword == null || rawPassword.isEmpty()) {
            throw new IllegalArgumentException("All fields are required.");
        }
        if (!ValidationUtil.isValidEmail(cleanEmail)) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        if (usersByEmail.containsKey(cleanEmail)) {
            throw new IllegalArgumentException("An account with that email already exists.");
        }
        String customerId = nextCustomerId();
        Customer customer = new Customer(customerId, cleanName, cleanEmail, PasswordUtil.hash(rawPassword));
        if (repository != null) {
            repository.save(customer);
        }
        indexUser(customer);
        return customer;
    }

    public synchronized User authenticate(String email, String rawPassword) {
        if (email == null || rawPassword == null) {
            return null;
        }
        User user = usersByEmail.get(email.trim().toLowerCase(Locale.ROOT));
        if (user == null || !user.authenticate(rawPassword)) {
            return null;
        }
        return user;
    }

    public synchronized boolean importUserIfAbsent(User user) throws IOException {
        String emailKey = user.getEmail().toLowerCase(Locale.ROOT);
        if (usersByEmail.containsKey(emailKey)) {
            return false;
        }
        if (user instanceof Customer && customersById.containsKey(user.getUserId())) {
            return false;
        }
        if (repository != null) {
            repository.save(user);
        }
        indexUser(user);
        return true;
    }

    public synchronized Map<String, Customer> getCustomersById() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(customersById));
    }

    public synchronized List<Customer> getAllCustomers() {
        return Collections.unmodifiableList(new ArrayList<>(customersById.values()));
    }

    public synchronized User findByEmail(String email) {
        if (email == null) return null;
        return usersByEmail.get(email.trim().toLowerCase(Locale.ROOT));
    }

    private void indexUser(User user) {
        String emailKey = user.getEmail().toLowerCase(Locale.ROOT);
        usersByEmail.put(emailKey, user);
        String id = user.getUserId();
        if (user instanceof Customer customer) {
            customersById.put(id, customer);
            nextCustomerId = Math.max(nextCustomerId, parseNumericSuffix(id, "CUS") + 1);
        } else if (user instanceof Admin) {
            nextAdminId = Math.max(nextAdminId, parseNumericSuffix(id, "ADM") + 1);
        }
    }

    private String nextCustomerId() {
        String candidate;
        do {
            candidate = String.format("CUS%03d", nextCustomerId++);
        } while (customersById.containsKey(candidate));
        return candidate;
    }

    private String nextAdminId() {
        String candidate;
        final int[] counter = { nextAdminId };
        do {
            candidate = String.format("ADM%03d", counter[0]++);
        } while (idExists(candidate));
        nextAdminId = counter[0];
        return candidate;
    }

    private boolean idExists(String userId) {
        return usersByEmail.values().stream().anyMatch(u -> u.getUserId().equalsIgnoreCase(userId));
    }

    private static int parseNumericSuffix(String id, String prefix) {
        if (id != null && id.startsWith(prefix)) {
            try {
                return Integer.parseInt(id.substring(prefix.length()));
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    private static String firstNonBlank(String value, String fallback) {
        return value != null && !value.isBlank() ? value.trim() : fallback;
    }
}
