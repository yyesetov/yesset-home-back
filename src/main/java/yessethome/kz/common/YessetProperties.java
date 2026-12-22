package yessethome.kz.common;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties("yesset")
public record YessetProperties(
        @DefaultValue Cors cors,
        @DefaultValue("false") boolean hsts,
        @DefaultValue("12h") Duration sessionTtl,
        @DefaultValue Photos photos,
        @DefaultValue BootstrapAdmin bootstrapAdmin) {

    /** Origins allowed to call the API from a browser. Empty = same origin only (no CORS headers). */
    public record Cors(@DefaultValue List<String> allowedOrigins) {}

    /**
     * @param dir       directory where uploaded JPEGs are kept
     * @param urlPrefix public prefix of {@code Photo.url}; must be reachable by the browser
     *                  (absolute when the frontend runs on another origin)
     */
    public record Photos(@DefaultValue("./data/photos") String dir,
                         @DefaultValue("/api/v1/photos") String urlPrefix) {}

    /** First admin, created on startup only when the users table is empty. */
    public record BootstrapAdmin(String login, String password, @DefaultValue("Администратор") String name) {}
}
