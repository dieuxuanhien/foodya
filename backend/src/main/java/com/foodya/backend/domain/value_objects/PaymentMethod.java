package com.foodya.backend.domain.value_objects;

public enum PaymentMethod {
    COD, SEPAY, SEPAY_QR, SEPAY_CARD, SEPAY_NAPAS, SEPAY_BANK_TRANSFER,
    /** Retained for historical wallet refunds only. */
    LEGACY_ONLINE;

    public boolean isOnlineGateway() {
        return this != COD && this != LEGACY_ONLINE;
    }

    public PaymentMethod toPersistedMethod() {
        return isOnlineGateway() ? SEPAY : this;
    }
}
