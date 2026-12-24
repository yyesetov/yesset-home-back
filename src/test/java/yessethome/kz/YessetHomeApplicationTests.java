package yessethome.kz;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;
import yessethome.kz.auth.LoginRateLimiter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** The acceptance checklist of docs/BACKEND.md §6, against a real PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yesset.bootstrap-admin.login=root",
        "yesset.bootstrap-admin.password=root-password-1",
        "yesset.photos.dir=target/test-photos"})
@Import(TestcontainersConfig.class)
class YessetHomeApplicationTests {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @LocalServerPort int port;
    @Autowired LoginRateLimiter limiter;

    Api api;
    String admin;

    @BeforeEach
    void setUp() {
        limiter.reset();
        api = new Api(port);
        admin = api.login("root", "root-password-1");
    }

    // ── helpers ───────────────────────────────────────────────

    static String uniq(String prefix) {
        return prefix + SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6);
    }

    String createUser(String role) {
        String login = uniq(role).replace("-", ".");
        var r = api.post("/users", admin, Map.of("login", login, "name", "Тест", "role", role, "password", "password-123"));
        assertThat(r.status()).isEqualTo(201);
        return login;
    }

    String sellerToken() {
        return api.login(createUser("seller"), "password-123");
    }

    JsonNode createProduct(int initialQuantity) {
        return createProduct(uniq("SKU"), initialQuantity, 300_000, 50_000, 1_000_000);
    }

    JsonNode createProduct(String sku, int initialQuantity, long cost, long ship, long price) {
        Map<String, Object> body = new HashMap<>(Map.of("sku", sku, "name", "Диван Тест", "category", "Диваны",
                "price", price, "costPrice", cost, "shippingCost", ship, "initialQuantity", initialQuantity));
        var r = api.post("/products", admin, body);
        assertThat(r.status()).as(r.raw().body()).isEqualTo(201);
        return r.json();
    }

    Api.Res move(String token, String productId, String type, int n, Long unitPrice, String payment) {
        Map<String, Object> body = new HashMap<>(Map.of("productId", productId, "type", type, "quantity", n));
        if (unitPrice != null) body.put("unitPrice", unitPrice);
        if (payment != null) body.put("paymentMethod", payment);
        return api.post("/stock-movements", token, body);
    }

    void assertProblem(Api.Res r, int status, String code) {
        assertThat(r.status()).as(r.raw().body()).isEqualTo(status);
        assertThat(r.header("Content-Type")).startsWith("application/problem+json");
        assertThat(r.code()).isEqualTo(code);
        assertThat(r.json().path("detail").asString()).matches(".*[А-Яа-яЁё].*");
    }

    // ── checklist ─────────────────────────────────────────────

    @Test
    void publicEndpointsWithoutToken_protectedOnesAre401() {
        assertThat(api.get("/catalog", null).status()).isEqualTo(200);
        var showroom = api.get("/showroom", null);
        assertThat(showroom.status()).isEqualTo(200);
        assertThat(showroom.json().get("name").asString()).isEqualTo("YESSET home");
        assertProblem(api.get("/products", null), 401, "unauthorized");
        assertProblem(api.get("/me", null), 401, "unauthorized");
        assertProblem(api.get("/products", "garbage-token"), 401, "unauthorized");
        assertThat(api.get("/catalog", null).header("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void catalogHasNoStockOrEconomics_andComputesAvailability() {
        JsonNode p = createProduct(2);
        String id = p.get("id").asString();
        JsonNode item = api.get("/catalog/" + id, null).json();
        assertThat(item.get("availability").asString()).isEqualTo("in_stock");
        assertThat(item.has("quantity") || item.has("costPrice") || item.has("supplier")).isFalse();

        String seller = sellerToken();
        assertThat(move(seller, id, "reserve", 2, null, null).status()).isEqualTo(201);
        assertThat(api.get("/catalog/" + id, null).json().get("availability").asString()).isEqualTo("reserved");

        JsonNode empty = createProduct(0);
        String eid = empty.get("id").asString();
        assertThat(api.get("/catalog/" + eid, null).json().get("availability").asString()).isEqualTo("out_of_stock");
        move(seller, eid, "supplier_order", 3, null, null);
        assertThat(api.get("/catalog/" + eid, null).json().get("availability").asString()).isEqualTo("in_transit");
        assertProblem(api.get("/catalog/nope", null), 404, "not_found");
    }

    @Test
    void wrongPasswordAndUnknownLoginGiveTheSameAnswer() {
        var wrong = api.post("/auth/login", null, Map.of("login", "ROOT", "password", "nope-nope-nope"));
        var unknown = api.post("/auth/login", null, Map.of("login", "nobody-here", "password", "nope-nope-nope"));
        assertProblem(wrong, 401, "invalid_credentials");
        assertThat(unknown.raw().body()).isEqualTo(wrong.raw().body());
        // login is case-insensitive and trimmed
        assertThat(api.post("/auth/login", null, Map.of("login", "  RooT ", "password", "root-password-1")).status()).isEqualTo(200);
    }

    @Test
    void sixthFailedAttemptIsRateLimited() {
        for (int i = 0; i < 5; i++) {
            assertThat(api.post("/auth/login", null, Map.of("login", "root", "password", "bad-" + i)).status()).isEqualTo(401);
        }
        var r = api.post("/auth/login", null, Map.of("login", "root", "password", "root-password-1"));
        assertProblem(r, 429, "rate_limited");
        assertThat(Integer.parseInt(r.header("Retry-After"))).isPositive();
    }

    @Test
    void sellerNeverSeesEconomics() {
        String seller = sellerToken();
        JsonNode p = createProduct(3);
        String id = p.get("id").asString();

        JsonNode products = api.get("/products", seller).json();
        assertThat(products.size()).isPositive();
        products.forEach(x -> assertThat(x.has("costPrice") || x.has("shippingCost")).isFalse());
        assertThat(api.get("/products", admin).json().get(0).has("costPrice")).isTrue();

        var sale = move(seller, id, "sale", 1, 1_000_000L, "card");
        assertThat(sale.status()).isEqualTo(201);
        JsonNode m = sale.json().get("movement");
        for (String f : List.of("commissionRate", "taxRate", "commission", "tax", "profit")) assertThat(m.has(f)).as(f).isFalse();
        assertThat(m.get("revenue").asLong()).isEqualTo(1_000_000);
        assertThat(sale.json().get("product").has("costPrice")).isFalse();

        api.get("/stock-movements", seller).json().forEach(x -> assertThat(x.has("profit") || x.has("commission")).isFalse());

        JsonNode settings = api.get("/settings", seller).json();
        assertThat(settings.propertyNames()).containsExactlyInAnyOrder("ownerName", "city", "location");

        assertProblem(api.get("/users", seller), 403, "forbidden");
        assertProblem(api.post("/products", seller, Map.of("sku", "x")), 403, "forbidden");
        assertProblem(api.put("/settings", seller, Map.of()), 403, "forbidden");
        assertProblem(api.get("/supply-offers", seller), 403, "forbidden");
        assertThat(api.get("/plan-items", seller).status()).isEqualTo(200);
    }

    @Test
    void deactivationAndPasswordResetRevokeTokensAtOnce() {
        String login = createUser("seller");
        String token = api.login(login, "password-123");
        String id = api.get("/me", token).json().get("id").asString();

        assertThat(api.put("/users/" + id, admin, Map.of("name", "Тест", "role", "seller", "active", true,
                "password", "new-password-1")).status()).isEqualTo(200);
        assertProblem(api.get("/me", token), 401, "unauthorized");
        assertThat(api.post("/auth/login", null, Map.of("login", login, "password", "password-123")).status()).isEqualTo(401);

        String token2 = api.login(login, "new-password-1");
        assertThat(api.put("/users/" + id, admin, Map.of("name", "Тест", "role", "seller", "active", false)).status()).isEqualTo(200);
        assertProblem(api.get("/products", token2), 401, "unauthorized");
        assertProblem(api.post("/auth/login", null, Map.of("login", login, "password", "new-password-1")), 401, "invalid_credentials");
    }

    @Test
    void logoutRevokesTheToken() {
        String token = sellerToken();
        assertThat(api.post("/auth/logout", token, null).status()).isEqualTo(204);
        assertProblem(api.get("/me", token), 401, "unauthorized");
        assertThat(api.post("/auth/logout", token, null).status()).isEqualTo(204);
        assertThat(api.post("/auth/logout", null, null).status()).isEqualTo(204);
    }

    @Test
    void adminCannotLockThemselvesOut() {
        String rootId = api.get("/me", admin).json().get("id").asString();
        assertProblem(api.put("/users/" + rootId, admin, Map.of("name", "Root", "role", "admin", "active", false)), 422, "self_lockout");
        assertProblem(api.put("/users/" + rootId, admin, Map.of("name", "Root", "role", "seller", "active", true)), 422, "self_lockout");
        assertProblem(api.put("/users/nope", admin, Map.of("name", "Root", "role", "admin", "active", true)), 404, "not_found");
    }

    @Test
    void userValidation() {
        String login = createUser("seller");
        assertProblem(api.post("/users", admin, Map.of("login", login.toUpperCase(), "name", "X", "role", "seller", "password", "password-123")), 422, "duplicate_login");
        assertProblem(api.post("/users", admin, Map.of("login", "a b", "name", "X", "role", "seller", "password", "password-123")), 422, "validation_failed");
        assertProblem(api.post("/users", admin, Map.of("login", uniq("u"), "name", "X", "role", "seller", "password", "short")), 422, "validation_failed");
        assertProblem(api.post("/users", admin, Map.of("login", uniq("u"), "name", "  ", "role", "seller", "password", "password-123")), 422, "validation_failed");
        JsonNode users = api.get("/users", admin).json();
        users.forEach(u -> assertThat(u.has("password") || u.has("passwordHash")).isFalse());
    }

    @Test
    void saleBeyondFreeStockIsRejectedAndChangesNothing() {
        String id = createProduct(2).get("id").asString();
        String seller = sellerToken();
        assertThat(move(seller, id, "reserve", 1, null, null).status()).isEqualTo(201);
        // 2 in stock, 1 reserved: only 1 free
        assertProblem(move(seller, id, "sale", 2, 500L, "card"), 422, "insufficient_stock");
        JsonNode p = api.get("/products/" + id, admin).json();
        assertThat(p.get("quantity").asInt()).isEqualTo(2);
        assertThat(p.get("reserved").asInt()).isEqualTo(1);
        assertProblem(move(seller, id, "unreserve", 2, null, null), 422, "insufficient_stock");
        assertProblem(move(seller, id, "transit_receipt", 1, null, null), 422, "insufficient_stock");
        assertProblem(move(seller, id, "initial", 1, null, null), 422, "validation_failed");
        assertProblem(move(seller, id, "sale", 1, null, "card"), 422, "validation_failed");
        assertProblem(move(seller, id, "sale", 1, 100L, null), 422, "validation_failed");
        assertProblem(move(seller, "nope", "receipt", 1, null, null), 404, "not_found");

        var fromReserve = move(seller, id, "sale_from_reserve", 1, 500L, "installment");
        assertThat(fromReserve.status()).isEqualTo(201);
        assertThat(fromReserve.json().get("product").get("quantity").asInt()).isEqualTo(1);
        assertThat(fromReserve.json().get("product").get("reserved").asInt()).isEqualTo(0);
        assertThat(fromReserve.json().get("movement").get("balanceAfter").asInt()).isEqualTo(1);
    }

    @Test
    void twoParallelSalesOfTheLastUnit_oneWins() throws Exception {
        String id = createProduct(1).get("id").asString();
        String s1 = sellerToken(), s2 = sellerToken();
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (String t : List.of(s1, s2)) {
                results.add(pool.submit(() -> {
                    start.await();
                    return move(t, id, "sale", 1, 1000L, "card").status();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (var f : results) statuses.add(f.get());
            assertThat(statuses).containsExactlyInAnyOrder(201, 422);
        }
        assertThat(api.get("/products/" + id, admin).json().get("quantity").asInt()).isZero();
    }

    @Test
    void economicsUseSettingsAtTheTimeOfSale() {
        Map<String, Object> settings = Map.of("ownerName", "Ерген", "city", "Астана", "location", "ТЦ Ncity",
                "taxRate", 3, "cardPaymentRate", 1, "installmentPaymentRate", 12.5, "monthlyFixedCosts", 1_200_000);
        assertThat(api.put("/settings", admin, settings).status()).isEqualTo(200);

        String id = createProduct(5).get("id").asString();
        JsonNode card = move(admin, id, "sale", 1, 1_000_000L, "card").json().get("movement");
        assertThat(card.get("commission").asLong()).isEqualTo(10_000);
        assertThat(card.get("tax").asLong()).isEqualTo(30_000);
        assertThat(card.get("profit").asLong()).isEqualTo(610_000);
        assertThat(card.get("paymentMethod").asString()).isEqualTo("card");

        JsonNode inst = move(admin, id, "sale", 1, 1_000_000L, "installment").json().get("movement");
        assertThat(inst.get("commission").asLong()).isEqualTo(125_000);
        assertThat(inst.get("commissionRate").asDouble()).isEqualTo(12.5);

        JsonNode ret = move(admin, id, "return", 1, 1_000_000L, "card").json().get("movement");
        assertThat(ret.get("revenue").asLong()).isEqualTo(-1_000_000);
        assertThat(ret.get("profit").asLong()).isEqualTo(-610_000);

        Map<String, Object> changed = new HashMap<>(settings);
        changed.put("cardPaymentRate", 2);
        assertThat(api.put("/settings", admin, changed).status()).isEqualTo(200);
        JsonNode history = api.get("/stock-movements?productId=" + id, admin).json();
        assertThat(history.get(0).get("type").asString()).isEqualTo("initial"); // oldest first
        assertThat(history.get(1).get("commission").asLong()).isEqualTo(10_000);
        assertThat(history.get(1).get("commissionRate").asDouble()).isEqualTo(1.0);

        Map<String, Object> bad = new HashMap<>(settings);
        bad.put("taxRate", 101);
        assertProblem(api.put("/settings", admin, bad), 422, "validation_failed");
        assertThat(api.put("/settings", admin, settings).status()).isEqualTo(200);
    }

    @Test
    void productUpdateNeverTouchesStock_andSkuIsCaseInsensitive() {
        String sku = uniq("Ab-");
        JsonNode p = createProduct(sku, 4, 10, 1, 100);
        String id = p.get("id").asString();
        assertProblem(api.post("/products", admin, Map.of("sku", sku.toLowerCase(), "name", "X", "category", "Диваны",
                "price", 1, "costPrice", 1, "shippingCost", 1)), 422, "duplicate_sku");

        var r = api.put("/products/" + id, admin, Map.of("sku", sku, "name", "Новое имя", "category", "Кресла",
                "price", 200, "costPrice", 20, "shippingCost", 2, "quantity", 999, "reserved", 5, "inTransit", 7));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.json().get("quantity").asInt()).isEqualTo(4);
        assertThat(r.json().get("reserved").asInt()).isZero();
        assertThat(r.json().get("inTransit").asInt()).isZero();
        assertThat(r.json().get("collection").asString()).isEqualTo("Без коллекции");
        assertThat(r.json().get("createdAt").asString()).isEqualTo(p.get("createdAt").asString());

        String other = createProduct(0).get("id").asString();
        assertProblem(api.put("/products/" + other, admin, Map.of("sku", sku.toUpperCase(), "name", "X", "category", "Диваны",
                "price", 1, "costPrice", 1, "shippingCost", 1)), 422, "duplicate_sku");

        var bad = api.post("/products", admin, Map.of("sku", uniq("s"), "name", "X", "category", "Диваны",
                "price", 12.5, "costPrice", 1, "shippingCost", 1));
        assertProblem(bad, 422, "validation_failed");
        assertThat(bad.json().get("detail").asString()).isEqualTo("Проверьте цены.");
        assertProblem(api.post("/products", admin, Map.of("sku", uniq("s"), "name", "X", "category", "Стулья",
                "price", 1, "costPrice", 1, "shippingCost", 1)), 422, "validation_failed");
    }

    @Test
    void initialQuantityRecordsAnInitialMovement() {
        JsonNode p = createProduct(7);
        JsonNode moves = api.get("/stock-movements?productId=" + p.get("id").asString(), admin).json();
        assertThat(moves.size()).isEqualTo(1);
        assertThat(moves.get(0).get("type").asString()).isEqualTo("initial");
        assertThat(moves.get(0).get("balanceAfter").asInt()).isEqualTo(7);
        assertThat(p.get("quantity").asInt()).isEqualTo(7);
        assertThat(p.get("photoUrl").isNull()).isTrue();
    }

    @Test
    void deletingAProductKeepsMovementsAndDropsOffers() {
        JsonNode p = createProduct(2);
        String id = p.get("id").asString();
        var offer = api.post("/supply-offers", admin, Map.of("productId", id, "supplier", "Arte Home",
                "deliveryMethod", "Авто", "deliveryDays", 10, "costPrice", 1, "shippingCost", 1));
        assertThat(offer.status()).isEqualTo(201);

        assertThat(api.delete("/products/" + id, admin).status()).isEqualTo(204);
        assertProblem(api.get("/products/" + id, admin), 404, "not_found");
        assertThat(api.get("/supply-offers?productId=" + id, admin).json().size()).isZero();
        boolean kept = false;
        for (JsonNode m : api.get("/stock-movements", admin).json()) {
            if (m.get("productSku").asString().equals(p.get("sku").asString())) {
                kept = true;
                assertThat(m.get("productName").asString()).isEqualTo("Диван Тест");
            }
        }
        assertThat(kept).isTrue();
        assertProblem(api.delete("/products/" + id, admin), 404, "not_found");
    }

    @Test
    void repeatedCreateWithTheSameIdIsAConflict() {
        String id = UUID.randomUUID().toString();
        Map<String, Object> body = Map.of("id", id, "sku", uniq("c"), "name", "X", "category", "Тумбы",
                "price", 1, "costPrice", 1, "shippingCost", 1);
        assertThat(api.post("/products", admin, body).status()).isEqualTo(201);
        Map<String, Object> again = new HashMap<>(body);
        again.put("sku", uniq("c"));
        assertProblem(api.post("/products", admin, again), 409, "conflict");

        String mid = UUID.randomUUID().toString();
        Map<String, Object> m = Map.of("id", mid, "productId", id, "type", "receipt", "quantity", 1);
        assertThat(api.post("/stock-movements", admin, m).status()).isEqualTo(201);
        assertProblem(api.post("/stock-movements", admin, m), 409, "conflict");
        assertThat(api.get("/products/" + id, admin).json().get("quantity").asInt()).isEqualTo(1);
    }

    @Test
    void photos() {
        byte[] jpeg = new byte[1000];
        jpeg[0] = (byte) 0xFF; jpeg[1] = (byte) 0xD8; jpeg[2] = (byte) 0xFF;
        var ok = api.raw("POST", "/photos", admin, "image/jpeg", jpeg);
        assertThat(ok.status()).as(ok.raw().body()).isEqualTo(201);
        String url = ok.json().get("url").asString();
        assertThat(url).startsWith("/api/v1/photos/");

        var file = api.get(url.substring("/api/v1".length()), null);
        assertThat(file.status()).isEqualTo(200);
        assertThat(file.header("Cache-Control")).contains("immutable");

        assertProblem(api.raw("POST", "/photos", admin, "image/png", jpeg), 415, "unsupported_media_type");
        assertProblem(api.raw("POST", "/photos", admin, "image/jpeg", "not a jpeg".getBytes()), 415, "unsupported_media_type");
        byte[] big = new byte[4_000_001];
        big[0] = (byte) 0xFF; big[1] = (byte) 0xD8; big[2] = (byte) 0xFF;
        assertProblem(api.raw("POST", "/photos", admin, "image/jpeg", big), 413, "payload_too_large");
        assertProblem(api.raw("POST", "/photos", sellerToken(), "image/jpeg", jpeg), 403, "forbidden");
    }

    @Test
    void planItems() {
        var created = api.post("/plan-items", admin, Map.of("board", "tasks", "title", "Задача", "tag", "Высокий", "done", false));
        assertThat(created.status()).isEqualTo(201);
        String id = created.json().get("id").asString();
        assertThat(created.json().get("dueDate").isNull()).isTrue();
        var updated = api.put("/plan-items/" + id, admin, Map.of("board", "tasks", "title", "Задача", "tag", "Обычный",
                "done", true, "dueDate", "2026-12-31"));
        assertThat(updated.json().get("dueDate").asString()).isEqualTo("2026-12-31");
        assertProblem(api.get("/plan-items?board=nope", admin), 422, "validation_failed");
        assertThat(api.delete("/plan-items/" + id, admin).status()).isEqualTo(204);
        assertProblem(api.delete("/plan-items/" + id, admin), 404, "not_found");
    }

    @Test
    void malformedJsonIsAProblemToo() {
        assertProblem(api.post("/products", admin, "{not json"), 422, "validation_failed");
        assertProblem(api.get("/no-such-endpoint", admin), 404, "not_found");
    }
}
