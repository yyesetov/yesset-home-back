package yessethome.kz.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import yessethome.kz.auth.Passwords;
import yessethome.kz.products.Product;
import yessethome.kz.products.ProductRepository;
import yessethome.kz.users.UserRepository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Demo data for local development ({@code dev} profile only), the same rows as the frontend mock
 * ({@code lib/api/mock/data.ts}). Each part is inserted only when its table is empty.
 * The demo accounts use the mock's well-known passwords — never enable this profile in production.
 */
@Component
@Profile("dev")
@Order(10)
public class DemoSeed implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoSeed.class);
    private static final Instant CREATED = Instant.parse("2026-12-01T09:00:00Z");

    private record Row(String name, String category, String collection, String material, String dimensions,
                       int cost, int ship, int price, int quantity, int inTransit, int reserved) {}

    // cost / ship / price in thousand ₸
    private static final List<Row> CATALOG = List.of(
            new Row("Диван Bellagio", "Диваны", "Como", "Букле, массив бука", "280 × 106 × 78", 680, 85, 1450, 3, 0, 0),
            new Row("Кресло Siena", "Кресла", "Toscana", "Натуральная кожа, орех", "86 × 83 × 76", 242, 38, 565, 5, 0, 0),
            new Row("Комод Vittoria", "Комоды", "Milano", "Шпон ореха, латунь", "200 × 48 × 76", 420, 52, 890, 0, 2, 0),
            new Row("Журнальный стол Duo", "Журнальные столы", "Como", "Травертин, дуб", "95 × 95 × 39", 185, 46, 485, 2, 0, 0),
            new Row("Диван Verona", "Диваны", "Toscana", "Велюр, массив ясеня", "260 × 102 × 80", 610, 80, 1320, 1, 0, 1),
            new Row("Тумба Lucca", "Тумбы", "Milano", "Шпон ореха, мрамор", "62 × 45 × 54", 132, 27, 320, 6, 0, 0),
            new Row("Кресло Aria", "Кресла", "Como", "Букле, латунь", "90 × 88 × 82", 210, 32, 485, 4, 0, 0),
            new Row("Шкаф Lorenzo", "Шкафы", "Milano", "Дуб, тонированное стекло", "315 × 62 × 240", 830, 125, 1760, 0, 0, 0),
            new Row("Панель Linea", "Панели", "Firenze", "Орех, латунь", "120 × 4 × 270", 125, 20, 290, 8, 0, 0),
            new Row("Книжный шкафчик Bruno", "Книжные шкафчики", "Firenze", "Орех, шпон дуба", "215 × 40 × 88", 305, 45, 725, 2, 0, 0),
            new Row("Диван Palazzo", "Диваны", "Firenze", "Бархат, массив бука", "256 × 100 × 84", 650, 72, 1380, 2, 0, 0),
            new Row("Журнальный стол Lago", "Журнальные столы", "Toscana", "Мрамор, орех", "128 × 77 × 42", 215, 43, 510, 3, 0, 0));

    private static final List<String> SUPPLIERS = List.of("Forma Casa", "Linea Mobili", "Arte Home");

    private final JdbcClient jdbc;
    private final ProductRepository products;
    private final UserRepository users;
    private final Passwords passwords;

    public DemoSeed(JdbcClient jdbc, ProductRepository products, UserRepository users, Passwords passwords) {
        this.jdbc = jdbc;
        this.products = products;
        this.users = users;
        this.passwords = passwords;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() == 0) {
            users.insert(new UserRepository.UserRow("u-admin", "admin", "Ерген", "admin", true, passwords.hash("yesset-admin-2026"), CREATED));
            users.insert(new UserRepository.UserRow("u-seller", "seller", "Продавец", "seller", true, passwords.hash("yesset-seller-2026"), CREATED));
            log.info("Demo users: admin / yesset-admin-2026, seller / yesset-seller-2026");
        }
        if (count("products") == 0) {
            for (int i = 0; i < CATALOG.size(); i++) {
                Row r = CATALOG.get(i);
                int photo = i == 6 ? 7 : i == 7 ? 6 : i;
                products.insert(new Product("item" + i, "YS-" + (1001 + i), r.name, r.category, r.collection,
                        SUPPLIERS.get(i % 3), r.material, r.dimensions, "/item" + photo + ".webp",
                        r.price * 1000L, r.cost * 1000L, r.ship * 1000L, r.quantity, r.reserved, r.inTransit, CREATED, CREATED));
            }
            insertOffer("offer0", "item0", "Arte Home", 655000, 72000, "Автодоставка", 24);
            insertOffer("offer1", "item0", "Linea Mobili", 700000, 46000, "Железная дорога", 31);
            log.info("Demo catalog: {} products", CATALOG.size());
        }
        if (count("plan_items") == 0) seedPlans();
    }

    private void insertOffer(String id, String productId, String supplier, long cost, long ship, String method, int days) {
        jdbc.sql("""
                        insert into supply_offers (id, product_id, supplier, delivery_method, delivery_days, cost_price, shipping_cost)
                        values (?, ?, ?, ?, ?, ?, ?)""")
                .params(id, productId, supplier, method, days, cost, ship).update();
    }

    private void seedPlans() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Almaty"));
        List<String> tasks = List.of("Подтвердить сроки поставки Como", "Проверить образцы обивки", "Обновить прайс-лист", "Согласовать съёмку в салоне");
        for (int i = 0; i < tasks.size(); i++) plan("tasks" + i, "tasks", tasks.get(i), i == 0 ? "Высокий" : "Обычный", today.plusDays(i), i == 2, null);
        List<String> launch = List.of("Утвердить план расстановки мебели", "Согласовать вывеску с ТЦ Ncity", "Настроить трековое освещение",
                "Принять мебель и сверить остатки", "Подготовить ценники и кассу", "Объявить дату открытия");
        List<String> areas = List.of("Помещение", "Помещение", "Помещение", "Товары", "Продажи", "Маркетинг");
        for (int i = 0; i < launch.size(); i++) plan("launch" + i, "launch", launch.get(i), areas.get(i), today.plusDays(i), i < 2, null);
        List<String> content = List.of("Коллекция Como в деталях", "Кресло Siena крупным планом", "До открытия в Ncity", "Три варианта гостиной");
        for (int i = 0; i < content.size(); i++) plan("content" + i, "content", content.get(i), i % 2 == 1 ? "TikTok" : "Instagram", today.plusDays(i), false, "Видео");
    }

    private void plan(String id, String board, String title, String tag, LocalDate due, boolean done, String format) {
        jdbc.sql("insert into plan_items (id, board, title, tag, due_date, done, format, note) values (?, ?, ?, ?, ?, ?, ?, '')")
                .params(id, board, title, tag, due, done, format).update();
    }

    private long count(String table) {
        return jdbc.sql("select count(*) from " + table).query(Long.class).single();
    }
}
