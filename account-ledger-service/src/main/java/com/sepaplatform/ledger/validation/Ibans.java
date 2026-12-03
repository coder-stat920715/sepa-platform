package com.sepaplatform.ledger.validation;

import com.sepaplatform.ledger.exception.LedgerException;
import java.util.Locale;
import java.util.regex.Pattern;

/** IBAN normalisation and ISO 13616 mod-97 validation. Country-specific lengths are not enforced. */
public final class Ibans {

    private static final Pattern FORMAT = Pattern.compile("^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$");

    private Ibans() {
    }

    public static String normalize(String raw) {
        return raw == null ? null : raw.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    public static boolean isValid(String raw) {
        String iban = normalize(raw);
        if (iban == null || !FORMAT.matcher(iban).matches()) {
            return false;
        }
        String rearranged = iban.substring(4) + iban.substring(0, 4);
        return mod97(rearranged) == 1;
    }

    /** Returns the normalised IBAN or throws {@link LedgerException.InvalidRequest}. */
    public static String requireValid(String raw) {
        if (!isValid(raw)) {
            throw new LedgerException.InvalidRequest("Invalid IBAN");
        }
        return normalize(raw);
    }

    /** Remainder mod 97 of the numeric expansion of an alphanumeric string (A=10 ... Z=35). */
    public static int mod97(CharSequence value) {
        int remainder = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '0' && c <= '9') {
                remainder = (remainder * 10 + (c - '0')) % 97;
            } else if (c >= 'A' && c <= 'Z') {
                remainder = (remainder * 100 + (c - 'A' + 10)) % 97;
            } else {
                throw new IllegalArgumentException("Unexpected character in IBAN: " + c);
            }
        }
        return remainder;
    }

    /** NL91************4300 - safe for logs and error messages. */
    public static String mask(String iban) {
        if (iban == null || iban.length() <= 8) {
            return "****";
        }
        return iban.substring(0, 4) + "*".repeat(iban.length() - 8) + iban.substring(iban.length() - 4);
    }
}
