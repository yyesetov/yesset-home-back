package yessethome.kz.users;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import yessethome.kz.common.Db;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class UserRepository {

    /** Stored account; {@code passwordHash} never leaves the server. */
    public record UserRow(String id, String login, String name, String role, boolean active,
                          String passwordHash, Instant createdAt) {}

    private static final RowMapper<UserRow> MAPPER = (rs, i) -> new UserRow(
            rs.getString("id"), rs.getString("login"), rs.getString("name"), rs.getString("role"),
            rs.getBoolean("active"), rs.getString("password_hash"), Db.instant(rs, "created_at"));

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<UserRow> findAll() {
        return jdbc.sql("select * from users order by created_at, seq").query(MAPPER).list();
    }

    public Optional<UserRow> findById(String id) {
        return jdbc.sql("select * from users where id = :id").param("id", id).query(MAPPER).optional();
    }

    public Optional<UserRow> findByIdForUpdate(String id) {
        return jdbc.sql("select * from users where id = :id for update").param("id", id).query(MAPPER).optional();
    }

    public Optional<UserRow> findByLogin(String login) {
        return jdbc.sql("select * from users where lower(login) = lower(:login)").param("login", login).query(MAPPER).optional();
    }

    public boolean loginTaken(String login) {
        return jdbc.sql("select exists(select 1 from users where lower(login) = lower(:login))")
                .param("login", login).query(Boolean.class).single();
    }

    public long count() {
        return jdbc.sql("select count(*) from users").query(Long.class).single();
    }

    /** Active admins other than {@code exceptId}, rows locked so two concurrent demotions cannot both pass. */
    public int otherActiveAdmins(String exceptId) {
        return jdbc.sql("select id from users where role = 'admin' and active and id <> :id for update")
                .param("id", exceptId).query(String.class).list().size();
    }

    public void insert(UserRow u) {
        jdbc.sql("""
                        insert into users (id, login, name, role, active, password_hash, created_at, updated_at)
                        values (:id, :login, :name, :role, :active, :hash, :createdAt, :createdAt)""")
                .param("id", u.id())
                .param("login", u.login())
                .param("name", u.name())
                .param("role", u.role())
                .param("active", u.active())
                .param("hash", u.passwordHash())
                .param("createdAt", Db.ts(u.createdAt()))
                .update();
    }

    public void update(String id, String name, String role, boolean active, String passwordHashOrNull) {
        jdbc.sql("""
                        update users set name = :name, role = :role, active = :active,
                               password_hash = coalesce(:hash, password_hash), updated_at = :now
                        where id = :id""")
                .param("id", id)
                .param("name", name)
                .param("role", role)
                .param("active", active)
                .param("hash", passwordHashOrNull)
                .param("now", Db.ts(Db.now()))
                .update();
    }
}
