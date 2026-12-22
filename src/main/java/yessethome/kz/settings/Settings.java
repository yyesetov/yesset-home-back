package yessethome.kz.settings;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

/** The single settings row. */
public record Settings(String ownerName, String city, String location, BigDecimal taxRate,
                       BigDecimal cardPaymentRate, BigDecimal installmentPaymentRate, long monthlyFixedCosts) {

    /** Response body: the rates and fixed costs are omitted for sellers. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record View(String ownerName, String city, String location, Double taxRate, Double cardPaymentRate,
                       Double installmentPaymentRate, Long monthlyFixedCosts) {

        public static View of(Settings s, boolean admin) {
            if (!admin) return new View(s.ownerName, s.city, s.location, null, null, null, null);
            return new View(s.ownerName, s.city, s.location, s.taxRate.doubleValue(), s.cardPaymentRate.doubleValue(),
                    s.installmentPaymentRate.doubleValue(), s.monthlyFixedCosts);
        }
    }

    /** {@code SettingsInput}: full replacement, every field required. */
    public record Input(String ownerName, String city, String location, BigDecimal taxRate,
                        BigDecimal cardPaymentRate, BigDecimal installmentPaymentRate, BigDecimal monthlyFixedCosts) {}

    public record Showroom(String name, String city, String location) {}
}
