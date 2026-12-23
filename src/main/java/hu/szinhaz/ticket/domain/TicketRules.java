
package hu.szinhaz.ticket.domain;

import java.math.BigDecimal;

public class TicketRules {

    // 1. domainfüggvény: jegyár ellenőrzése
    public static boolean isValidTicketPrice(BigDecimal price) {
        return price != null
                && price.compareTo(BigDecimal.ZERO) > 0;
    }

    // 2. domainfüggvény: vásárlói adatok ellenőrzése
    public static boolean isValidCustomerData(
            String name, String email) {

        return name != null
                && !name.isBlank()
                && email != null
                && email.matches(
                "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$"
        );
    }
}
