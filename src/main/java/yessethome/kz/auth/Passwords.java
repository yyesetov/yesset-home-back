package yessethome.kz.auth;

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Component;
import yessethome.kz.common.ApiException;

/** argon2id with the OWASP minimum (m = 19 MiB, t = 2, p = 1). */
@Component
public class Passwords {

    public static final int MIN = 8;
    public static final int MAX = 128;
    public static final String TOO_SHORT = "Пароль — не меньше 8 символов.";

    private final Argon2PasswordEncoder encoder = new Argon2PasswordEncoder(16, 32, 1, 19 * 1024, 2);
    /** Hash of a throwaway password: verifying against it keeps "no such login" as slow as "wrong password". */
    private final String dummyHash = encoder.encode("dummy-password-for-timing");

    public String hash(String password) {
        return encoder.encode(password);
    }

    public boolean matches(String password, String hash) {
        if (password == null || password.length() > MAX) return false;
        return encoder.matches(password, hash);
    }

    public void burnTime(String password) {
        encoder.matches(password == null || password.length() > MAX ? "" : password, dummyHash);
    }

    /** Validates a new password (create or reset). */
    public static String validate(String password) {
        if (password == null || password.length() < MIN) throw ApiException.validation("password", TOO_SHORT);
        if (password.length() > MAX) throw ApiException.validation("password", "Пароль — не длиннее 128 символов.");
        return password;
    }
}
