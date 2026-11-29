package model;

/** Represents a concession add-on line item attached to a booking. */
public final class BookingAddon {
    private final String snackId;
    private final String snackName;
    private final double unitPrice;
    private final int quantity;

    public BookingAddon(String snackId, String snackName, double unitPrice, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Snack quantity must be positive.");
        }
        if (unitPrice < 0) {
            throw new IllegalArgumentException("Snack unit price cannot be negative.");
        }
        this.snackId = snackId;
        this.snackName = snackName;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
    }

    public String getSnackId() { return snackId; }
    public String getSnackName() { return snackName; }
    public double getUnitPrice() { return unitPrice; }
    public int getQuantity() { return quantity; }
    public double getSubtotal() { return unitPrice * quantity; }
}
