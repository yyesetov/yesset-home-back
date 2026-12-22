package yessethome.kz.settings;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import yessethome.kz.auth.AdminOnly;
import yessethome.kz.auth.AuthUser;

@RestController
@RequestMapping("/api/v1")
public class SettingsController {

    private final SettingsService service;

    public SettingsController(SettingsService service) {
        this.service = service;
    }

    @GetMapping("/settings")
    public Settings.View get(AuthUser user) {
        return Settings.View.of(service.get(), user.admin());
    }

    @PutMapping("/settings")
    public Settings.View put(@AdminOnly AuthUser user, @RequestBody Settings.Input body) {
        return Settings.View.of(service.replace(user, body), true);
    }

    /** Public: buyers see the showroom name and where it is. */
    @GetMapping("/showroom")
    public Settings.Showroom showroom() {
        Settings s = service.get();
        return new Settings.Showroom("YESSET home", s.city(), s.location());
    }
}
