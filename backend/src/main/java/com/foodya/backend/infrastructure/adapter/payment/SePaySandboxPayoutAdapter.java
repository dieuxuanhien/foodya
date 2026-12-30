package com.foodya.backend.infrastructure.adapter.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.exception.ConflictException;
import com.foodya.backend.application.ports.out.SePayPayoutPort;
import com.foodya.backend.application.ports.out.WalletPort;
import com.foodya.backend.domain.value_objects.TransferEvidence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Component
public class SePaySandboxPayoutAdapter implements SePayPayoutPort {
    private final ObjectMapper json;
    private final String platform;
    private final String secret;
    private final boolean sandbox;

    public SePaySandboxPayoutAdapter(ObjectMapper json,
            @Value("${foodya.sepay.sandbox-enabled:false}") boolean sandbox,
            @Value("${foodya.sepay.platform:}") String platform,
            @Value("${foodya.sepay.payout-secret:}") String secret) {
        this.json = json;
        this.sandbox = sandbox;
        this.platform = platform;
        this.secret = secret;
    }

    public boolean authenticate(byte[] body, String time, String signature) {
        return sandbox && SePaySandboxAdapter.authenticated(secret,body,time,signature);
    }

    public Map<String,Bank> demoBanks() {
        Map<String,Bank> result = new HashMap<>();
        for (var row : cli("bank-account","list")) {
            String label = row.path("label").asText();
            if (!label.startsWith("Foodya ") || !"TPB".equals(row.path("bank_code").asText())
                    || !row.path("active").asBoolean()) continue;
            var bank = new Bank(UUID.fromString(row.path("id").asText()),row.path("account_number").asText(),
                    row.path("account_holder_name").asText(),new BigDecimal(row.path("accumulated").asText()));
            if (result.put(label.substring(7),bank) != null) throw new ConflictException("Duplicate test bank label");
        }
        return result;
    }

    @Override
    public Route resolve(WalletPort.Withdrawal request) {
        var banks = demoBanks();
        var source = banks.get("Platform");
        if (source == null || !platform.equals(source.id().toString())) throw new ConflictException("Check sandbox platform bank");
        var expected = new TransferEvidence(request.bankCode(),request.accountNumber(),request.accountName(),request.amount());
        String role = "DRIVER".equals(request.ownerRole()) ? "Driver" : "Merchant";
        var recipient = banks.entrySet().stream().filter(entry -> Set.of(role,role+"B").contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .filter(b -> expected.matches("TPB",b.number(),b.holder(),request.amount())).findFirst()
                .orElseThrow(() -> new ConflictException("Recipient must match a Foodya TPBank sandbox account"));
        return new Route(source,recipient);
    }

    @Override
    public UUID ensureTransfer(UUID bank, String ref, BigDecimal amount, boolean incoming) {
        String direction = incoming ? "in" : "out";
        UUID existing = lookup(bank,ref,amount,direction);
        if (existing != null) return existing;
        UUID key = UUID.nameUUIDFromBytes((ref+"-"+direction).getBytes(StandardCharsets.US_ASCII));
        cli("sandbox","simulate","payment_"+direction,"--bank-account",bank.toString(),
                "--amount", Long.toString(amount.longValueExact()),"--override","content="+ref,"--idempotency-key",key.toString());
        UUID recorded = lookup(bank,ref,amount,direction);
        if (recorded == null) throw new ConflictException("SePay has not confirmed both movements. Reconciliation pending.");
        return recorded;
    }

    private UUID lookup(UUID bank,String ref,BigDecimal amount,String direction) {
        var rows = cli("transaction","list","--bank-account",bank.toString(),"--transfer-type",direction,"--search",ref);
        if (!rows.isArray()) throw new ConflictException("Unable to verify SePay history");
        UUID found = null;
        for (var row : rows) {
            if (!ref.equals(row.path("transaction_content").asText())) throw new ConflictException("Ambiguous payout reference");
            if (found != null || !bank.toString().equals(row.path("bank_account_id").asText())
                    || !direction.equals(row.path("transfer_type").asText())
                    || amount.compareTo(new BigDecimal(row.path("amount_"+direction).asText())) != 0) {
                throw new ConflictException("Conflicting sandbox transactions require review");
            }
            found = UUID.fromString(row.path("id").asText());
        }
        return found;
    }

    private JsonNode cli(String... args) {
        if (!sandbox || platform.isBlank() || secret.isBlank()) throw new ConflictException("Sandbox payouts disabled");
        var command = new ArrayList<>(List.of("sepay","--env","sandbox","--no-input","--json"));
        command.addAll(List.of(args));
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            final var stream = process.getInputStream();
            var output = CompletableFuture.supplyAsync(() -> {
                try (stream) { return stream.readNBytes(512 * 1024); }
                catch (IOException e) { return new byte[0]; }
            });
            if (process.waitFor(12,TimeUnit.SECONDS) && process.exitValue()==0) {
                JsonNode node = json.readTree(output.join());
                if (node != null && !node.isMissingNode()) return node;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            throw new ConflictException("Unable to run SePay sandbox CLI");
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
        }
        throw new ConflictException("SePay sandbox did not confirm this step. Check reconciliation.");
    }
}
