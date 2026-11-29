package model;

import util.PasswordUtil;

public abstract class User {
    private final String userId;
    private final String name;
    private final String email;
    private final String password;

    protected User(String userId, String name, String email, String password) {
        this.userId = userId;
        this.name = name;
        this.email = email;
        this.password = password;
    }

    public String getUserId() { return userId; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPassword() { return password; }
    public abstract String getRole();
    public boolean authenticate(String candidate) { return PasswordUtil.matches(candidate, password); }
}
