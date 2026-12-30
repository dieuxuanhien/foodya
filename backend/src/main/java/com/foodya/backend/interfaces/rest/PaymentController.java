package com.foodya.backend.interfaces.rest;

import com.foodya.backend.application.ports.in.PaymentUseCase;
import com.foodya.backend.interfaces.rest.dto.*;
import com.foodya.backend.interfaces.rest.support.CurrentUser;
import com.foodya.backend.interfaces.rest.support.RequestTrace;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Payments", description = "Online payment initiation, callbacks and status")
public class PaymentController {

    private final PaymentUseCase paymentUseCase;

    public PaymentController(PaymentUseCase paymentUseCase) {
        this.paymentUseCase = paymentUseCase;
    }

    @Operation(summary = "Initiate payment", description = "Creates a gateway transaction and returns a SePay QR image or gateway redirect URL.")
    @PostMapping("/api/v1/customer/orders/{orderId}/pay")
    public ResponseEntity<ApiSuccessResponse<PaymentApiResponses.PaymentInitiationResponse>> initiate(
            @PathVariable UUID orderId,
            @Valid @RequestBody InitiatePaymentApiRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        PaymentUseCase.PaymentInitiation result = paymentUseCase.initiatePayment(
                orderId, CurrentUser.userId(authentication), request.paymentMethod(),
                clientIp(httpRequest), request.returnUrl());
        return ResponseEntity.ok(ApiSuccessResponse.of(
                new PaymentApiResponses.PaymentInitiationResponse(result.orderId(), result.paymentUrl(),
                        result.transactionRef(), result.amount()),
                RequestTrace.from(httpRequest)));
    }

    @Operation(summary = "Payment status", description = "Returns the order payment status and latest gateway transaction status.")
    @GetMapping("/api/v1/customer/orders/{orderId}/payment-status")
    public ResponseEntity<ApiSuccessResponse<PaymentApiResponses.PaymentStatusResponse>> status(
            @PathVariable UUID orderId, Authentication authentication, HttpServletRequest httpRequest) {
        PaymentUseCase.PaymentStatusView view =
                paymentUseCase.getPaymentStatus(orderId, CurrentUser.userId(authentication));
        return ResponseEntity.ok(ApiSuccessResponse.of(
                new PaymentApiResponses.PaymentStatusResponse(view.orderId(), view.orderPaymentStatus(),
                        view.transactionStatus(), view.paymentMethod(), view.transactionRef()),
                RequestTrace.from(httpRequest)));
    }

    @Operation(summary = "Receive signed SePay sandbox transfers")
    @PostMapping(value = "/api/v1/payments/sepay/callback", consumes = "application/json")
    public ResponseEntity<Map<String, Boolean>> sePayCallback(
            @RequestBody byte[] payload,
            @RequestHeader(value = "X-SePay-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-SePay-Signature", required = false) String signature) {
        PaymentUseCase.TransferResult result = paymentUseCase.handleSePay(payload, timestamp, signature);
        return ResponseEntity.status(result == PaymentUseCase.TransferResult.UNAUTHORIZED ? 401 : 200)
                .body(Map.of("success", result == PaymentUseCase.TransferResult.ACCEPTED));
    }

    @Operation(summary = "Refund a completed online payment to the customer's Foodya wallet",
            description = "For cancelled, failed or delivered orders. Credits the full confirmed amount once. "
                    + "Bank transfers are recorded separately on withdrawal.")
    @PostMapping("/api/v1/admin/orders/{orderId}/refund")
    public ResponseEntity<ApiSuccessResponse<PaymentUseCase.PaymentRefundView>> refund(
            @PathVariable UUID orderId,
            @RequestBody(required = false) Map<String, String> body,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        String reason = body == null ? null : body.get("reason");
        PaymentUseCase.PaymentRefundView view = paymentUseCase.refundOrder(
                orderId, CurrentUser.userId(authentication).toString(),
                reason == null || reason.isBlank() ? "admin refund" : reason);
        return ResponseEntity.ok(ApiSuccessResponse.of(view, RequestTrace.from(httpRequest)));
    }

    @PostMapping(value="/api/v1/payments/sepay/ipn", consumes="application/json")
    public ResponseEntity<Map<String,Boolean>> ipn(@RequestBody byte[] payload,
            @RequestHeader(value="X-Secret-Key", required=false) String secret) {
        var result = paymentUseCase.handleCallback(payload, secret);
        boolean accepted = result.success() || "REFUNDED".equals(result.status());
        return ResponseEntity.status(!result.verified() ? 401 : accepted ? 200 : 422)
                .body(Map.of("success", accepted));
    }

    @GetMapping("/api/v1/payments/sepay/checkout/{ref}")
    public ResponseEntity<Void> checkout(@PathVariable String ref) {
        var session = paymentUseCase.checkout(ref);
        String destination = session.url() == null ? "/api/v1/payments/sepay/return/" + ref : session.url();
        return ResponseEntity.status(302).header("Cache-Control", "no-store").header("Referrer-Policy","no-referrer")
                .location(URI.create(destination)).build();
    }

    @GetMapping("/api/v1/payments/sepay/return/{ref}")
    public ResponseEntity<String> receipt(@PathVariable String ref) {
        var session = paymentUseCase.checkout(ref);
        String message = switch (session.status()) {
            case "COMPLETED" -> "Đã thanh toán";
            case "REFUNDED" -> "Đã hoàn vào ví Foodya";
            case "PROCESSING" -> "Chưa nhận được xác nhận từ SePay";
            default -> "Phiên thanh toán đã kết thúc";
        };
        String retry = session.url() == null ? "" :
                "<p><a href='/api/v1/payments/sepay/checkout/" + ref + "'>Quay lại SePay</a> · <a href=''>Kiểm tra lại</a></p>";
        return ResponseEntity.ok().header("Content-Type","text/html;charset=UTF-8").header("Cache-Control","no-store").header("Referrer-Policy","no-referrer")
                .body("""
                <!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Foodya · SePay Sandbox</title><body style="font:17px system-ui;background:#eff7ee;color:#10392f;padding:10vh 6vw">
                <main style="max-width:490px;margin:auto;padding:32px;border-radius:24px;background:white">
                <strong>Foodya · SePay Sandbox</strong><h1>%s</h1><p>%s đ</p>%s</main></body></html>
                """.formatted(message, java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("vi-VN"))
                        .format(session.amount()), retry));
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
