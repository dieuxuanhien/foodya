package com.foodya.backend.domain.value_objects;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;

/** Bank statement fields transcribed by the operator for comparison with a reserved withdrawal. */
public record TransferEvidence(String bankCode, String accountNumber, String accountName, BigDecimal amount) {
    public boolean matches(String expectedBank, String expectedNumber, String expectedName, BigDecimal expectedAmount) {
        return bankCode != null && !bankCode.isBlank() && bankCode.trim().equalsIgnoreCase(expectedBank.trim())
                && accountNumber != null && !accountNumber.isBlank()
                && digits(accountNumber).equals(digits(expectedNumber))
                && accountName != null && !recipient(accountName).isBlank()
                && recipient(accountName).equals(recipient(expectedName))
                && amount != null && amount.compareTo(expectedAmount) == 0;
    }

    // Account identifiers are strings. A leading zero is significant.
    private static String digits(String value) {
        return value.replaceAll("(?U)\\s+", "");
    }

    private static String recipient(String name) {
        return Normalizer.normalize(name.toUpperCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('Đ', 'D').replaceAll("(?U)\\s+", " ").trim();
    }
}
