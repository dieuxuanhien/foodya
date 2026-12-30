package com.foodya.backend.infrastructure.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.ports.in.CatalogUseCase;
import com.foodya.backend.application.ports.in.DeliveryRouteUseCase;
import com.foodya.backend.application.ports.in.DriverEarningsUseCase;
import com.foodya.backend.application.ports.in.DriverLifecycleUseCase;
import com.foodya.backend.application.ports.in.OrderBatchingUseCase;
import com.foodya.backend.application.ports.in.PaymentUseCase;
import com.foodya.backend.application.ports.in.SettlementUseCase;
import com.foodya.backend.application.ports.in.WalletUseCase;
import com.foodya.backend.application.ports.out.DriverOnlineSessionPort;
import com.foodya.backend.infrastructure.integration.GoongMapsClient;
import com.foodya.backend.application.usecases.DriverLifecycleService;
import com.foodya.backend.application.support.PaginationPolicy;
import com.foodya.backend.application.usecases.*;
import com.foodya.backend.application.usecases.ai.AiCatalogIndexService;
import com.foodya.backend.application.usecases.ai.AiGenerationService;
import com.foodya.backend.application.usecases.ai.AiIntentRetrievalService;
import com.foodya.backend.application.usecases.policy.BackupPolicyEnforcementService;
import com.foodya.backend.application.usecases.policy.RetentionPolicyEnforcementService;
import com.foodya.backend.application.ports.out.*;
import com.foodya.backend.application.ports.in.AiCatalogRebuildUseCase;
import com.foodya.backend.application.usecases.ai.AiCatalogRebuildDebouncer;
import com.foodya.backend.application.usecases.ai.AiCatalogRebuildService;
import com.foodya.backend.infrastructure.adapter.AsyncTaskAdapter;
import com.foodya.backend.application.ports.in.AiCatalogRebuildUseCase;
import com.foodya.backend.application.usecases.ai.AiCatalogRebuildDebouncer;
import com.foodya.backend.application.usecases.ai.AiCatalogRebuildService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Application Service Bean Configuration.
 * Keeps application use cases framework-free and wires them explicitly here.
 */
@Configuration
@EnableConfigurationProperties({
	SecretSourcesProperties.class,
	SecurityProperties.class,
	RateLimitProperties.class
})
public class AppConfig {
    @Bean
    public SePayPayoutService sePayPayoutService(WalletPort wallets, PayoutJobsPort jobs, SePayPayoutPort bank,
            com.foodya.backend.application.ports.in.NotificationUseCase notifications,
            @org.springframework.beans.factory.annotation.Value("${foodya.sepay.sandbox-enabled:false}") boolean enabled,
            @org.springframework.beans.factory.annotation.Value("${foodya.payout.mode:MANUAL}") String mode,
            @org.springframework.beans.factory.annotation.Value("${foodya.payout.auto-limit:500000}") java.math.BigDecimal limit,
            @org.springframework.beans.factory.annotation.Value("${foodya.payout.max-retries:3}") int retries,
            @org.springframework.beans.factory.annotation.Value("${foodya.payout.actor:}") String actor) {
        return new SePayPayoutService(wallets,jobs,bank,notifications,enabled ? mode : "MANUAL",limit,retries,
                actor.isBlank() ? null : java.util.UUID.fromString(actor));
    }


	@Bean
	public AuthService authService(
			UserAccountPort userAccountPort,
			RefreshTokenPort refreshTokenPort,
			PasswordResetChallengePort passwordResetChallengePort,
			AuditLogService auditLogService,
			PasswordHashPort passwordHashPort,
			TokenPort tokenPort,
			SecurityPolicyPort securityPolicyPort,
			OtpDeliveryPort otpDeliveryPort) {
		return new AuthService(userAccountPort, refreshTokenPort, passwordResetChallengePort,
				auditLogService, passwordHashPort, tokenPort, securityPolicyPort, otpDeliveryPort);
	}

	@Bean
	public ProfileService profileService(
			UserAccountPort userAccountPort,
			PasswordHashPort passwordHashPort,
			AuditLogService auditLogService,
			UserAvatarStoragePort userAvatarStoragePort) {
		return new ProfileService(userAccountPort, passwordHashPort, auditLogService, userAvatarStoragePort);
	}

