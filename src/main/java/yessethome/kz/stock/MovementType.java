package yessethome.kz.stock;

import java.util.Arrays;
import java.util.Optional;

/** Effect on (quantity, reserved, inTransit) per unit, as in the contract's {@code StockMovementType}. */
public enum MovementType {
    INITIAL("initial", 1, 0, 0),
    RECEIPT("receipt", 1, 0, 0),
    SALE("sale", -1, 0, 0),
    RESERVE("reserve", 0, 1, 0),
    UNRESERVE("unreserve", 0, -1, 0),
    SALE_FROM_RESERVE("sale_from_reserve", -1, -1, 0),
    RETURN("return", 1, 0, 0),
    WRITE_OFF("write_off", -1, 0, 0),
    SUPPLIER_ORDER("supplier_order", 0, 0, 1),
    TRANSIT_RECEIPT("transit_receipt", 1, 0, -1);

    public static final int MAX_COUNTER = 999_999;

    public final String code;
    final int dQuantity, dReserved, dInTransit;

    MovementType(String code, int dQuantity, int dReserved, int dInTransit) {
        this.code = code;
        this.dQuantity = dQuantity;
        this.dReserved = dReserved;
        this.dInTransit = dInTransit;
    }

    /** Sales and returns carry a price, a payment method and economics. */
    public boolean isSale() {
        return this == SALE || this == SALE_FROM_RESERVE || this == RETURN;
    }

    public static Optional<MovementType> of(String code) {
        return Arrays.stream(values()).filter(t -> t.code.equals(code)).findFirst();
    }

    /** New counters {quantity, reserved, inTransit}, or empty when the movement would break the stock rules. */
    public Optional<int[]> apply(int quantity, int reserved, int inTransit, int n) {
        long q = quantity + (long) dQuantity * n;
        long r = reserved + (long) dReserved * n;
        long t = inTransit + (long) dInTransit * n;
        if (n < 1 || r < 0 || t < 0 || r > q || q > MAX_COUNTER || t > MAX_COUNTER) return Optional.empty();
        return Optional.of(new int[]{(int) q, (int) r, (int) t});
    }
}
