package yessethome.kz.stock;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yessethome.kz.auth.AuthUser;
import yessethome.kz.common.ApiException;
import yessethome.kz.common.AuditLog;
import yessethome.kz.common.Check;
import yessethome.kz.common.Db;
import yessethome.kz.products.Product;
import yessethome.kz.products.ProductRepository;
import yessethome.kz.settings.Settings;
import yessethome.kz.settings.SettingsService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The only place where stock counters change. */
@Service
public class StockService {

    public record Recorded(StockMovement movement, Product product) {}

    private static final RowMapper<StockMovement> MAPPER = (rs, i) -> {
        long unitPrice = rs.getLong("unit_price");
        return new StockMovement(
                rs.getString("id"), rs.getString("product_id"), rs.getString("product_name"), rs.getString("product_sku"),
                rs.getString("type"), rs.getInt("quantity"), rs.wasNull() ? null : unitPrice, rs.getString("payment_method"),
                new Economics(rs.getBigDecimal("commission_rate"), rs.getBigDecimal("tax_rate"), rs.getLong("revenue"),
                        rs.getLong("commission"), rs.getLong("tax"), rs.getLong("profit")),
                rs.getString("note"), rs.getInt("balance_after"), rs.getString("user_id"), Db.instant(rs, "created_at"));
    };

    private final JdbcClient jdbc;
    private final ProductRepository products;
    private final SettingsService settings;
    private final AuditLog audit;

    public StockService(JdbcClient jdbc, ProductRepository products, SettingsService settings, AuditLog audit) {
        this.jdbc = jdbc;
        this.products = products;
        this.settings = settings;
        this.audit = audit;
    }

    /** Journal, oldest first (contract). */
    @Transactional(readOnly = true)
    public List<StockMovement> list(String productId) {
        if (productId == null || productId.isBlank()) {
            return jdbc.sql("select * from stock_movements order by created_at, seq").query(MAPPER).list();
        }
        return jdbc.sql("select * from stock_movements where product_id = :pid order by created_at, seq")
                .param("pid", productId).query(MAPPER).list();
    }

    /**
     * Read with a row lock, check, write the movement, update the product — one transaction, so two sellers
     * cannot sell the same last unit twice.
     */
    @Transactional
    public Recorded record(AuthUser actor, StockMovement.Create b) {
        String productId = b.productId() == null ? "" : b.productId().strip();
        if (productId.isEmpty()) throw ApiException.validation("productId", "Выберите товар.");
        MovementType type = MovementType.of(b.type()).filter(t -> t != MovementType.INITIAL)
                .orElseThrow(() -> ApiException.validation("type", "Неизвестный тип операции."));
        int n = Check.intInRange(b.quantity(), 1, MovementType.MAX_COUNTER, "quantity", "Количество — целое число от 1 до 999 999.");

        Long unitPrice = null;
        String paymentMethod = null;
        if (type.isSale()) {
            if (b.unitPrice() == null || !Check.isInteger(b.unitPrice()) || b.unitPrice().signum() <= 0
                    || b.unitPrice().compareTo(BigDecimal.valueOf(Check.MAX_MONEY)) > 0) {
                throw ApiException.validation("unitPrice", "Укажите цену за единицу.");
            }
            unitPrice = b.unitPrice().longValueExact();
            if (!"card".equals(b.paymentMethod()) && !"installment".equals(b.paymentMethod())) {
                throw ApiException.validation("paymentMethod", "Укажите способ оплаты.");
            }
            paymentMethod = b.paymentMethod();
        } else if (b.unitPrice() != null) {
            unitPrice = Check.money(b.unitPrice(), "unitPrice", "Проверьте цену за единицу.");
        }
        String note = Check.optional(b.note(), 300, "note", "Комментарий — не длиннее 300 символов.");
        String id = Check.clientIdOrNew(b.id());
        if (movementExists(id)) throw ApiException.conflict("Операция с таким id уже записана.");

        Product before = products.findByIdForUpdate(productId).orElseThrow(() -> ApiException.notFound("Товар"));
        Recorded r = apply(before, type, n, unitPrice, paymentMethod, note, id, actor.id(), settings.get());
        audit.record(actor.id(), "stock." + type.code, "product", before.id(),
                "movement=" + id + " quantity=" + n + " balanceAfter=" + r.movement().balanceAfter());
        return r;
    }

    /**
     * {@code initial} movement for a product created in the caller's transaction. The product row is
     * already inserted with its final counters; this only writes the journal entry.
     */
    public Recorded recordInitial(Product blank, int n, String userId) {
        return apply(blank, MovementType.INITIAL, n, null, null, "", UUID.randomUUID().toString(), userId, null);
    }

    private Recorded apply(Product before, MovementType type, int n, Long unitPriceOrNull, String paymentMethod,
                           String note, String id, String userId, Settings s) {
        int[] c = type.apply(before.quantity(), before.reserved(), before.inTransit(), n)
                .orElseThrow(() -> new ApiException(422, "insufficient_stock", "Недостаточно единиц для операции."));
        Instant now = Db.now();
        Product after = before.withStock(c[0], c[1], c[2], now);

        long unitPrice = unitPriceOrNull != null ? unitPriceOrNull : before.price();
        Economics e = Economics.NONE;
        if (type.isSale()) {
            BigDecimal commissionRate = "installment".equals(paymentMethod) ? s.installmentPaymentRate() : s.cardPaymentRate();
            e = Economics.of(type, n, unitPrice, before.costPrice(), before.shippingCost(), commissionRate, s.taxRate());
        }
        var m = new StockMovement(id, before.id(), before.name(), before.sku(), type.code, n, unitPrice, paymentMethod,
                e, note, after.quantity(), userId, now);

        if (type != MovementType.INITIAL) products.updateStock(after);
        try {
            insert(m);
        } catch (DuplicateKeyException ex) {
            throw ApiException.conflict("Операция с таким id уже записана.");
        }
        return new Recorded(m, after);
    }

    private boolean movementExists(String id) {
        return jdbc.sql("select exists(select 1 from stock_movements where id = :id)").param("id", id).query(Boolean.class).single();
    }

    private void insert(StockMovement m) {
        Economics e = m.economics();
        jdbc.sql("""
                        insert into stock_movements (id, product_id, product_name, product_sku, type, quantity, unit_price,
                            payment_method, commission_rate, tax_rate, commission, tax, revenue, profit, balance_after,
                            note, user_id, created_at)
                        values (:id, :productId, :productName, :productSku, :type, :quantity, :unitPrice,
                            :paymentMethod, :commissionRate, :taxRate, :commission, :tax, :revenue, :profit, :balanceAfter,
                            :note, :userId, :createdAt)""")
                .param("id", m.id()).param("productId", m.productId()).param("productName", m.productName())
                .param("productSku", m.productSku()).param("type", m.type()).param("quantity", m.quantity())
                .param("unitPrice", m.unitPrice()).param("paymentMethod", m.paymentMethod())
                .param("commissionRate", e.commissionRate()).param("taxRate", e.taxRate())
                .param("commission", e.commission()).param("tax", e.tax()).param("revenue", e.revenue())
                .param("profit", e.profit()).param("balanceAfter", m.balanceAfter()).param("note", m.note())
                .param("userId", m.userId()).param("createdAt", Db.ts(m.createdAt()))
                .update();
    }
}
