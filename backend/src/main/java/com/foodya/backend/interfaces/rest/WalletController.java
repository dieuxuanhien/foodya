package com.foodya.backend.interfaces.rest;

import com.foodya.backend.domain.value_objects.TransferEvidence;
import com.foodya.backend.application.dto.WalletTopUpView;
import com.foodya.backend.application.ports.in.WalletUseCase;
import com.foodya.backend.application.ports.in.PayoutUseCase;
import com.foodya.backend.interfaces.rest.dto.ApiSuccessResponse;
import com.foodya.backend.interfaces.rest.dto.WalletApiDtos;
import com.foodya.backend.interfaces.rest.support.CurrentUser;
import com.foodya.backend.interfaces.rest.support.RequestTrace;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@Validated
@Tag(name="Wallets", description="Foodya customer, merchant and driver wallets, partial withdrawal requests and receipts")
public class WalletController {
    private final WalletUseCase wallets;
    private final PayoutUseCase payouts;
    public WalletController(WalletUseCase wallets, PayoutUseCase payouts) {
        this.wallets = wallets;
        this.payouts = payouts;
    }

    @PostMapping("/api/v1/admin/wallet-withdrawals/{id}/sepay")
    @Operation(summary="Approve or reconcile a two-sided SePay sandbox withdrawal")
    public ResponseEntity<ApiSuccessResponse<WalletApiDtos.Withdrawal>> payout(@PathVariable UUID id, Authentication auth,
                                                                             HttpServletRequest request) {
        return ok(WalletApiDtos.Withdrawal.from(payouts.submit(id,CurrentUser.userId(auth))),request);
    }

    @PostMapping(value="/api/v1/payouts/sepay/callback", consumes="application/json")
    public ResponseEntity<java.util.Map<String, Boolean>> payoutCallback(@RequestBody byte[] payload,
            @RequestHeader(value="X-SePay-Timestamp",required=false) String timestamp,
            @RequestHeader(value="X-SePay-Signature",required=false) String signature) {
        boolean accepted = payouts.callback(payload,timestamp,signature);
        return ResponseEntity.status(accepted ? 200 : 401).body(java.util.Map.of("success",accepted));
    }

    @GetMapping("/api/v1/admin/wallets")
    @Operation(summary="List wallet balances")
    public ResponseEntity<ApiSuccessResponse<List<WalletApiDtos.Account>>> adminWallets(@RequestParam(required=false) String ownerRole, HttpServletRequest request) {
        return ok(wallets.accounts(ownerRole).stream().map(WalletApiDtos.Account::from).toList(), request);
    }
    @GetMapping("/api/v1/admin/wallets/{ownerUserId}/transactions")
    public ResponseEntity<ApiSuccessResponse<List<WalletApiDtos.Transaction>>> adminTransactions(@PathVariable UUID ownerUserId, @RequestParam String walletType, @RequestParam(defaultValue="50") int limit, HttpServletRequest request) {
        return ok(wallets.transactions(ownerUserId,walletType,limit).stream().map(WalletApiDtos.Transaction::from).toList(),request);
    }
    @GetMapping("/api/v1/admin/wallet-withdrawals")
    @Operation(summary="List partial withdrawal requests")
    public ResponseEntity<ApiSuccessResponse<List<WalletApiDtos.Withdrawal>>> adminWithdrawals(@RequestParam(required=false) String status, HttpServletRequest request) {
        return ok(wallets.withdrawals(status).stream().map(WalletApiDtos.Withdrawal::from).toList(),request);
    }
    @PostMapping("/api/v1/admin/wallet-withdrawals/{id}/pay")
    @Operation(summary="Record a completed external transfer",
            description="Enter the transaction ID, recipient, bank code, account number and VND amount from the bank record. "
                    + "A mismatch leaves the withdrawal in processing. Retrying the same receipt is idempotent.")
    public ResponseEntity<ApiSuccessResponse<WalletApiDtos.Withdrawal>> pay(@PathVariable UUID id, @Valid @RequestBody WalletApiDtos.PayWithdrawal body, Authentication auth, HttpServletRequest request) {
        TransferEvidence evidence = new TransferEvidence(body.bankCode(), body.accountNumber(), body.accountName(), body.amount());
        return ok(WalletApiDtos.Withdrawal.from(wallets.payWithdrawal(
                id, body.bankTransactionId(), body.note(), evidence, CurrentUser.userId(auth))), request);
    }
    @PostMapping("/api/v1/admin/wallet-withdrawals/{id}/begin-transfer")
    public ResponseEntity<ApiSuccessResponse<WalletApiDtos.Withdrawal>> beginTransfer(@PathVariable UUID id,Authentication auth,HttpServletRequest request) {
        return ok(WalletApiDtos.Withdrawal.from(wallets.beginWithdrawalTransfer(id,CurrentUser.userId(auth))),request);
    }
    @Operation(summary="Return a reserved withdrawal",
            description="Processing requests require noTransferConfirmed=true after checking that no funds were sent.")
    @PostMapping("/api/v1/admin/wallet-withdrawals/{id}/reject")
    public ResponseEntity<ApiSuccessResponse<WalletApiDtos.Withdrawal>> reject(@PathVariable UUID id, @Valid @RequestBody WalletApiDtos.RejectWithdrawal body, Authentication auth, HttpServletRequest request) {
        return ok(WalletApiDtos.Withdrawal.from(wallets.rejectWithdrawal(id, body.reason(), body.noTransferConfirmed(), CurrentUser.userId(auth))),request);
    }