	@Bean
	public CatalogUseCase catalogService(
			CatalogQueryPort catalogQueryPort,
			CategoryTaxonomyPort categoryTaxonomyPort,
			SystemParameterPort systemParameterPort,
			PaginationPolicy paginationPolicy,
			GeoPort geoPort) {
		return new CatalogService(catalogQueryPort, categoryTaxonomyPort, systemParameterPort, paginationPolicy, geoPort);
	}

	@Bean
	public MerchantCatalogService merchantCatalogService(
			RestaurantPort restaurantPort,
			MenuCategoryPort menuCategoryPort,
			MenuItemPort menuItemPort,
			CategoryTaxonomyPort categoryTaxonomyPort,
			SystemParameterPort systemParameterPort,
			PaginationPolicy paginationPolicy,
			GeoPort geoPort,
			MenuItemImageStoragePort menuItemImageStoragePort,
			RestaurantImageStoragePort restaurantImageStoragePort,
			CatalogChangeEventPort catalogChangeEventPort) {
		return new MerchantCatalogService(
				restaurantPort,
				menuCategoryPort,
				menuItemPort,
				categoryTaxonomyPort,
				systemParameterPort,
				paginationPolicy,
				geoPort,
				menuItemImageStoragePort,
				restaurantImageStoragePort,
				catalogChangeEventPort
		);
	}

	@Bean
	public OrderCheckoutService orderCheckoutService(
			OrderCheckoutPort orderCheckoutPort,
			CartPort cartPort,
			CartItemPort cartItemPort,
			RouteDistancePort routeDistancePort,
			SystemParameterPort systemParameterPort,
			OrderEventPublisherPort orderEventPublisherPort,
			WeatherContextPort weatherContextPort,
			DriverOnlineSessionPort driverOnlineSessionPort,
			OrderManagementPort orderManagementPort) {
		return new OrderCheckoutService(orderCheckoutPort, cartPort, cartItemPort, routeDistancePort, systemParameterPort, orderEventPublisherPort, weatherContextPort, driverOnlineSessionPort, orderManagementPort);
	}

	@Bean
	public OrderLifecycleService orderLifecycleService(
			OrderManagementPort orderManagementPort,
			RestaurantPort restaurantPort,
			DeliveryTrackingPointPort deliveryTrackingPointPort,
			OrderEventPublisherPort orderEventPublisherPort,
			UserAccountPort userAccountPort,
			OrderTrackingUpdatePublisherPort orderTrackingUpdatePublisherPort,
			PaginationPolicy paginationPolicy,
			DriverMatchingPort driverMatchingPort,
			DriverOnlineSessionPort driverOnlineSessionPort,
			DeliveryRouteQueryPort deliveryRouteQueryPort,
			OrderClosureService orderClosureService,
			WalletUseCase walletUseCase,
			OrderBatchingUseCase batching) {
		return new OrderLifecycleService(orderManagementPort, restaurantPort, deliveryTrackingPointPort, orderEventPublisherPort, userAccountPort, orderTrackingUpdatePublisherPort, paginationPolicy, driverMatchingPort, driverOnlineSessionPort, deliveryRouteQueryPort, orderClosureService, walletUseCase, batching);
	}

	@Bean
	public OrderReviewService orderReviewService(
			OrderManagementPort orderManagementPort,
			OrderReviewPort orderReviewPort,
			RestaurantPort restaurantPort) {
		return new OrderReviewService(orderManagementPort, orderReviewPort, restaurantPort);
	}

	@Bean
	public CartService cartService(
			CartPort cartPort,
			CartItemPort cartItemPort,
			MenuItemPort menuItemPort,
			RestaurantPort restaurantPort) {
		return new CartService(cartPort, cartItemPort, menuItemPort, restaurantPort);
	}

	@Bean
	public NotificationService notificationService(
			NotificationLogPort notificationLogPort,
			PushNotificationPort pushNotificationPort,
			DeviceTokenPort deviceTokenPort,
			PaginationPolicy paginationPolicy) {
		return new NotificationService(notificationLogPort, pushNotificationPort, deviceTokenPort, paginationPolicy);
	}

