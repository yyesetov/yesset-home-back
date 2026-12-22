package yessethome.kz.settings;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yessethome.kz.auth.AuthUser;
import yessethome.kz.common.ApiException;
import yessethome.kz.common.AuditLog;
import yessethome.kz.common.Check;
import yessethome.kz.common.Db;

import java.math.BigDecimal;

@Service
public class SettingsService {

    private static final String REQUIRED = "Заполните обязательные поля.";
    private static final String RATES = "Ставки должны быть от 0 до 100 %.";

    private final JdbcClient jdbc;
    private final AuditLog audit;

    public SettingsService(JdbcClient jdbc, AuditLog audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Settings get() {
        return jdbc.sql("select * from settings where id = 1")
                .query((rs, i) -> new Settings(rs.getString("owner_name"), rs.getString("city"), rs.getString("location"),
                        rs.getBigDecimal("tax_rate"), rs.getBigDecimal("card_payment_rate"),
                        rs.getBigDecimal("installment_payment_rate"), rs.getLong("monthly_fixed_costs")))
                .single();
    }

    @Transactional
    public Settings replace(AuthUser actor, Settings.Input b) {
        String owner = Check.required(b.ownerName(), 80, "ownerName", REQUIRED, "Имя владельца — не длиннее 80 символов.");
        String city = Check.required(b.city(), 80, "city", REQUIRED, "Город — не длиннее 80 символов.");
        String location = Check.required(b.location(), 120, "location", REQUIRED, "Адрес — не длиннее 120 символов.");
        if (b.taxRate() == null || b.cardPaymentRate() == null || b.installmentPaymentRate() == null || b.monthlyFixedCosts() == null) {
            throw ApiException.validation(REQUIRED);
        }
        BigDecimal tax = Check.percent(b.taxRate(), "taxRate", RATES);
        BigDecimal card = Check.percent(b.cardPaymentRate(), "cardPaymentRate", RATES);
        BigDecimal installment = Check.percent(b.installmentPaymentRate(), "installmentPaymentRate", RATES);
        long fixed = Check.money(b.monthlyFixedCosts(), "monthlyFixedCosts", "Постоянные расходы — целое число тенге, не меньше 0.");

        jdbc.sql("""
                        update settings set owner_name = :owner, city = :city, location = :location, tax_rate = :tax,
                            card_payment_rate = :card, installment_payment_rate = :inst, monthly_fixed_costs = :fixed,
                            updated_at = :now
                        where id = 1""")
                .param("owner", owner).param("city", city).param("location", location).param("tax", tax)
                .param("card", card).param("inst", installment).param("fixed", fixed).param("now", Db.ts(Db.now()))
                .update();
        audit.record(actor.id(), "settings.update", "settings", "1",
                "taxRate=" + tax + " cardPaymentRate=" + card + " installmentPaymentRate=" + installment + " monthlyFixedCosts=" + fixed);
        return new Settings(owner, city, location, tax, card, installment, fixed);
    }
}
