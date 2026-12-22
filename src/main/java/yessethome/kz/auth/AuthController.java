package yessethome.kz.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import yessethome.kz.common.ApiException;
import yessethome.kz.common.AuditLog;
import yessethome.kz.users.UserDtos.CurrentUser;
import yessethome.kz.users.UserDtos.LoginRequest;
import yessethome.kz.users.UserDtos.LoginResponse;
import yessethome.kz.users.UserRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class AuthController {

    private static final String INVALID = "Неверный логин или пароль.";

    private final UserRepository users;
    private final SessionStore sessions;
    private final Passwords passwords;
    private final LoginRateLimiter limiter;
    private final AuditLog audit;

    public AuthController(UserRepository users, SessionStore sessions, Passwords passwords,
                          LoginRateLimiter limiter, AuditLog audit) {
        this.users = users;
        this.sessions = sessions;
        this.passwords = passwords;
        this.limiter = limiter;
        this.audit = audit;
    }

    /** Not one transaction on purpose: the failed-attempt audit row must survive the 401. */
    @PostMapping("/auth/login")
    public LoginResponse login(@RequestBody LoginRequest body, HttpServletRequest request) {
        String login = body.login() == null ? "" : body.login().strip();
        String ip = request.getRemoteAddr();
        Instant now = Instant.now();

        var blocked = limiter.blockedFor(login, ip, now);
        if (blocked.isPresent()) throw rateLimited(blocked.get());

        var user = login.isEmpty() || login.length() > 64 ? null : users.findByLogin(login).orElse(null);
        boolean ok;
        if (user == null) {
            passwords.burnTime(body.password()); // same cost as a real check: response time does not reveal logins
            ok = false;
        } else {
            ok = passwords.matches(body.password(), user.passwordHash()) && user.active();
        }
        if (!ok) {
            limiter.failed(login, ip, now);
            audit.record(user == null ? null : user.id(), "auth.login_failed", "user", null, "login=" + abbreviate(login));
            throw new ApiException(401, "invalid_credentials", INVALID);
        }

        limiter.succeeded(login, ip);
        var issued = sessions.create(user.id(), ip, request.getHeader("User-Agent"));
        audit.record(user.id(), "auth.login", "user", user.id(), null);
        return new LoginResponse(issued.token(), issued.expiresAt(),
                new CurrentUser(user.id(), user.login(), user.name(), user.role()));
    }

    @PostMapping("/auth/logout")
    @Transactional
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        String token = AuthUserResolver.bearerToken(request);
        if (token != null) {
            sessions.revoke(token).ifPresent(userId -> audit.record(userId, "auth.logout", "user", userId, null));
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public CurrentUser me(AuthUser user) {
        return new CurrentUser(user.id(), user.login(), user.name(), user.role());
    }

    private static ApiException rateLimited(Duration wait) {
        long seconds = Math.max(1, (wait.toMillis() + 999) / 1000);
        long minutes = Math.max(1, (seconds + 59) / 60);
        return new ApiException(429, "rate_limited",
                "Слишком много попыток. Повторите через " + minutes + " " + minutesWord(minutes) + ".",
                null, Map.of("Retry-After", Long.toString(seconds)));
    }

    static String minutesWord(long n) {
        long mod100 = n % 100, mod10 = n % 10;
        if (mod100 >= 11 && mod100 <= 14) return "минут";
        if (mod10 == 1) return "минуту";
        if (mod10 >= 2 && mod10 <= 4) return "минуты";
        return "минут";
    }

    private static String abbreviate(String s) {
        return s.length() > 64 ? s.substring(0, 64) : s;
    }
}
