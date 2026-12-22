package yessethome.kz.common;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Audit journal: who did what and when. Written in the caller's transaction, so a rolled-back
 * change leaves no audit row. Never pass passwords or tokens in {@code details}.
 */
@Component
public class AuditLog {

    private final JdbcClient jdbc;

    public AuditLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(String userId, String action, String entity, String entityId, String details) {
        jdbc.sql("""
                        insert into audit_log (at, user_id, action, entity, entity_id, details, ip)
                        values (:at, :userId, :action, :entity, :entityId, :details, :ip)""")
                .param("at", Db.ts(Db.now()))
                .param("userId", userId)
                .param("action", action)
                .param("entity", entity)
                .param("entityId", entityId)
                .param("details", details)
                .param("ip", currentIp())
                .update();
    }

    private static String currentIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a) {
            HttpServletRequest r = a.getRequest();
            return r.getRemoteAddr();
        }
        return null;
    }
}
