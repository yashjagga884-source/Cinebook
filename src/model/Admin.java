package model;

/** Administrator account able to manage catalog, shows, reports, and CSV sync. */
public class Admin extends User {
    public Admin(String userId, String name, String email, String password) {
        super(userId, name, email, password);
    }

    @Override
    public String getRole() {
        return "ADMIN";
    }
}
