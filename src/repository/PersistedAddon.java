package repository;

/** Immutable persisted snack add-on snapshot loaded from CSV or JDBC storage. */
public final class PersistedAddon {
    public final String snackId;
    public final String snackName;
    public final double unitPrice;
    public final int quantity;

    public PersistedAddon(String snackId, String snackName, double unitPrice, int quantity) {
        this.snackId = snackId;
        this.snackName = snackName;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
    }
}
