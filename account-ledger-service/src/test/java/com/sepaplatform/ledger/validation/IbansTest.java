package com.sepaplatform.ledger.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class IbansTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "NL91ABNA0417164300",
            "DE89370400440532013000",
            "GB82WEST12345698765432",
            "nl91 abna 0417 1643 00"
    })
    void acceptsValidIbans(String iban) {
        assertThat(Ibans.isValid(iban)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "",
            "XX",
            "NL91ABNA0417164301",            // wrong check digits
            "1234567890123456",              // no country code
            "NL91ABNA04171643001234567890123456789" // too long
    })
    void rejectsInvalidIbans(String iban) {
        assertThat(Ibans.isValid(iban)).isFalse();
    }

    @Test
    void normalizeStripsWhitespaceAndUppercases() {
        assertThat(Ibans.normalize(" nl91 abna 0417 1643 00 ")).isEqualTo("NL91ABNA0417164300");
    }

    @Test
    void maskHidesTheMiddleOfTheIban() {
        assertThat(Ibans.mask("NL91ABNA0417164300")).isEqualTo("NL91**********4300");
        assertThat(Ibans.mask("SHORT")).isEqualTo("****");
    }
}
