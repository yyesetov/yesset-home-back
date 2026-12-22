package yessethome.kz.auth;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import yessethome.kz.common.Db;
import yessethome.kz.common.YessetProperties;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Opaque bearer tokens (not JWT, so they can be revoked instantly). Only SHA-256 of a token is stored:
 * a database leak does not let anyone sign in.
 */
@Component
public class SessionStore {

    public record Issued(String token, Instant expiresAt) {}

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final Duration ttl;

    public SessionStore(JdbcClient jdbc, YessetProperties props) {
        this.jdbc = jdbc;
        this.ttl = props.sessionTtl();
    }

    public Issued create(String userId, String ip, String userAgent) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant now = Db.now();
        Instant expiresAt = now.plus(ttl);
        jdbc.sql("""
                        insert into sessions (id, user_id, token_hash, created_at, expires_at, ip, user_agent)
                        values (:id, :userId, :hash, :createdAt, :expiresAt, :ip, :ua)""")
                .param("id", UUID.randomUUID())
                .param("userId", userId)
                .param("hash", hash(token))
                .param("createdAt", Db.ts(now))
                .param("expiresAt", Db.ts(expiresAt))
                .param("ip", ip)
                .param("ua", userAgent == null ? null : userAgent.substring(0, Math.min(300, userAgent.length())))
                .update();
        return new Issued(token, expiresAt);
    }

    /** The user behind a live token: exists, not revoked, not expired, user active. */
    public Optional<AuthUser> resolve(String token) {
        return jdbc.sql("""
                        select u.id, u.login, u.name, u.role
                        from sessions s join users u on u.id = s.user_id
                        where s.token_hash = :hash and s.revoked_at is null and s.expires_at > :now and u.active""")
                .param("hash", hash(token))
                .param("now", Db.ts(Db.now()))
                .query((rs, i) -> new AuthUser(rs.getString("id"), rs.getString("login"), rs.getString("name"), rs.getString("role")))
                .optional();
    }

    /** Revokes one token; returns the owner's id when it was live. */
    public Optional<String> revoke(String token) {
        return jdbc.sql("update sessions set revoked_at = :now where token_hash = :hash and revoked_at is null returning user_id")
                .param("now", Db.ts(Db.now()))
                .param("hash", hash(token))
                .query(String.class)
                .optional();
    }

    public void revokeAll(String userId) {
        jdbc.sql("update sessions set revoked_at = :now where user_id = :userId and revoked_at is null")
                .param("now", Db.ts(Db.now()))
                .param("userId", userId)
                .update();
    }

    /** Housekeeping: drop sessions that ended more than 30 days ago. */
    @Scheduled(cron = "0 17 4 * * *")
    public void purge() {
        Instant cutoff = Db.now().minus(Duration.ofDays(30));
        jdbc.sql("delete from sessions where expires_at < :cutoff or revoked_at < :cutoff")
                .param("cutoff", Db.ts(cutoff))
                .update();
    }

    static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
