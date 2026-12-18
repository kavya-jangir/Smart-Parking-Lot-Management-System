package com.smartparking.util;

import com.smartparking.exception.InvalidRegistrationException;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Validates and normalizes vehicle registration numbers (e.g., RJ14AB1234).
 */
public final class RegistrationValidator {

    /**
     * Matches standard Indian registration numbers such as RJ14AB1234, DL1C1234, MH12DE1432,
     * as well as Bharat (BH) series plates such as 22BH1234AA.
     */
    private static final Pattern REGISTRATION_PATTERN = Pattern.compile(
            "^([A-Z]{2}[0-9]{1,2}[A-Z]{1,3}[0-9]{4}|[0-9]{2}BH[0-9]{4}[A-Z]{1,2})$"
    );

    private RegistrationValidator() {
    }

    /**
     * Trims, strips spaces/hyphens, converts to uppercase, and validates the plate format.
     *
     * @param rawRegistration raw registration input from user or caller
     * @return normalized uppercase registration number
     * @throws InvalidRegistrationException if blank or not matching expected plate format
     */
    public static String normalizeAndValidate(String rawRegistration) throws InvalidRegistrationException {
        if (rawRegistration == null) {
            throw new InvalidRegistrationException("Registration number cannot be null.");
        }
        String normalized = rawRegistration
                .trim()
                .replaceAll("[\\s-]+", "")
                .toUpperCase(Locale.ROOT);

        if (normalized.isEmpty()) {
            throw new InvalidRegistrationException("Registration number cannot be blank.");
        }
        if (!REGISTRATION_PATTERN.matcher(normalized).matches()) {
            throw new InvalidRegistrationException(
                    "Invalid registration format '" + rawRegistration + "'. Expected format like RJ14AB1234."
            );
        }
        return normalized;
    }
}
