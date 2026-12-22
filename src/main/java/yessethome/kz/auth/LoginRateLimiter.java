package yessethome.kz.auth;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Failed sign-in counter: 5 failures per (login, IP) and 20 per IP within 15 minutes.
 * Kept in memory — fine for one instance; move to Redis/a table when running several.
 */
@Component
public class LoginRateLimiter {

    static final Duration WINDOW = Duration.ofMinutes(15);
    static final int PER_LOGIN_AND_IP = 5;
    static final int PER_IP = 20;

    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    /** How long the caller must wait, if blocked right now. */
    public Optional<Duration> blockedFor(String login, String ip, Instant now) {
        Duration a = wait(pairKey(login, ip), PER_LOGIN_AND_IP, now);
        Duration b = wait(ipKey(ip), PER_IP, now);
        Duration max = a.compareTo(b) >= 0 ? a : b;
        return max.isZero() ? Optional.empty() : Optional.of(max);
    }

    public void failed(String login, String ip, Instant now) {
        add(pairKey(login, ip), now);
        add(ipKey(ip), now);
    }

    /** A successful sign-in clears the counter for this login (the per-IP counter stays). */
    public void succeeded(String login, String ip) {
        failures.remove(pairKey(login, ip));
    }

    @Scheduled(fixedDelay = 15 * 60 * 1000)
    public void purge() {
        Instant cutoff = Instant.now().minus(WINDOW);
        failures.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                prune(e.getValue(), cutoff);
                return e.getValue().isEmpty();
            }
        });
    }

    private Duration wait(String key, int limit, Instant now) {
        Deque<Instant> q = failures.get(key);
        if (q == null) return Duration.ZERO;
        synchronized (q) {
            prune(q, now.minus(WINDOW));
            if (q.size() < limit) return Duration.ZERO;
            // blocked until enough old failures fall out of the window
            Instant unblock = q.stream().skip(q.size() - limit).findFirst().orElseThrow().plus(WINDOW);
            return Duration.between(now, unblock);
        }
    }

    private void add(String key, Instant now) {
        Deque<Instant> q = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            q.addLast(now);
            while (q.size() > PER_IP) q.removeFirst();
        }
    }

    private static void prune(Deque<Instant> q, Instant cutoff) {
        while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) q.removeFirst();
    }

    private static String pairKey(String login, String ip) {
        return "l:" + login.toLowerCase(Locale.ROOT) + "|" + ip;
    }

    private static String ipKey(String ip) {
        return "ip:" + ip;
    }

    /** For tests. */
    public void reset() {
        failures.clear();
    }
}
