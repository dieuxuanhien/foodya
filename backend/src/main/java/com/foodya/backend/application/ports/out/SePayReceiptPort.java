package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.PaymentGatewayDtos.SePayTransfer;
import java.util.function.Supplier;

public interface SePayReceiptPort {
    enum Verdict { PAID, MATCHED, TOPPED_UP, UNMATCHED, UNKNOWN_CODE, WRONG_AMOUNT, WRONG_ACCOUNT, NOT_INCOMING, CLOSED, ALREADY_SETTLED }

    /** The receipt and settlement commit or roll back together. Replays return the original decision. */
    Verdict processOnce(SePayTransfer transfer, Supplier<Verdict> decide);
}
