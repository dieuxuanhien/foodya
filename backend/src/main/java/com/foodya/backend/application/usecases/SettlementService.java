package com.foodya.backend.application.usecases;

import com.foodya.backend.application.dto.PaginatedResult;
import com.foodya.backend.application.dto.SettlementDetailView;
import com.foodya.backend.application.dto.SettlementPreview;
import com.foodya.backend.application.dto.SettlementView;
import com.foodya.backend.application.exception.NotFoundException;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.ports.in.SettlementUseCase;
import com.foodya.backend.application.ports.out.SettlementPort;
import com.foodya.backend.application.ports.out.UserAccountPort;
import com.foodya.backend.application.support.PaginationPolicy;
import com.foodya.backend.domain.entities.Settlement;
import com.foodya.backend.domain.value_objects.PayeeType;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read-only historical settlement records. All new payouts require a wallet withdrawal receipt. */
public class SettlementService implements SettlementUseCase {

    private final SettlementPort settlementPort;
    private final UserAccountPort userAccountPort;
    private final PaginationPolicy paginationPolicy;

    public SettlementService(SettlementPort settlementPort,
                             UserAccountPort userAccountPort,
                             PaginationPolicy paginationPolicy) {
        this.settlementPort = settlementPort;
        this.userAccountPort = userAccountPort;
        this.paginationPolicy = paginationPolicy;
    }

    @Override
    public List<SettlementPreview> previews(PayeeType payeeType) {
        throw retiredWorkflow();
    }

    @Override
    public SettlementPreview preview(PayeeType payeeType, UUID payeeUserId) {
        throw retiredWorkflow();
    }

    @Override
    public SettlementDetailView settle(PayeeType payeeType, UUID payeeUserId, BigDecimal expectedNetAmount,
                                       String note, String actor) {
        throw retiredWorkflow();
    }

    @Override
    public PaginatedResult<SettlementView> history(PayeeType payeeType, UUID payeeUserId, Integer page, Integer size) {
        if (payeeUserId != null && payeeType == null) {
            throw new ValidationException("payeeType is required when payeeUserId is given",
                    Map.of("payeeType", "must be MERCHANT or DRIVER"));
        }
        PaginationPolicy.PaginationSpec spec = paginationPolicy.page(page, size);
        PaginatedResult<Settlement> result = settlementPort.findHistory(payeeType, payeeUserId, spec.page(), spec.size());
        return new PaginatedResult<>(
                result.items().stream().map(s -> toView(s, s.getPayeeType())).toList(),
                result.page(), result.size(), result.totalElements(), result.totalPages());
    }

    @Override
    public SettlementDetailView detail(UUID settlementId) {
        Settlement settlement = settlementPort.findById(settlementId)
                .orElseThrow(() -> new NotFoundException("settlement not found"));
        return toDetail(settlement, settlement.getPayeeType());
    }

    private static ValidationException retiredWorkflow() {
        return new ValidationException("order settlements are retired; use internal wallet balances and withdrawal requests",
                Map.of("workflow", "wallet payouts require an external bank transfer receipt"));
    }

    private SettlementDetailView toDetail(Settlement s, PayeeType payeeType) {
        List<SettlementDetailView.Line> lines = s.getLines().stream()
                .map(l -> new SettlementDetailView.Line(l.orderId(), l.orderCode(), l.grossAmount(),
                        l.platformFeeAmount(), l.cashCollectedAmount(), l.netAmount()))
                .toList();
        return new SettlementDetailView(toView(s, payeeType), lines);
    }

    private SettlementView toView(Settlement s, PayeeType payeeType) {
        return new SettlementView(s.getId(), s.getPayeeType(), s.getPayeeUserId(),
                payeeName(payeeType, s.getPayeeUserId()), s.getDirection(), s.getOrderCount(),
                s.getGrossAmount(), s.getPlatformFeeAmount(), s.getCashCollectedAmount(), s.getNetAmount(),
                s.getNote(), s.getSettledBy(), s.getSettledAt());
    }

    /** Display name for the payee; falls back to the id so a settlement is never unidentifiable. */
    private String payeeName(PayeeType payeeType, UUID payeeUserId) {
        String name = userAccountPort.findById(payeeUserId).map(u -> u.getFullName()).orElse(null);
        return name == null || name.isBlank() ? payeeUserId.toString() : name;
    }
}
