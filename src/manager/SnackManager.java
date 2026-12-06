package manager;

import model.Booking;
import model.BookingAddon;
import model.SnackItem;
import repository.SnackRepository;
import util.ValidationUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Manages cinema snacks/concessions catalog, seeding, and checkout selection parsing. */
public class SnackManager {
    private final SnackRepository repository;
    private final Map<String, SnackItem> snacksById = new LinkedHashMap<>();

    public SnackManager(SnackRepository repository) {
        this.repository = repository;
    }

    public synchronized void loadOrSeedSampleSnacks() throws IOException {
        snacksById.clear();
        if (repository == null) {
            for (SnackItem item : defaultSnacks()) {
                snacksById.put(item.getSnackId(), item);
            }
            return;
        }
        List<SnackItem> loaded = repository.loadAll();
        if (loaded.isEmpty()) {
            for (SnackItem item : defaultSnacks()) {
                repository.save(item);
            }
            loaded = repository.loadAll();
        }
        for (SnackItem item : loaded) {
            snacksById.put(item.getSnackId(), item);
        }
    }

    private List<SnackItem> defaultSnacks() {
        return List.of(
                new SnackItem("SNK001", "Salted Popcorn (Regular)", "Popcorn", 150.0, true),
                new SnackItem("SNK002", "Caramel Popcorn (Large)", "Popcorn", 220.0, true),
                new SnackItem("SNK003", "Cold Drink (500ml)", "Beverage", 110.0, true),
                new SnackItem("SNK004", "Nachos with Cheese Dip", "Snacks", 180.0, true),
                new SnackItem("SNK005", "Couple Combo (2 Popcorns + 2 Drinks)", "Combo", 450.0, true)
        );
    }

    public synchronized SnackItem addSnack(
            String snackId, String name, String category, double price, boolean available) throws IOException {
        String id = (snackId == null || snackId.isBlank())
                ? nextSnackId()
                : ValidationUtil.normalizeId(snackId);
        if (snacksById.containsKey(id)) {
            throw new IllegalArgumentException("Snack ID already exists: " + id);
        }
        validateFields(name, category, price);
        SnackItem snack = new SnackItem(id, name.trim(), category.trim(), price, available);
        if (repository != null) {
            repository.save(snack);
        }
        snacksById.put(id, snack);
        return snack;
    }

    public synchronized SnackItem updateSnack(
            String snackId, String name, String category, double price, boolean available) throws IOException {
        String id = ValidationUtil.normalizeId(snackId);
        SnackItem existing = snacksById.get(id);
        if (existing == null) {
            throw new IllegalArgumentException("Snack not found: " + snackId);
        }
        validateFields(name, category, price);
        SnackItem updated = new SnackItem(id, name.trim(), category.trim(), price, available);
        if (repository != null && !repository.update(updated)) {
            throw new IOException("Snack not found in storage: " + id);
        }
        existing.setName(updated.getName());
        existing.setCategory(updated.getCategory());
        existing.setPrice(updated.getPrice());
        existing.setAvailable(updated.isAvailable());
        return existing;
    }

    public synchronized boolean deleteSnack(String snackId, List<Booking> existingBookings) throws IOException {
        String id = ValidationUtil.normalizeId(snackId);
        if (!snacksById.containsKey(id)) {
            return false;
        }
        boolean usedInBookings = existingBookings.stream()
                .flatMap(b -> b.getAddons().stream())
                .anyMatch(a -> a.getSnackId().equalsIgnoreCase(id));
        if (usedInBookings) {
            throw new IllegalArgumentException("Cannot delete snack " + id
                    + " because existing bookings reference it. Mark it unavailable instead.");
        }
        if (repository != null && !repository.delete(id)) {
            return false;
        }
        snacksById.remove(id);
        return true;
    }

    /** Parses expressions like "SNK001:2,SNK003" (or "SNK001" -> qty 1) into merged add-on lines. */
    public synchronized List<BookingAddon> parseAddonSelections(String input) {
        if (input == null || input.isBlank()) {
            return List.of();
        }
        Map<String, Integer> quantities = new LinkedHashMap<>();
        for (String token : input.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] parts = trimmed.split(":", -1);
            if (parts.length > 2) {
                throw new IllegalArgumentException("Invalid snack selection format: " + trimmed);
            }
            String id = ValidationUtil.normalizeId(parts[0]);
            SnackItem snack = snacksById.get(id);
            if (snack == null) {
                throw new IllegalArgumentException("Snack not found: " + parts[0].trim());
            }
            if (!snack.isAvailable()) {
                throw new IllegalArgumentException("Snack " + id + " (" + snack.getName() + ") is currently unavailable.");
            }
            int qty = 1;
            if (parts.length == 2) {
                try {
                    qty = Integer.parseInt(parts[1].trim());
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("Invalid quantity for " + id + ": " + parts[1].trim());
                }
                if (qty <= 0) {
                    throw new IllegalArgumentException("Quantity for " + id + " must be positive.");
                }
            }
            quantities.merge(id, qty, Integer::sum);
        }

        List<BookingAddon> addons = new ArrayList<>(quantities.size());
        for (Map.Entry<String, Integer> entry : quantities.entrySet()) {
            SnackItem snack = snacksById.get(entry.getKey());
            addons.add(new BookingAddon(snack.getSnackId(), snack.getName(), snack.getPrice(), entry.getValue()));
        }
        return addons;
    }

    private void validateFields(String name, String category, double price) {
        if (name == null || name.isBlank() || category == null || category.isBlank()) {
            throw new IllegalArgumentException("Snack name and category are required.");
        }
        if (price < 0) {
            throw new IllegalArgumentException("Snack price cannot be negative.");
        }
    }

    private String nextSnackId() {
        int max = 0;
        for (String key : snacksById.keySet()) {
            if (key.startsWith("SNK")) {
                try {
                    max = Math.max(max, Integer.parseInt(key.substring(3)));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return String.format("SNK%03d", max + 1);
    }

    public synchronized List<SnackItem> getAllSnacks() {
        return Collections.unmodifiableList(new ArrayList<>(snacksById.values()));
    }

    public synchronized List<SnackItem> getAvailableSnacks() {
        return snacksById.values().stream().filter(SnackItem::isAvailable).toList();
    }

    public synchronized SnackItem findSnack(String snackId) {
        return snackId == null ? null : snacksById.get(ValidationUtil.normalizeId(snackId));
    }
}
