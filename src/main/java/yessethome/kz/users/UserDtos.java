package yessethome.kz.users;

import java.time.Instant;

/** Request and response bodies for users and the session (contract schemas of the same names). */
public final class UserDtos {

    private UserDtos() {}

    public record User(String id, String login, String name, String role, boolean active, Instant createdAt) {
        static User of(UserRepository.UserRow u) {
            return new User(u.id(), u.login(), u.name(), u.role(), u.active(), u.createdAt());
        }
    }

    public record CurrentUser(String id, String login, String name, String role) {}

    public record UserCreate(String login, String name, String role, String password) {}

    public record UserUpdate(String name, String role, Boolean active, String password) {}

    public record LoginRequest(String login, String password) {}

    public record LoginResponse(String token, Instant expiresAt, CurrentUser user) {}
}
