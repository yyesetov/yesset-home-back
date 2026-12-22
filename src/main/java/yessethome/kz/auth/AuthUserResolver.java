package yessethome.kz.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import yessethome.kz.common.ApiException;

/**
 * Resolves {@link AuthUser} parameters from {@code Authorization: Bearer <token>}.
 * Parameters are resolved in declaration order, so put {@code AuthUser} first: the access check then
 * runs before the request body is parsed and validated.
 */
@Component
public class AuthUserResolver implements HandlerMethodArgumentResolver {

    private final SessionStore sessions;

    public AuthUserResolver(SessionStore sessions) {
        this.sessions = sessions;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == AuthUser.class;
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mav,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        String token = bearerToken(request);
        AuthUser user = token == null ? null : sessions.resolve(token).orElse(null);
        if (user == null) throw ApiException.unauthorized();
        if (parameter.hasParameterAnnotation(AdminOnly.class)) user.requireAdmin();
        return user;
    }

    public static String bearerToken(HttpServletRequest request) {
        String header = request == null ? null : request.getHeader("Authorization");
        if (header == null || header.length() < 7 || !header.regionMatches(true, 0, "Bearer ", 0, 7)) return null;
        String token = header.substring(7).strip();
        return token.isEmpty() || token.length() > 200 ? null : token;
    }
}
