package com.sanket.midas.euro;

import com.sanket.midas.exception.InvalidMoneyAmountException;
import java.util.Locale;

public final class Iban {
    private Iban() {}

    // Explicit research subset: Italy and Germany. No claim of a full country registry.
    public static String normalize(String input) {
        if (input == null) throw invalid();
        String value = input.replace(" ", "").toUpperCase(Locale.ROOT);
        if (!value.matches("IT[0-9]{2}[A-Z][0-9]{10}[A-Z0-9]{12}")
                && !value.matches("DE[0-9]{20}")) throw invalid();
        int remainder = 0;
        String rearranged = value.substring(4) + value.substring(0, 4);
        for (char ch : rearranged.toCharArray()) {
            remainder = ch >= 'A' && ch <= 'Z'
                    ? (remainder * 100 + ch - 'A' + 10) % 97
                    : (remainder * 10 + ch - '0') % 97;
        }
        if (remainder != 1 || Integer.parseInt(value.substring(2, 4)) < 2
                || Integer.parseInt(value.substring(2, 4)) > 98) throw invalid();
        return value;
    }

    private static InvalidMoneyAmountException invalid() {
        return new InvalidMoneyAmountException("Invalid or unsupported IBAN (lab supports IT and DE only)");
    }
}
