package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.PaymentGatewayDtos.*;

public interface PaymentGatewayPort {

    PaymentInitResult initiate(PaymentInitRequest request);

    PaymentVerifyResult verifyCallback(byte[] payload, String secret);
}
