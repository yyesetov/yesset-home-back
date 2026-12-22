package yessethome.kz.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import yessethome.kz.auth.Passwords;
import yessethome.kz.common.Db;
import yessethome.kz.common.YessetProperties;
import yessethome.kz.users.UserRepository;

import java.util.UUID;

/**
 * The first admin is created at deployment, never through the API: set
 * {@code YESSET_BOOTSTRAP_ADMIN_LOGIN} and {@code YESSET_BOOTSTRAP_ADMIN_PASSWORD}; it is used only
 * while the users table is empty.
 */
@Component
@Order(20)
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final Passwords passwords;
    private final YessetProperties.BootstrapAdmin config;

    public AdminBootstrap(UserRepository users, Passwords passwords, YessetProperties props) {
        this.users = users;
        this.passwords = passwords;
        this.config = props.bootstrapAdmin();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) return;
        if (config.login() == null || config.login().isBlank() || config.password() == null) {
            log.warn("No users yet. Set YESSET_BOOTSTRAP_ADMIN_LOGIN and YESSET_BOOTSTRAP_ADMIN_PASSWORD to create the first admin.");
            return;
        }
        Passwords.validate(config.password());
        users.insert(new UserRepository.UserRow(UUID.randomUUID().toString(), config.login().strip(), config.name(),
                "admin", true, passwords.hash(config.password()), Db.now()));
        log.info("Created the first admin '{}'.", config.login().strip());
    }
}
