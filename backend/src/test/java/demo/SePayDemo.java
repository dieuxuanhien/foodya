package demo;

import com.foodya.backend.application.dto.PaymentGatewayDtos.SePayTransfer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.FoodyaBackendApplication;
import com.foodya.backend.application.ports.in.PaymentUseCase;
import com.foodya.backend.application.ports.out.PaymentTransactionPort;
import com.foodya.backend.application.ports.out.RouteDistancePort;
import com.foodya.backend.application.ports.out.WeatherContextPort;
import com.foodya.backend.domain.value_objects.PaymentGateway;
import com.foodya.backend.domain.value_objects.PaymentTransactionStatus;
import com.foodya.backend.interfaces.rest.support.CurrentUser;
import io.github.cdimascio.dotenv.Dotenv;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** Only on the test classpath. Simulation asks SePay to send a real sandbox webhook. */
@Configuration
public class SePayDemo {
    public static void main(String[] args) {
        // Import only the sandbox settings. The normal .env also contains the main DB configuration.
        var env = Dotenv.configure().ignoreIfMalformed().load();
        var app = new SpringApplication(FoodyaBackendApplication.class, SePayDemo.class);
        var settings = new HashMap<String,Object>(Map.of(
                "foodya.sepay.account", required(env, "FOODYA_SEPAY_ACCOUNT"),
                "foodya.sepay.bank-id", required(env, "FOODYA_SEPAY_BANK_ID"),
                "foodya.sepay.webhook-secret", required(env, "FOODYA_SEPAY_WEBHOOK_SECRET")));
        for (String name : List.of("merchant-id", "secret-key", "ipn-secret", "payout-secret", "tpb-platform")) {
            String property = name.equals("tpb-platform") ? "platform" : name;
            settings.put("foodya.sepay." + property, required(env, "FOODYA_SEPAY_" + name.toUpperCase(Locale.ROOT).replace('-', '_')));
        }
        for (String name : List.of("mode","auto-limit","interval-ms","max-retries")) {
            String value = env.get("FOODYA_PAYOUT_" + name.toUpperCase(Locale.ROOT).replace('-', '_'));
            if (value != null) settings.put("foodya.payout." + name, value);
        }
        settings.put("foodya.payout.actor", "12121212-1212-1212-1212-121212121212");
        app.setDefaultProperties(settings);
        app.run(
                "--spring.profiles.active=test",
                "--spring.config.location=classpath:/application-test.yml",
                "--spring.datasource.url=jdbc:h2:mem:sepay_demo;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "--spring.datasource.driver-class-name=org.h2.Driver",
                "--spring.datasource.username=sa", "--spring.datasource.password=",
                "--spring.flyway.placeholders.walletdemo=true", "--spring.flyway.out-of-order=true",
                "--spring.cache.enabled=false",
                "--spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
                "--server.address=127.0.0.1", "--server.port=8080",
                "--foodya.sepay.sandbox-enabled=true",
                "--foodya.security.jwt-secret=" + UUID.randomUUID() + UUID.randomUUID(),
                "--foodya.ai.generation-enabled=false",
                "--foodya.cors.allowed-origins=http://localhost:61679,http://127.0.0.1:61679,http://localhost:5173,http://127.0.0.1:5173");
    }

