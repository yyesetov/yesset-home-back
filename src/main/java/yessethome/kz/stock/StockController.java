package yessethome.kz.stock;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import yessethome.kz.auth.AuthUser;
import yessethome.kz.products.Product;

import java.util.List;

@RestController
@RequestMapping("/api/v1/stock-movements")
public class StockController {

    public record Created(StockMovement.View movement, Product.View product) {}

    private final StockService service;

    public StockController(StockService service) {
        this.service = service;
    }

    @GetMapping
    public List<StockMovement.View> list(AuthUser user, @RequestParam(required = false) String productId) {
        return service.list(productId).stream().map(m -> StockMovement.View.of(m, user.admin())).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Created create(AuthUser user, @RequestBody StockMovement.Create body) {
        var r = service.record(user, body);
        return new Created(StockMovement.View.of(r.movement(), user.admin()), Product.View.of(r.product(), user.admin()));
    }
}
