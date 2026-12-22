package yessethome.kz.products;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yessethome.kz.auth.AuthUser;
import yessethome.kz.common.ApiException;
import yessethome.kz.common.AuditLog;
import yessethome.kz.common.Check;
import yessethome.kz.common.Db;
import yessethome.kz.stock.MovementType;
import yessethome.kz.stock.StockService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
public class ProductService {

    private static final String PRICES = "Проверьте цены.";

    private final ProductRepository repo;
    private final StockService stock;
    private final AuditLog audit;

    public ProductService(ProductRepository repo, StockService stock, AuditLog audit) {
        this.repo = repo;
        this.stock = stock;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Product> list() {
        return repo.findAll();
    }

    @Transactional(readOnly = true)
    public Product get(String id) {
        return repo.findById(id).orElseThrow(() -> ApiException.notFound("Товар"));
    }

    /** Creates the product and, when {@code initialQuantity > 0}, its {@code initial} movement — one transaction. */
    @Transactional
    public Product create(AuthUser actor, Product.Input b) {
        Instant now = Db.now();
        Product card = card(b, Check.clientIdOrNew(b.id()), now, now);
        int initial = b.initialQuantity() == null ? 0
                : Check.intInRange(b.initialQuantity(), 0, MovementType.MAX_COUNTER, "initialQuantity", "Проверьте начальный остаток.");
        if (repo.exists(card.id())) throw ApiException.conflict("Товар с таким id уже существует.");
        if (repo.skuTaken(card.sku(), null)) throw duplicateSku();

        Product created = card.withStock(initial, 0, 0, now);
        insertOrTranslate(created);
        if (initial > 0) stock.recordInitial(card, initial, actor.id());
        audit.record(actor.id(), "product.create", "product", created.id(), "sku=" + created.sku() + " initialQuantity=" + initial);
        return created;
    }

    /** Card only: never changes stock counters or createdAt. */
    @Transactional
    public Product update(AuthUser actor, String id, Product.Input b) {
        Product current = repo.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Товар"));
        Product next = card(b, id, current.createdAt(), Db.now())
                .withStock(current.quantity(), current.reserved(), current.inTransit(), Db.now());
        if (repo.skuTaken(next.sku(), id)) throw duplicateSku();
        try {
            repo.updateCard(next);
        } catch (DuplicateKeyException e) {
            throw duplicateSku();
        }
        audit.record(actor.id(), "product.update", "product", id, "sku=" + next.sku() + " price=" + next.price());
        return next;
    }

    @Transactional
    public void delete(AuthUser actor, String id) {
        Product p = repo.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Товар"));
        repo.delete(id);
        audit.record(actor.id(), "product.delete", "product", id, "sku=" + p.sku() + " name=" + p.name());
    }

    private void insertOrTranslate(Product p) {
        try {
            repo.insert(p);
        } catch (DuplicateKeyException e) {
            if (Db.violates(e, ProductRepository.SKU_INDEX)) throw duplicateSku();
            throw ApiException.conflict("Товар с таким id уже существует.");
        }
    }

    /** Validates and normalizes the card fields (ProductInput). Stock counters start at zero. */
    static Product card(Product.Input b, String id, Instant createdAt, Instant updatedAt) {
        String name = Check.required(b.name(), 120, "name", "Укажите название.", "Название — не длиннее 120 символов.");
        String sku = Check.required(b.sku(), 40, "sku", "Укажите артикул.", "Артикул — не длиннее 40 символов.");
        if (b.category() == null || !Product.CATEGORIES.contains(b.category().strip())) {
            throw ApiException.validation("category", "Выберите категорию.");
        }
        String category = b.category().strip();
        String collection = Check.optional(b.collection(), 80, "collection", "Коллекция — не длиннее 80 символов.");
        if (collection.isEmpty()) collection = Product.NO_COLLECTION;
        String supplier = Check.optional(b.supplier(), 80, "supplier", "Поставщик — не длиннее 80 символов.");
        String material = Check.optional(b.material(), 160, "material", "Материал — не длиннее 160 символов.");
        String dimensions = Check.optional(b.dimensions(), 60, "dimensions", "Размеры — не длиннее 60 символов.");
        String photoUrl = Check.nullable(b.photoUrl(), 500, "photoUrl", "Слишком длинная ссылка на фото.");
        if (photoUrl != null && photoUrl.isEmpty()) photoUrl = null;
        long price = money(b.price(), "price");
        long costPrice = money(b.costPrice(), "costPrice");
        long shippingCost = money(b.shippingCost(), "shippingCost");
        return new Product(id, sku, name, category, collection, supplier, material, dimensions, photoUrl,
                price, costPrice, shippingCost, 0, 0, 0, createdAt, updatedAt);
    }

    private static long money(BigDecimal v, String field) {
        return Check.money(v, field, PRICES);
    }

    private static ApiException duplicateSku() {
        return ApiException.field("duplicate_sku", "sku", "Такой артикул уже существует.");
    }
}
