package yessethome.kz.users;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yessethome.kz.auth.AuthUser;
import yessethome.kz.auth.Passwords;
import yessethome.kz.auth.SessionStore;
import yessethome.kz.common.ApiException;
import yessethome.kz.common.AuditLog;
import yessethome.kz.common.Check;
import yessethome.kz.common.Db;
import yessethome.kz.users.UserDtos.User;
import yessethome.kz.users.UserDtos.UserCreate;
import yessethome.kz.users.UserDtos.UserUpdate;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class UserService {

    static final Pattern LOGIN = Pattern.compile("^[a-zA-Z0-9._-]{3,32}$");
    static final String SELF_LOCKOUT = "Нельзя отключить себя или снять с себя роль администратора.";
    static final String LAST_ADMIN = "Нельзя отключить или понизить последнего активного администратора.";

    private final UserRepository users;
    private final SessionStore sessions;
    private final Passwords passwords;
    private final AuditLog audit;

    public UserService(UserRepository users, SessionStore sessions, Passwords passwords, AuditLog audit) {
        this.users = users;
        this.sessions = sessions;
        this.passwords = passwords;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<User> list() {
        return users.findAll().stream().map(User::of).toList();
    }

    @Transactional
    public User create(AuthUser actor, UserCreate b) {
        String login = b.login() == null ? "" : b.login().strip();
        if (!LOGIN.matcher(login).matches()) {
            throw ApiException.field("validation_failed", "login",
                    "Логин: 3–32 символа, латиница, цифры, точка, дефис, подчёркивание.");
        }
        if (users.loginTaken(login)) throw duplicateLogin();
        String name = Check.required(b.name(), 80, "name", "Укажите имя.", "Имя — не длиннее 80 символов.");
        String role = role(b.role());
        String password = Passwords.validate(b.password());

        var row = new UserRepository.UserRow(UUID.randomUUID().toString(), login, name, role, true,
                passwords.hash(password), Db.now());
        try {
            users.insert(row);
        } catch (DuplicateKeyException e) {
            throw duplicateLogin();
        }
        audit.record(actor.id(), "user.create", "user", row.id(), "login=" + login + " role=" + role);
        return User.of(row);
    }

    @Transactional
    public User update(AuthUser actor, String id, UserUpdate b) {
        var current = users.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Пользователь"));
        String name = Check.required(b.name(), 80, "name", "Укажите имя.", "Имя — не длиннее 80 символов.");
        String role = role(b.role());
        if (b.active() == null) throw ApiException.validation("active", "Укажите, активен ли пользователь.");
        boolean active = b.active();

        boolean losesAdmin = current.active() && "admin".equals(current.role()) && (!active || !"admin".equals(role));
        if (current.id().equals(actor.id()) && losesAdmin) throw new ApiException(422, "self_lockout", SELF_LOCKOUT);
        if (losesAdmin && users.otherActiveAdmins(current.id()) == 0) throw new ApiException(422, "self_lockout", LAST_ADMIN);

        String newHash = b.password() == null ? null : passwords.hash(Passwords.validate(b.password()));
        users.update(id, name, role, active, newHash);

        // Revoke sessions so the change applies at once: password reset, deactivation, role change.
        boolean revoke = newHash != null || !active || !role.equals(current.role());
        if (revoke) sessions.revokeAll(id);

        audit.record(actor.id(), "user.update", "user", id,
                "role=" + role + " active=" + active + (newHash != null ? " password_reset" : "") + (revoke ? " sessions_revoked" : ""));
        return new User(id, current.login(), name, role, active, current.createdAt());
    }

    private static String role(String role) {
        if (!"admin".equals(role) && !"seller".equals(role)) throw ApiException.validation("role", "Выберите роль.");
        return role;
    }

    private static ApiException duplicateLogin() {
        return ApiException.field("duplicate_login", "login", "Такой логин уже занят.");
    }
}
