package com.sepaplatform.ledger.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class IbanValidator implements ConstraintValidator<ValidIban, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        // null/blank is the job of @NotBlank, so only one message is reported per field
        return value == null || value.isBlank() || Ibans.isValid(value);
    }
}
