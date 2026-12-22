package yessethome.kz.products;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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

import java.util.List;

@RestController
@RequestMapping("/api/v1/products")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @GetMapping
    public List<Product.View> list(AuthUser user) {
        return service.list().stream().map(p -> Product.View.of(p, user.admin())).toList();
    }

    @GetMapping("/{productId}")
    public Product.View get(AuthUser user, @PathVariable String productId) {
        return Product.View.of(service.get(productId), user.admin());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Product.View create(@AdminOnly AuthUser user, @RequestBody Product.Input body) {
        return Product.View.of(service.create(user, body), true);
    }

    @PutMapping("/{productId}")
    public Product.View update(@AdminOnly AuthUser user, @PathVariable String productId, @RequestBody Product.Input body) {
        return Product.View.of(service.update(user, productId, body), true);
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> delete(@AdminOnly AuthUser user, @PathVariable String productId) {
        service.delete(user, productId);
        return ResponseEntity.noContent().build();
    }
}
