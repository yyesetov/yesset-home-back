package yessethome.kz.stock;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;

/** Stored movement. {@code userId} is the author (kept, not yet exposed by the contract). */
public record StockMovement(String id, String productId, String productName, String productSku, String type,
                            int quantity, Long unitPrice, String paymentMethod, Economics economics,
                            String note, int balanceAfter, String userId, Instant createdAt) {

    /** Response body: economics omitted entirely for sellers; {@code paymentMethod} only on sales. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record View(@JsonInclude(JsonInclude.Include.ALWAYS) String id,
                       @JsonInclude(JsonInclude.Include.ALWAYS) String productId,
                       String productName, String productSku, String type, int quantity, Long unitPrice,
                       String paymentMethod, Double commissionRate, Double taxRate, Long commission, Long tax,
                       String note, int balanceAfter, long revenue, Long profit, Instant createdAt) {

        public static View of(StockMovement m, boolean admin) {
            Economics e = m.economics;
            return new View(m.id, m.productId, m.productName, m.productSku, m.type, m.quantity, m.unitPrice,
                    m.paymentMethod,
                    admin ? e.commissionRate().doubleValue() : null,
                    admin ? e.taxRate().doubleValue() : null,
                    admin ? e.commission() : null,
                    admin ? e.tax() : null,
                    m.note, m.balanceAfter, e.revenue(),
                    admin ? e.profit() : null,
                    m.createdAt);
        }
    }

    /** {@code StockMovementCreate}. */
    public record Create(String id, String productId, String type, BigDecimal quantity, BigDecimal unitPrice,
                         String paymentMethod, String note) {}
}
