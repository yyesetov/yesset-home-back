package yessethome.kz.catalog;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import yessethome.kz.products.Product;
import yessethome.kz.products.ProductService;

import java.util.List;

/** Public, no token: products as buyers see them. No stock counts, supplier or economics. */
@RestController
@RequestMapping("/api/v1/catalog")
public class CatalogController {

    public record CatalogItem(String id, String name, String category, String collection, String material,
                              String dimensions, String photoUrl, long price, String availability) {

        static CatalogItem of(Product p) {
            return new CatalogItem(p.id(), p.name(), p.category(), p.collection(), p.material(), p.dimensions(),
                    p.photoUrl(), p.price(), CatalogController.availability(p));
        }
    }

    private final ProductService products;

    public CatalogController(ProductService products) {
        this.products = products;
    }

    @GetMapping
    public List<CatalogItem> list() {
        return products.list().stream().map(CatalogItem::of).toList();
    }

    @GetMapping("/{productId}")
    public CatalogItem get(@PathVariable String productId) {
        return CatalogItem.of(products.get(productId));
    }

    static String availability(Product p) {
        if (p.quantity() - p.reserved() > 0) return "in_stock";
        if (p.reserved() > 0) return "reserved";
        if (p.inTransit() > 0) return "in_transit";
        return "out_of_stock";
    }
}
