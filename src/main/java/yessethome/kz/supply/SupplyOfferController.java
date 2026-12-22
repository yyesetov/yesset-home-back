package yessethome.kz.supply;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import yessethome.kz.auth.AdminOnly;
import yessethome.kz.auth.AuthUser;
import yessethome.kz.common.ApiException;
import yessethome.kz.common.Check;
import yessethome.kz.products.ProductRepository;

import java.math.BigDecimal;
import java.util.List;

/** Alternative supplier conditions for a product. Admin only (hidden in the UI for now). */
@RestController
@RequestMapping("/api/v1/supply-offers")
public class SupplyOfferController {

    public record SupplyOffer(String id, String productId, String supplier, String deliveryMethod, int deliveryDays,
                              long costPrice, long shippingCost) {}

    public record Input(String id, String productId, String supplier, String deliveryMethod, BigDecimal deliveryDays,
                        BigDecimal costPrice, BigDecimal shippingCost) {}

    private static final String REQUIRED = "Заполните обязательные поля.";
    private static final RowMapper<SupplyOffer> MAPPER = (rs, i) -> new SupplyOffer(rs.getString("id"),
            rs.getString("product_id"), rs.getString("supplier"), rs.getString("delivery_method"),
            rs.getInt("delivery_days"), rs.getLong("cost_price"), rs.getLong("shipping_cost"));

    private final JdbcClient jdbc;
    private final ProductRepository products;

    public SupplyOfferController(JdbcClient jdbc, ProductRepository products) {
        this.jdbc = jdbc;
        this.products = products;
    }

    @GetMapping
    public List<SupplyOffer> list(@AdminOnly AuthUser user, @RequestParam(required = false) String productId) {
        if (productId == null || productId.isBlank()) {
            return jdbc.sql("select * from supply_offers order by seq").query(MAPPER).list();
        }
        return jdbc.sql("select * from supply_offers where product_id = :pid order by seq")
                .param("pid", productId).query(MAPPER).list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public SupplyOffer create(@AdminOnly AuthUser user, @RequestBody Input b) {
        SupplyOffer o = validate(Check.clientIdOrNew(b.id()), b);
        try {
            jdbc.sql("""
                            insert into supply_offers (id, product_id, supplier, delivery_method, delivery_days, cost_price, shipping_cost)
                            values (:id, :pid, :supplier, :method, :days, :cost, :ship)""")
                    .params(params(o)).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Вариант с таким id уже существует.");
        }
        return o;
    }

    @PutMapping("/{offerId}")
    @Transactional
    public SupplyOffer update(@AdminOnly AuthUser user, @PathVariable String offerId, @RequestBody Input b) {
        boolean exists = jdbc.sql("select exists(select 1 from supply_offers where id = :id)")
                .param("id", offerId).query(Boolean.class).single();
        if (!exists) throw ApiException.notFound("Вариант");
        SupplyOffer o = validate(offerId, b);
        jdbc.sql("""
                        update supply_offers set product_id = :pid, supplier = :supplier, delivery_method = :method,
                            delivery_days = :days, cost_price = :cost, shipping_cost = :ship
                        where id = :id""")
                .params(params(o)).update();
        return o;
    }

    @DeleteMapping("/{offerId}")
    public ResponseEntity<Void> delete(@AdminOnly AuthUser user, @PathVariable String offerId) {
        int n = jdbc.sql("delete from supply_offers where id = :id").param("id", offerId).update();
        if (n == 0) throw ApiException.notFound("Вариант");
        return ResponseEntity.noContent().build();
    }

    private SupplyOffer validate(String id, Input b) {
        String productId = b.productId() == null ? "" : b.productId().strip();
        if (productId.isEmpty()) throw ApiException.validation("productId", "Выберите товар.");
        String supplier = Check.required(b.supplier(), 80, "supplier", REQUIRED, "Поставщик — не длиннее 80 символов.");
        String method = Check.required(b.deliveryMethod(), 80, "deliveryMethod", REQUIRED, "Способ доставки — не длиннее 80 символов.");
        int days = Check.intInRange(b.deliveryDays(), 0, 999, "deliveryDays", "Срок доставки — от 0 до 999 дней.");
        long cost = Check.money(b.costPrice(), "costPrice", "Проверьте цены.");
        long ship = Check.money(b.shippingCost(), "shippingCost", "Проверьте цены.");
        if (!products.exists(productId)) throw ApiException.notFound("Товар");
        return new SupplyOffer(id, productId, supplier, method, days, cost, ship);
    }

    private static java.util.Map<String, Object> params(SupplyOffer o) {
        return java.util.Map.of("id", o.id(), "pid", o.productId(), "supplier", o.supplier(), "method", o.deliveryMethod(),
                "days", o.deliveryDays(), "cost", o.costPrice(), "ship", o.shippingCost());
    }
}
