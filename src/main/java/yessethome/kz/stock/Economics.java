package yessethome.kz.stock;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Per-movement economics, computed only on the server.
 * <pre>
 * sign       = −1 for return, else +1
 * revenue    = sign × n × unitPrice
 * commission = sign × n × round(unitPrice × commissionRate / 100)
 * tax        = sign × n × round(unitPrice × taxRate / 100)
 * profit     = revenue − sign × n × (costPrice + shippingCost) − commission − tax
 * </pre>
 * Non-sale movements: everything 0.
 */
public record Economics(BigDecimal commissionRate, BigDecimal taxRate, long revenue, long commission, long tax, long profit) {

    public static final Economics NONE = new Economics(BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, 0, 0);

    public static Economics of(MovementType type, int n, long unitPrice, long costPrice, long shippingCost,
                               BigDecimal commissionRate, BigDecimal taxRate) {
        if (!type.isSale()) return NONE;
        long sign = type == MovementType.RETURN ? -1 : 1;
        long revenue = sign * n * unitPrice;
        long commission = sign * n * percentOf(unitPrice, commissionRate);
        long tax = sign * n * percentOf(unitPrice, taxRate);
        long profit = revenue - sign * n * (costPrice + shippingCost) - commission - tax;
        return new Economics(commissionRate, taxRate, revenue, commission, tax, profit);
    }

    /** round(amount × rate / 100), half up, to whole tenge. */
    static long percentOf(long amount, BigDecimal rate) {
        return BigDecimal.valueOf(amount).multiply(rate).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact();
    }
}
