package yessethome.kz.products;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Stored product, with economics. Leaves the server only through {@link View#of}. */
public record Product(String id, String sku, String name, String category, String collection, String supplier,
                      String material, String dimensions, String photoUrl, long price, long costPrice,
                      long shippingCost, int quantity, int reserved, int inTransit,
                      Instant createdAt, Instant updatedAt) {

    public static final List<String> CATEGORIES = List.of(
            "Диваны", "Кровати", "Кресла", "Комоды", "Тумбы", "Шкафы", "Журнальные столы", "Панели", "Книжные шкафчики");

    public static final String NO_COLLECTION = "Без коллекции";

    public Product withStock(int quantity, int reserved, int inTransit, Instant updatedAt) {
        return new Product(id, sku, name, category, collection, supplier, material, dimensions, photoUrl, price,
                costPrice, shippingCost, quantity, reserved, inTransit, createdAt, updatedAt);
    }

    /**
     * Response body. {@code costPrice} and {@code shippingCost} are omitted entirely (not nulled) for sellers;
     * {@code photoUrl} stays, as {@code null} when there is no photo.
     */
    public record View(String id, String sku, String name, String category, String collection, String supplier,
                       String material, String dimensions, String photoUrl, long price,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Long costPrice,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Long shippingCost,
                       int quantity, int reserved, int inTransit, Instant createdAt, Instant updatedAt) {

        public static View of(Product p, boolean admin) {
            return new View(p.id, p.sku, p.name, p.category, p.collection, p.supplier, p.material, p.dimensions,
                    p.photoUrl, p.price, admin ? p.costPrice : null, admin ? p.shippingCost : null,
                    p.quantity, p.reserved, p.inTransit, p.createdAt, p.updatedAt);
        }
    }

    /** {@code ProductInput} / {@code ProductCreate}; numbers as BigDecimal for exact validation. */
    public record Input(String id, String sku, String name, String category, String collection, String supplier,
                        String material, String dimensions, String photoUrl, BigDecimal price,
                        BigDecimal costPrice, BigDecimal shippingCost, BigDecimal initialQuantity) {}
}