	@Bean
	public SystemParameterService systemParameterService(
			SystemParameterPort systemParameterPort,
			AuditLogPort auditLogPort) {
		return new SystemParameterService(systemParameterPort, auditLogPort);
	}

	@Bean
	public AdminUserService adminUserService(
			AdminUserPort adminUserPort,
			PaginationPolicy paginationPolicy,
			AuditLogService auditLogService,
			PasswordHashPort passwordHashPort) {
		return new AdminUserService(adminUserPort, paginationPolicy, auditLogService, passwordHashPort);
	}

	@Bean
	public AdminGovernanceService adminGovernanceService(
			AdminRestaurantPort adminRestaurantPort,
			AdminOrderPort adminOrderPort,
			AdminMenuItemPort adminMenuItemPort,
			MenuCategoryPort menuCategoryPort,
			CategoryTaxonomyPort categoryTaxonomyPort,
			SystemParameterPort systemParameterPort,
			AdminUserPort adminUserPort,
			PaginationPolicy paginationPolicy,
			AuditLogService auditLogService,
			OrderPaymentPort orderPaymentPort,
			PaymentTransactionPort payments,
			GeoPort geo,
			OrderClosureService orderClosureService,
			CatalogChangeEventPort catalogChangeEventPort,
			WalletUseCase walletUseCase,
			OrderBatchingUseCase batching) {
		return new AdminGovernanceService(
				adminRestaurantPort,
				adminOrderPort,
				adminMenuItemPort,
				menuCategoryPort,
				categoryTaxonomyPort,
				systemParameterPort,
				adminUserPort,
				paginationPolicy,
				auditLogService,
				orderPaymentPort,
				payments,
				geo,
				orderClosureService,
				catalogChangeEventPort,
				walletUseCase,
				batching
		);
	}

	@Bean
	public AdminCategoryTaxonomyService adminCategoryTaxonomyService(
			CategoryTaxonomyPort categoryTaxonomyPort,
			AuditLogService auditLogService) {
		return new AdminCategoryTaxonomyService(categoryTaxonomyPort, auditLogService);
	}

	@Bean
	public RevenueReportService revenueReportService(RevenueReportPort revenueReportPort) {
		return new RevenueReportService(revenueReportPort);
	}

	@Bean
	public AiCatalogIndexPort aiCatalogIndexService(
			MenuItemPort menuItemPort,
			RestaurantPort restaurantPort,
			AiEmbeddingPort aiEmbeddingPort,
			AiCatalogVectorPort aiCatalogVectorPort) {
		return new AiCatalogIndexService(menuItemPort, restaurantPort, aiEmbeddingPort, aiCatalogVectorPort);
	}