    private static String required(Dotenv env, String name) {
        String value = env.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing " + name + " in backend/.env");
        }
        return value;
    }

    @Bean
    org.springframework.boot.ApplicationRunner bindDemoRecipients(
            com.foodya.backend.infrastructure.adapter.payment.SePaySandboxPayoutAdapter sandbox,
            org.springframework.jdbc.core.JdbcTemplate db) {
        return args -> {
            java.util.Map<String,com.foodya.backend.application.ports.out.SePayPayoutPort.Bank> banks;
            try {
                banks = sandbox.demoBanks();
            } catch (com.foodya.backend.application.exception.ConflictException unavailable) {
                System.err.println("Sandbox accounts unavailable. Check CLI login before using payout fixtures.");
                return;
            }
            for (var entry : Map.of("DRIVER","Driver", "MERCHANT","Merchant").entrySet()) {
                var bank = banks.get(entry.getValue());
                if (bank == null) continue;
                db.update("""
                        UPDATE wallet_withdrawal_requests SET bank_code='TPB', bank_name='TPBank Sandbox',
                          account_number=?,account_name=?
                        WHERE bank_code='DEMO' AND status='PENDING' AND idempotency_key=?
                        """,bank.number(), bank.holder(),"DEMO49-" + entry.getKey() + "-PENDING");
            }
        };
    }

    @Bean @Primary
    RouteDistancePort demoDistance() {
        return (lat, lng, toLat, toLng) -> BigDecimal.valueOf(1.2);
    }

    @Bean @Primary
    WeatherContextPort demoWeather() {
        return (lat, lng) -> Optional.empty();
    }

    @Bean
    FilterRegistrationBean<Filter> onlyExposeWebhook() {
        FilterRegistrationBean<Filter> bean = new FilterRegistrationBean<>();
        bean.setOrder(Integer.MIN_VALUE + 1);
        bean.setFilter((request, response, chain) -> {
            HttpServletRequest req = (HttpServletRequest) request;
            boolean local = Set.of("127.0.0.1", "localhost", "10.0.2.2", "::1").contains(req.getServerName())
                    && req.getHeader("CF-Ray") == null && req.getHeader("CF-Connecting-IP") == null
                    && (req.getHeader("X-Forwarded-For") == null ||
                        Set.of("localhost","127.0.0.1").contains(req.getServerName()) && req.getServerPort() == 5173);
            boolean callback = "POST".equals(req.getMethod()) && Set.of("/api/v1/payments/sepay/callback",
                    "/api/v1/payments/sepay/ipn", "/api/v1/payouts/sepay/callback").contains(req.getRequestURI());
            boolean checkout = "GET".equals(req.getMethod()) && req.getRequestURI()
                    .matches("/api/v1/payments/sepay/(checkout|return)/FDG[A-F0-9]{24}");
            if (local || callback || checkout) {
                chain.doFilter(request, response);
            } else {
                ((HttpServletResponse) response).setStatus(404);
            }
        });
        return bean;
    }

    @Bean @Order(1)
    SecurityFilterChain demoPage(HttpSecurity http) throws Exception {
        return http.securityMatcher("/sepay-demo").authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
    }

    @RestController
    static class Simulator {
        private final PaymentUseCase payments;
        private final PaymentTransactionPort transactions;
        private final ObjectMapper json;
        private final String account;
        private final String bankId;
        private final Set<String> submitted = ConcurrentHashMap.newKeySet();
        private final Set<String> checking = ConcurrentHashMap.newKeySet();

        Simulator(PaymentUseCase payments, PaymentTransactionPort transactions, ObjectMapper json,
                  @Value("${foodya.sepay.account}") String account,
                  @Value("${foodya.sepay.bank-id}") UUID bankId) {
            this.bankId = bankId.toString();
            this.payments = payments;
            this.transactions = transactions;
            this.json = json;
            this.account = account;
        }

        @GetMapping(value = "/sepay-demo", produces = "text/html;charset=UTF-8")
        byte[] page() throws IOException {
            return new ClassPathResource("sepay-demo.html").getContentAsByteArray();
        }

        record Simulation(String transactionRef) {}

        @PostMapping("/api/v1/customer/orders/{orderId}/sepay-simulation")
        ResponseEntity<Map<String, Boolean>> simulate(@PathVariable UUID orderId, Authentication auth,
                                                      @RequestBody Simulation request) throws InterruptedException {
            var status = payments.getPaymentStatus(orderId, CurrentUser.userId(auth));
            String code = status.transactionRef();
            if (code == null || !code.matches("FDO[A-Z0-9]{7}") || !code.equals(request.transactionRef()) || !"UNPAID".equals(status.orderPaymentStatus())) {
                return ResponseEntity.status(409).body(Map.of("submitted", false));
            }
            var txn = transactions.findByGatewayTxnRef(code).orElseThrow();
            if (txn.getGateway() != PaymentGateway.SEPAY || txn.getStatus() != PaymentTransactionStatus.PROCESSING
                    || !orderId.equals(txn.getOrderId())) {
                return ResponseEntity.status(409).body(Map.of("submitted", false));
            }
            if (checking.add(code)) {
                try {
                    // Only the authenticated owner of a pending sandbox QR can trigger a simulation.
                    if (!submitted.contains(code)) {
                        cli("sandbox", "simulate", "payment_in", "--bank-account", bankId,
                                "--amount", Long.toString(txn.getAmount()), "--override", "content=" + code,
                                "--idempotency-key", txn.getId().toString());
                        submitted.add(code);
                    }
                    // A 202 is not payment. Read the independently recorded transfer with the
                    // signed-in CLI, so even a delayed webhook does not block a presentation.
                    var rows = json.readTree(cli("transaction", "list", "--bank-account", bankId,
                            "--transfer-type", "in", "--search", code));
                    for (var row : rows) {
                        if (!bankId.equals(row.path("bank_account_id").asText())
                                || !code.equalsIgnoreCase(row.path("code").asText())
                                || !"in".equals(row.path("transfer_type").asText())
                                || !account.equals(row.path("account_number").asText())) continue;
                        var booked = java.time.LocalDateTime.parse(row.path("transaction_date").asText(),
                                java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
                        if (booked.atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toInstant()
                                .isBefore(txn.getCreatedAt().truncatedTo(java.time.temporal.ChronoUnit.SECONDS))) continue;
                        payments.reconcileSePay(new SePayTransfer("api:" + UUID.fromString(row.path("id").asText()),
                                code, row.path("reference_number").asText(null), row.path("transaction_date").asText(),
                                new BigDecimal(row.path("amount_in").asText()), true, true));
                    }
                } catch (IOException ex) {
                    return ResponseEntity.status(503).body(Map.of("submitted", submitted.contains(code)));
                } finally {
                    checking.remove(code);
                }
            }
            return ResponseEntity.accepted().body(Map.of("submitted", true));
        }

        private byte[] cli(String... args) throws IOException, InterruptedException {
            List<String> command = new ArrayList<>(List.of("sepay", "--env", "sandbox", "--no-input", "--json"));
            command.addAll(List.of(args));
            Process p = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            var output = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try (var in = p.getInputStream()) {
                    return in.readNBytes(256 * 1024);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            try {
                if (!p.waitFor(10, TimeUnit.SECONDS) || p.exitValue() != 0) {
                    throw new IOException("SePay sandbox CLI unavailable");
                }
                return output.join();
            } finally {
                if (p.isAlive()) p.destroyForcibly();
            }
        }
    }
}
