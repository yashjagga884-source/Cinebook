package model;

/** Represents a snack or concession item offered as a booking add-on. */
public class SnackItem {
    private String snackId;
    private String name;
    private String category;
    private double price;
    private boolean available;

    public SnackItem(String snackId, String name, String category, double price, boolean available) {
        this.snackId = snackId;
        this.name = name;
        this.category = category;
        this.price = price;
        this.available = available;
    }

    public String getSnackId() { return snackId; }
    public void setSnackId(String snackId) { this.snackId = snackId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }

    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
}
