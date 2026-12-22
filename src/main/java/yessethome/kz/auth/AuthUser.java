package yessethome.kz.auth;

import yessethome.kz.common.ApiException;

/**
 * The signed-in staff member. Declare it as a controller parameter to require a valid token
 * (401 otherwise); add {@link AdminOnly} to also require the admin role (403 otherwise).
 */
public record AuthUser(String id, String login, String name, String role) {

    public boolean admin() {
        return "admin".equals(role);
    }

    public AuthUser requireAdmin() {
        if (!admin()) throw ApiException.forbidden();
        return this;
    }
}
