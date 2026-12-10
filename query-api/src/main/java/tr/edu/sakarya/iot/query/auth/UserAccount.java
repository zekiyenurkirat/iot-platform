package tr.edu.sakarya.iot.query.auth;

/** users tablosundaki bir satır. {@link #toString()} parola özetini gizler. */
public record UserAccount(String username, String passwordHash, String role) {

    @Override
    public String toString() {
        return "UserAccount[username=" + username + ", passwordHash=****, role=" + role + "]";
    }
}
