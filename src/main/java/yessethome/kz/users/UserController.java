package yessethome.kz.users;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import yessethome.kz.auth.AdminOnly;
import yessethome.kz.auth.AuthUser;
import yessethome.kz.users.UserDtos.User;
import yessethome.kz.users.UserDtos.UserCreate;
import yessethome.kz.users.UserDtos.UserUpdate;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @GetMapping
    public List<User> list(@AdminOnly AuthUser actor) {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public User create(@AdminOnly AuthUser actor, @RequestBody UserCreate body) {
        return service.create(actor, body);
    }

    @PutMapping("/{userId}")
    public User update(@AdminOnly AuthUser actor, @PathVariable String userId, @RequestBody UserUpdate body) {
        return service.update(actor, userId, body);
    }
}