	@Bean(destroyMethod = "shutdown")
	public java.util.concurrent.ExecutorService aiCatalogRebuildExecutor() {
		return java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
			Thread worker = new Thread(runnable, "ai-catalog-rebuild-worker");
			worker.setDaemon(true);
			return worker;
		});
	}

	@Bean
	public AsyncTaskPort aiCatalogRebuildWorker(java.util.concurrent.ExecutorService aiCatalogRebuildExecutor) {
		return new AsyncTaskAdapter(aiCatalogRebuildExecutor);
	}

	@Bean(destroyMethod = "shutdownNow")
	public java.util.concurrent.ScheduledExecutorService aiCatalogDebounceScheduler() {
		return java.util.concurrent.Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread scheduler = new Thread(runnable, "ai-catalog-debounce-scheduler");
			scheduler.setDaemon(true);
			return scheduler;
		});
	}

	@Bean
	public AiCatalogRebuildDebouncer aiCatalogRebuildDebouncer(
			AiCatalogRebuildUseCase aiCatalogRebuildUseCase,
			java.util.concurrent.ScheduledExecutorService aiCatalogDebounceScheduler,
			@org.springframework.beans.factory.annotation.Value("${foodya.ai.catalog.rebuild-debounce-millis:60000}") long debounceMillis) {
		return new AiCatalogRebuildDebouncer(aiCatalogRebuildUseCase, aiCatalogDebounceScheduler, debounceMillis);
	}

	@Bean
	public AiCatalogRebuildUseCase aiCatalogRebuildService(
			AiCatalogIndexPort aiCatalogIndexService,
			AiCatalogRebuildLockPort aiCatalogRebuildLockPort,
			AsyncTaskPort aiCatalogRebuildWorker) {
		return new AiCatalogRebuildService(aiCatalogIndexService, aiCatalogRebuildLockPort, aiCatalogRebuildWorker);
	}

	@Bean
	public AiRetrievalPort aiIntentRetrievalService(
			MenuItemPort menuItemPort,
			RestaurantPort restaurantPort,
			SystemParameterPort systemParameterPort,
			GeoPort geoPort,
			WeatherCacheService weatherCacheService,
			AiEmbeddingPort aiEmbeddingPort,
			AiCatalogVectorPort aiCatalogVectorPort,
			AiCatalogLexicalPort aiCatalogLexicalPort) {
		return new AiIntentRetrievalService(menuItemPort, restaurantPort, systemParameterPort, geoPort,
				weatherCacheService, aiEmbeddingPort, aiCatalogVectorPort, aiCatalogLexicalPort);
	}

	@Bean
	public AiGenerationPort aiGenerationService(AiDraftPort aiDraftPort,
			@org.springframework.beans.factory.annotation.Value("${foodya.ai.generation-enabled:true}") boolean enabled) {
		return new AiGenerationService(aiDraftPort, enabled);
	}

	@Bean
	public AiRecommendationService aiRecommendationService(
			AiRetrievalPort aiRetrievalPort,
			AiGenerationPort aiGenerationPort,
			UserAccountPort userAccountPort,
			AiChatHistoryPort aiChatHistoryPort) {
		return new AiRecommendationService(aiRetrievalPort, aiGenerationPort, userAccountPort, aiChatHistoryPort);
	}

	@Bean
	public WeatherCacheService weatherCacheService(
			WeatherContextPort weatherContextPort,
			CachePort cachePort,
			GeoPort geoPort) {
		return new WeatherCacheService(weatherContextPort, cachePort, geoPort);
	}

	@Bean
	public DriverLocationCacheService driverLocationCacheService(CachePort cachePort) {
		return new DriverLocationCacheService(cachePort);
	}

	@Bean
	public BackupPolicyEnforcementService backupPolicyEnforcementService(SystemParameterPort systemParameterPort) {
		return new BackupPolicyEnforcementService(systemParameterPort);
	}

	@Bean
	public RetentionPolicyEnforcementService retentionPolicyEnforcementService(
			SystemParameterPort systemParameterPort,
			AuditLogPort auditLogPort,
			DeliveryTrackingPointPort deliveryTrackingPointPort,
			AiChatHistoryPort aiChatHistoryPort) {
		return new RetentionPolicyEnforcementService(systemParameterPort, auditLogPort, deliveryTrackingPointPort, aiChatHistoryPort);
	}

	@Bean
	public AuditLogService auditLogService(AuditLogPort auditLogPort, PaginationPolicy paginationPolicy) {
		return new AuditLogService(auditLogPort, paginationPolicy);
	}

	@Bean
	public PaginationPolicy paginationPolicy(SystemParameterPort systemParameterPort) {
		return new PaginationPolicy(systemParameterPort);
	}

	@Bean
	public HealthReadinessService healthReadinessService(HealthCheckPort healthCheckPort) {
		return new HealthReadinessService(healthCheckPort);
	}

	@Bean
	public IntegrationProbeService integrationProbeService(FirebaseConfigPort firebaseConfigPort,
			SupabaseConfigPort supabaseConfigPort) {
		return new IntegrationProbeService(firebaseConfigPort, supabaseConfigPort);
	}

	@Bean
	public IntegrationStatusService integrationStatusService(IntegrationSecretPort integrationSecretPort) {
		return new IntegrationStatusService(integrationSecretPort);
	}

	@Bean
	public DriverLifecycleUseCase driverLifecycleService(DriverOnlineSessionPort driverOnlineSessionPort,
			GeoPort geoPort,
			DriverLocationCachePort driverLocationCachePort) {
		return new DriverLifecycleService(driverOnlineSessionPort, geoPort, driverLocationCachePort);
	}

	@Bean
	public OrderBatchingUseCase orderBatchingService(
			OrderManagementPort orderManagementPort,
			DriverOnlineSessionPort driverOnlineSessionPort,
			DistanceMatrixPort distanceMatrixPort,
			VrpSolverPort vrpSolverPort,
			OrderBatchPort orderBatchPort,
			GeoPort geoPort,
			OrderEventPublisherPort orderEventPublisherPort,
			SystemParameterPort systemParameterPort,
			DriverMatchingPort driverMatchingPort,
			RestaurantPort restaurantPort,
			DeliveryRouteUseCase deliveryRouteUseCase,
			OrderClosureService orderClosureService,
			WalletUseCase walletUseCase) {
		return new OrderBatchingService(orderManagementPort, driverOnlineSessionPort,
				distanceMatrixPort, vrpSolverPort, orderBatchPort, geoPort,
				orderEventPublisherPort, systemParameterPort, driverMatchingPort, restaurantPort,
				deliveryRouteUseCase, orderClosureService, walletUseCase);
	}

	@Bean
	public SettlementUseCase settlementService(
			SettlementPort settlementPort,
			UserAccountPort userAccountPort,
			PaginationPolicy paginationPolicy) {
		return new SettlementService(settlementPort, userAccountPort, paginationPolicy);
	}

	@Bean
	public WalletUseCase walletService(
			WalletPort walletPort,
			UserAccountPort userAccountPort,
			OrderManagementPort orderManagementPort,
			RestaurantPort restaurantPort,
			SePayPort sePay) {
		return new WalletService(walletPort, userAccountPort, orderManagementPort, restaurantPort, sePay);
	}

	@Bean
	public OrderClosureService orderClosureService(
			OrderManagementPort orderManagementPort,
			OrderBatchPort orderBatchPort,
			DriverOnlineSessionPort driverOnlineSessionPort,
			OrderPaymentPort orderPaymentPort,
			RestaurantPort restaurantPort,
			OrderEventPublisherPort orderEventPublisherPort,
			PaymentUseCase paymentUseCase,
			SystemParameterPort systemParameterPort,
			WalletUseCase walletUseCase) {
		return new OrderClosureService(orderManagementPort, orderBatchPort, driverOnlineSessionPort,
				orderPaymentPort, restaurantPort, orderEventPublisherPort, paymentUseCase, systemParameterPort, walletUseCase);
	}

	@Bean
	public DriverEarningsUseCase driverEarningsService(OrderManagementPort orderManagementPort) {
		return new DriverEarningsService(orderManagementPort);
	}

	@Bean
	public PaymentUseCase paymentService(
			OrderManagementPort orderManagementPort,
			OrderPaymentPort orderPaymentPort,
			PaymentTransactionPort paymentTransactionPort,
			PaymentGatewayPort paymentGatewayPort,
			WalletPort walletPort, SePayPort sePay, SePayReceiptPort receipts) {
		return new PaymentService(orderManagementPort, orderPaymentPort, paymentTransactionPort, paymentGatewayPort, walletPort, sePay, receipts);
	}

	/**
	 * RouteCalculationPort is provided by @Component GoongTripAdapter (component scanning);
	 * only non-annotated services are wired here.
	 */
	@Bean
	public DeliveryRoutePort deliveryRoutePort(
			com.foodya.backend.infrastructure.repository.DeliveryRouteRepository repository,
			ObjectMapper objectMapper) {
		return new com.foodya.backend.infrastructure.adapter.DeliveryRoutePersistenceAdapter(repository, objectMapper);
	}

	@Bean
	public DeliveryRouteUseCase deliveryRouteService(
			RouteCalculationPort routeCalculationPort,
			DeliveryRoutePort deliveryRoutePort,
			OrderManagementPort orderManagementPort,
			RestaurantPort restaurantPort,
			DriverOnlineSessionPort driverOnlineSessionPort,
			OrderBatchPort orderBatchPort) {
		return new com.foodya.backend.application.usecases.DeliveryRouteService(
				routeCalculationPort, deliveryRoutePort, orderManagementPort,
				restaurantPort, driverOnlineSessionPort, orderBatchPort);
	}
}