    @GetMapping({"/api/v1/customer/wallet", "/api/v1/merchant/wallet", "/api/v1/delivery/wallet"})
    public ResponseEntity<ApiSuccessResponse<List<WalletApiDtos.Account>>> ownWallets(
            Authentication auth, HttpServletRequest request) {
        return ok(wallets.ownAccounts(CurrentUser.userId(auth)).stream().map(WalletApiDtos.Account::from).toList(), request);
    }

    @GetMapping("/api/v1/customer/wallet/transactions")
    public ResponseEntity<ApiSuccessResponse<List<WalletApiDtos.Transaction>>> customerTransactions(
            Authentication auth, @RequestParam(defaultValue="50") int limit, HttpServletRequest request) {
        return ownTransactions(auth, "CUSTOMER", limit, request);
    }

    @GetMapping("/api/v1/merchant/wallet/transactions")
    public ResponseEntity<ApiSuccessResponse<List<WalletApiDtos.Transaction>>> merchantTransactions(
            Authentication auth, @RequestParam(defaultValue="50") int limit, HttpServletRequest request) {
        return ownTransactions(auth, "MERCHANT", limit, request);
    }

    @GetMapping("/api/v1/delivery/wallet/transactions")
    public ResponseEntity<ApiSuccessResponse<List<WalletApiDtos.Transaction>>> driverTransactions(
            Authentication auth, @RequestParam String walletType, @RequestParam(defaultValue="50") int limit,
            HttpServletRequest request) {
        return ownTransactions(auth, walletType, limit, request);
    }

    private ResponseEntity<ApiSuccessResponse<List<WalletApiDtos.Transaction>>> ownTransactions(
            Authentication auth, String type, int limit, HttpServletRequest request) {
        return ok(wallets.transactions(CurrentUser.userId(auth), type, limit).stream()
                .map(WalletApiDtos.Transaction::from).toList(), request);
    }

    @GetMapping({"/api/v1/customer/wallet/withdrawals", "/api/v1/merchant/wallet/withdrawals",
            "/api/v1/delivery/wallet/withdrawals"})
    @Operation(summary="List my withdrawals, including bank receipts for paid requests")
    public ResponseEntity<ApiSuccessResponse<List<WalletApiDtos.Withdrawal>>> ownWithdrawals(
            Authentication auth, HttpServletRequest request) {
        return ok(wallets.ownWithdrawals(CurrentUser.userId(auth)).stream()
                .map(WalletApiDtos.Withdrawal::from).toList(), request);
    }

    @PostMapping({"/api/v1/customer/wallet/withdrawals", "/api/v1/merchant/wallet/withdrawals",
            "/api/v1/delivery/wallet/withdrawals"})
    @Operation(summary="Reserve a partial withdrawal", description="Reuse the same Idempotency-Key when retrying a request.")
    public ResponseEntity<ApiSuccessResponse<WalletApiDtos.Withdrawal>> withdraw(
            @Valid @RequestBody WalletApiDtos.RequestWithdrawal body,
            @RequestHeader(value="Idempotency-Key", required=false) String key,
            Authentication auth, HttpServletRequest request) {
        var withdrawal = wallets.requestWithdrawal(CurrentUser.userId(auth), body.amount(), body.bankCode(),
                body.bankName(), body.accountName(), body.accountNumber(), key);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiSuccessResponse.of(WalletApiDtos.Withdrawal.from(withdrawal), RequestTrace.from(request)));
    }

    @PostMapping({"/api/v1/customer/wallet/withdrawals/{id}/cancel", "/api/v1/merchant/wallet/withdrawals/{id}/cancel",
            "/api/v1/delivery/wallet/withdrawals/{id}/cancel"})
    public ResponseEntity<ApiSuccessResponse<WalletApiDtos.Withdrawal>> cancelWithdrawal(
            @PathVariable UUID id, Authentication auth, HttpServletRequest request) {
        return ok(WalletApiDtos.Withdrawal.from(wallets.cancelWithdrawal(id, CurrentUser.userId(auth))), request);
    }

    @PostMapping("/api/v1/delivery/wallet/advance/transfer-to-main")
    public ResponseEntity<ApiSuccessResponse<Void>> transferAdvance(@Valid @RequestBody WalletApiDtos.Transfer body,Authentication auth,HttpServletRequest request) { wallets.transferAdvanceToMain(CurrentUser.userId(auth),body.amount()); return ok(null,request); }
    @PostMapping("/api/v1/delivery/wallet/main/transfer-to-advance")
    public ResponseEntity<ApiSuccessResponse<Void>> transferMain(@Valid @RequestBody WalletApiDtos.Transfer body,Authentication auth,HttpServletRequest request) { wallets.transferMainToAdvance(CurrentUser.userId(auth),body.amount()); return ok(null,request); }
    @PostMapping("/api/v1/delivery/wallet/advance/top-ups")
    @Operation(summary="Start an online top-up into the driver's advance wallet")
    public ResponseEntity<ApiSuccessResponse<WalletTopUpView>> topUpAdvance(@Valid @RequestBody WalletApiDtos.TopUp body,Authentication auth,HttpServletRequest request) {
        return createdTopUp(wallets.createAdvanceTopUp(CurrentUser.userId(auth),body.amount(),clientIp(request)),request);
    }

    private static <T> ResponseEntity<ApiSuccessResponse<T>> ok(T data,HttpServletRequest request) { return ResponseEntity.ok(ApiSuccessResponse.of(data,RequestTrace.from(request))); }
    private static ResponseEntity<ApiSuccessResponse<WalletTopUpView>> createdTopUp(WalletTopUpView v,HttpServletRequest request) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiSuccessResponse.of(v,RequestTrace.from(request))); }
    private static String clientIp(HttpServletRequest request) { String forwarded=request.getHeader("X-Forwarded-For"); return forwarded==null||forwarded.isBlank()?request.getRemoteAddr():forwarded.split(",")[0].trim(); }
}
