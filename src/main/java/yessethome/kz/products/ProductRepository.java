package yessethome.kz.products;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import yessethome.kz.common.Db;

import java.util.List;
import java.util.Optional;

@Repository
public class ProductRepository {

    public static final String SKU_INDEX = "products_sku_lower_key";

    private static final RowMapper<Product> MAPPER = (rs, i) -> new Product(
            rs.getString("id"), rs.getString("sku"), rs.getString("name"), rs.getString("category"),
            rs.getString("collection"), rs.getString("supplier"), rs.getString("material"),
            rs.getString("dimensions"), rs.getString("photo_url"), rs.getLong("price"), rs.getLong("cost_price"),
            rs.getLong("shipping_cost"), rs.getInt("quantity"), rs.getInt("reserved"), rs.getInt("in_transit"),
            Db.instant(rs, "created_at"), Db.instant(rs, "updated_at"));

    private final JdbcClient jdbc;

    public ProductRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Product> findAll() {
        return jdbc.sql("select * from products order by created_at, seq").query(MAPPER).list();
    }

    public Optional<Product> findById(String id) {
        return jdbc.sql("select * from products where id = :id").param("id", id).query(MAPPER).optional();
    }

    /** Locks the row until the transaction ends: concurrent stock movements on one product serialize here. */
    public Optional<Product> findByIdForUpdate(String id) {
        return jdbc.sql("select * from products where id = :id for update").param("id", id).query(MAPPER).optional();
    }

    public boolean exists(String id) {
        return jdbc.sql("select exists(select 1 from products where id = :id)").param("id", id).query(Boolean.class).single();
    }

    public boolean skuTaken(String sku, String exceptId) {
        return jdbc.sql("select exists(select 1 from products where lower(sku) = lower(:sku) and id <> :except)")
                .param("sku", sku).param("except", exceptId == null ? "" : exceptId).query(Boolean.class).single();
    }

    public void insert(Product p) {
        jdbc.sql("""
                        insert into products (id, sku, name, category, collection, supplier, material, dimensions,
                            photo_url, price, cost_price, shipping_cost, quantity, reserved, in_transit, created_at, updated_at)
                        values (:id, :sku, :name, :category, :collection, :supplier, :material, :dimensions,
                            :photoUrl, :price, :costPrice, :shippingCost, :quantity, :reserved, :inTransit, :createdAt, :updatedAt)""")
                .param("id", p.id()).param("sku", p.sku()).param("name", p.name()).param("category", p.category())
                .param("collection", p.collection()).param("supplier", p.supplier()).param("material", p.material())
                .param("dimensions", p.dimensions()).param("photoUrl", p.photoUrl()).param("price", p.price())
                .param("costPrice", p.costPrice()).param("shippingCost", p.shippingCost())
                .param("quantity", p.quantity()).param("reserved", p.reserved()).param("inTransit", p.inTransit())
                .param("createdAt", Db.ts(p.createdAt())).param("updatedAt", Db.ts(p.updatedAt()))
                .update();
    }

    /** Card fields only: stock counters and createdAt are never touched here. */
    public void updateCard(Product p) {
        jdbc.sql("""
                        update products set sku = :sku, name = :name, category = :category, collection = :collection,
                            supplier = :supplier, material = :material, dimensions = :dimensions, photo_url = :photoUrl,
                            price = :price, cost_price = :costPrice, shipping_cost = :shippingCost, updated_at = :updatedAt
                        where id = :id""")
                .param("id", p.id()).param("sku", p.sku()).param("name", p.name()).param("category", p.category())
                .param("collection", p.collection()).param("supplier", p.supplier()).param("material", p.material())
                .param("dimensions", p.dimensions()).param("photoUrl", p.photoUrl()).param("price", p.price())
                .param("costPrice", p.costPrice()).param("shippingCost", p.shippingCost())
                .param("updatedAt", Db.ts(p.updatedAt()))
                .update();
    }

    public void updateStock(Product p) {
        jdbc.sql("update products set quantity = :q, reserved = :r, in_transit = :t, updated_at = :u where id = :id")
                .param("id", p.id()).param("q", p.quantity()).param("r", p.reserved()).param("t", p.inTransit())
                .param("u", Db.ts(p.updatedAt()))
                .update();
    }

    /** Supply offers go with it (ON DELETE CASCADE); movements keep their snapshot (ON DELETE SET NULL). */
    public boolean delete(String id) {
        return jdbc.sql("delete from products where id = :id").param("id", id).update() > 0;
    }
}
