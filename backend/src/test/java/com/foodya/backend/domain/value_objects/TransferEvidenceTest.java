package com.foodya.backend.domain.value_objects;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class TransferEvidenceTest {
    @Test
    void comparisonPreservesLeadingZerosAndHandlesUnaccentedVietnameseNames() {
        var record = new TransferEvidence("abc", "00 123", "DANG  TU", new BigDecimal("35000"));
        var amount = new BigDecimal("35000.00");
        assertThat(record.matches("ABC", "00123", "Đặng Tú", amount)).isTrue();
        assertThat(record.matches("ABC", "123", "Đặng Tú", amount)).isFalse();
        assertThat(record.matches("ABC", "00123", "Đặng Tường", amount)).isFalse();
        assertThat(record.matches("XYZ", "00123", "Đặng Tú", amount)).isFalse();
        assertThat(record.matches("ABC", "00123", "Đặng Tú", BigDecimal.ONE)).isFalse();
    }
}
