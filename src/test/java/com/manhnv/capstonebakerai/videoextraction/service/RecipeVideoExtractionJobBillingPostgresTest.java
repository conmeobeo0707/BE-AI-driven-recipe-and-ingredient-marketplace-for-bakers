package com.manhnv.capstonebakerai.videoextraction.service;

import java.time.LocalDateTime;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.loyalty.config.LoyaltyProperties;
import com.manhnv.capstonebakerai.loyalty.exception.LoyaltyErrorCode;
import com.manhnv.capstonebakerai.loyalty.repository.LoyaltyWalletRepository;
import com.manhnv.capstonebakerai.loyalty.service.LoyaltyServiceImpl;
import com.manhnv.capstonebakerai.order.repository.OrderRepository;
import com.manhnv.capstonebakerai.videoextraction.entity.RecipeVideoExtractionJob;
import com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus;
import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;
import com.manhnv.capstonebakerai.videoextraction.repository.RecipeVideoExtractionJobRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Runs job creation, charge and refund on a real PostgreSQL, because mocked repositories cannot show what is
 * rolled back or how two requests wait on the unique active key.
 */
@SpringJUnitConfig(RecipeVideoExtractionJobBillingPostgresTest.Config.class)
class RecipeVideoExtractionJobBillingPostgresTest {

    @Autowired
    private RecipeVideoExtractionJobBilling billing;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private RecipeVideoExtractionJobRepository jobRepository;
    @Autowired
    private JdbcTemplate jdbc;

    private final UUID userId = UUID.randomUUID();
    private final UUID customerId = UUID.randomUUID();
    private final UUID mediaId = UUID.randomUUID();
    private final String activeKey = userId + ":" + mediaId;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE recipe_video_extraction_job, loyalty_transactions, ai_usages, loyalty_wallets");
    }

    @Test
    void open_enoughPoints_shouldSaveJobWithItsCharge() {
        givenBalance(10);

        RecipeVideoExtractionJob job = open();

        assertThat(balance()).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT ai_usage_id FROM recipe_video_extraction_job WHERE id = ?",
                UUID.class, job.getId())).isEqualTo(job.getAiUsageId()).isNotNull();
    }

    @Test
    void open_insufficientPoints_shouldLeaveNoJobAndNoCharge() {
        givenBalance(4);

        assertInsufficientPoints();

        assertThat(count("recipe_video_extraction_job")).isZero();
        assertThat(count("ai_usages")).isZero();
        assertThat(balance()).isEqualTo(4);
    }

    @Test
    void open_sameVideoWhileFirstCommits_shouldWaitAndChargeOnce() {
        givenBalance(10);
        CompletableFuture<RecipeVideoExtractionJob> second = openSecondWhileFirstIsUncommitted(false);

        assertThatThrownBy(() -> second.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(DataIntegrityViolationException.class);

        assertThat(count("recipe_video_extraction_job")).isEqualTo(1);
        assertThat(balance()).isEqualTo(5);
    }

    @Test
    void open_sameVideoWhileFirstRollsBack_shouldCreateItsOwnJob() throws Exception {
        givenBalance(10);
        CompletableFuture<RecipeVideoExtractionJob> second = openSecondWhileFirstIsUncommitted(true);

        UUID jobId = second.get(10, TimeUnit.SECONDS).getId();

        assertThat(jdbc.queryForObject("SELECT id FROM recipe_video_extraction_job", UUID.class)).isEqualTo(jobId);
        assertThat(balance()).isEqualTo(5);
    }

    @Test
    void fail_refundable_shouldCloseJobAndRefundOnlyOnce() {
        givenBalance(10);
        UUID jobId = open().getId();

        billing.fail(jobId, RecipeVideoExtractionErrorCode.AI_TIMEOUT, true);
        billing.fail(jobId, RecipeVideoExtractionErrorCode.AI_TIMEOUT, true);

        assertThat(status(jobId)).isEqualTo("FAILED");
        assertThat(balance()).isEqualTo(10);
    }

    @Test
    void fail_notRefundable_shouldCloseJobAndKeepPoints() {
        givenBalance(10);
        UUID jobId = open().getId();

        billing.fail(jobId, RecipeVideoExtractionErrorCode.NOT_A_RECIPE, false);

        assertThat(status(jobId)).isEqualTo("FAILED");
        assertThat(balance()).isEqualTo(5);
    }

    @Test
    void fail_refundBreaks_shouldLeaveJobUnfinishedSoTheNextTryRefunds() {
        givenBalance(10);
        UUID jobId = open().getId();

        renameTable("loyalty_transactions", "loyalty_transactions_away");
        try {
            assertThatThrownBy(() -> billing.fail(jobId, RecipeVideoExtractionErrorCode.AI_TIMEOUT, true))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            renameTable("loyalty_transactions_away", "loyalty_transactions");
        }
        assertThat(status(jobId)).isEqualTo("PENDING");
        assertThat(balance()).isEqualTo(5);

        billing.fail(jobId, RecipeVideoExtractionErrorCode.AI_TIMEOUT, true);

        assertThat(status(jobId)).isEqualTo("FAILED");
        assertThat(balance()).isEqualTo(10);
    }

    @Test
    void staleQueries_shouldCountWaitingFromCreationAndRunningFromStart() {
        givenBalance(10);
        UUID jobId = open().getId();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime limit = now.minusMinutes(30);
        jdbc.update("UPDATE recipe_video_extraction_job SET created_at = ?", now.minusMinutes(50));
        assertThat(jobRepository.findPendingIdsCreatedBefore(limit)).containsExactly(jobId);
        assertThat(jobRepository.findProcessingIdsStartedBefore(limit)).isEmpty();

        jobRepository.markProcessing(jobId, now);
        assertThat(jobRepository.existsByIdAndStatus(jobId, RecipeVideoExtractionJobStatus.PROCESSING)).isTrue();
        assertThat(jobRepository.findPendingIdsCreatedBefore(limit)).isEmpty();
        assertThat(jobRepository.findProcessingIdsStartedBefore(limit)).isEmpty();

        jdbc.update("UPDATE recipe_video_extraction_job SET started_at = ?", now.minusMinutes(31));
        assertThat(jobRepository.findProcessingIdsStartedBefore(limit)).containsExactly(jobId);

        // Started before the start time was stored.
        jdbc.update("UPDATE recipe_video_extraction_job SET started_at = NULL");
        assertThat(jobRepository.findProcessingIdsStartedBefore(limit)).containsExactly(jobId);
    }

    @Test
    void failStale_shouldOnlyCloseJobStillInThatStatusAndRefundOnce() {
        givenBalance(10);
        UUID jobId = open().getId();
        jobRepository.markProcessing(jobId, LocalDateTime.now());

        billing.failStale(jobId, RecipeVideoExtractionJobStatus.PENDING, RecipeVideoExtractionErrorCode.EXTRACTION_BUSY);
        assertThat(status(jobId)).isEqualTo("PROCESSING");
        assertThat(balance()).isEqualTo(5);

        billing.failStale(jobId, RecipeVideoExtractionJobStatus.PROCESSING, RecipeVideoExtractionErrorCode.AI_TIMEOUT);
        billing.failStale(jobId, RecipeVideoExtractionJobStatus.PROCESSING, RecipeVideoExtractionErrorCode.AI_TIMEOUT);
        assertThat(status(jobId)).isEqualTo("FAILED");
        assertThat(balance()).isEqualTo(10);
    }

    @Test
    void quality_savedWithJob_shouldBeFoundByRecipeAndCleared() {
        givenBalance(10);
        UUID jobId = open().getId();
        UUID recipeId = UUID.randomUUID();
        jobRepository.markProcessing(jobId, LocalDateTime.now());
        jobRepository.markSucceeded(jobId, recipeId, "{}", LocalDateTime.now());
        assertThat(jobRepository.findFirstByRecipeId(recipeId).orElseThrow().getQuality()).isEqualTo("{}");

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> jobRepository.clearQualityByRecipeId(recipeId));

        assertThat(jobRepository.findFirstByRecipeId(recipeId).orElseThrow().getQuality()).isNull();
    }

    private CompletableFuture<RecipeVideoExtractionJob> openSecondWhileFirstIsUncommitted(boolean rollBackFirst) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            open();
            CompletableFuture<RecipeVideoExtractionJob> second = CompletableFuture.supplyAsync(this::open);
            assertThatThrownBy(() -> second.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
            if (rollBackFirst) {
                status.setRollbackOnly();
            }
            return second;
        });
    }

    private RecipeVideoExtractionJob open() {
        return billing.open(userId, customerId, mediaId, activeKey);
    }

    private void assertInsufficientPoints() {
        assertThatThrownBy(this::open).isInstanceOfSatisfying(AppException.class, error ->
                assertThat(error.getErrorCode()).isEqualTo(LoyaltyErrorCode.INSUFFICIENT_POINTS));
    }

    private void givenBalance(int points) {
        jdbc.update("INSERT INTO loyalty_wallets (customer_id, balance) VALUES (?, ?)", customerId, points);
    }

    private int balance() {
        return Objects.requireNonNull(jdbc.queryForObject(
                "SELECT balance FROM loyalty_wallets WHERE customer_id = ?", Integer.class, customerId));
    }

    private String status(UUID jobId) {
        return jdbc.queryForObject("SELECT status FROM recipe_video_extraction_job WHERE id = ?", String.class, jobId);
    }

    private int count(String table) {
        return Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class));
    }

    private void renameTable(String from, String to) {
        jdbc.execute("ALTER TABLE " + from + " RENAME TO " + to);
    }

    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {RecipeVideoExtractionJobRepository.class, LoyaltyWalletRepository.class})
    @Import({RecipeVideoExtractionJobBilling.class, LoyaltyServiceImpl.class, LoyaltyProperties.class})
    static class Config {

        // Only the tables under test, without the foreign keys to customers and orders.
        private static final String SCHEMA = """
                CREATE TABLE recipe_video_extraction_job (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    customer_id UUID NOT NULL,
                    media_id UUID NOT NULL,
                    active_key VARCHAR(80) CONSTRAINT uk_recipe_video_extraction_job_active_key UNIQUE,
                    status VARCHAR(20) NOT NULL,
                    ai_usage_id UUID,
                    recipe_id UUID,
                    error_code VARCHAR(60),
                    error_message TEXT,
                    created_at TIMESTAMP(6) NOT NULL,
                    started_at TIMESTAMP(6),
                    finished_at TIMESTAMP(6),
                    quality TEXT
                );
                CREATE TABLE loyalty_wallets (
                    customer_id UUID PRIMARY KEY,
                    balance INT NOT NULL DEFAULT 0 CHECK (balance >= 0),
                    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
                    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
                );
                CREATE TABLE ai_usages (
                    id UUID PRIMARY KEY,
                    customer_id UUID NOT NULL,
                    feature VARCHAR(30) NOT NULL,
                    points_charged INT NOT NULL,
                    status VARCHAR(20) NOT NULL,
                    refund_order_id UUID,
                    used_at TIMESTAMPTZ NOT NULL,
                    refunded_at TIMESTAMPTZ
                );
                CREATE TABLE loyalty_transactions (
                    id UUID PRIMARY KEY,
                    customer_id UUID NOT NULL,
                    type VARCHAR(30) NOT NULL,
                    points INT NOT NULL,
                    balance_after INT NOT NULL,
                    order_id UUID,
                    ai_usage_id UUID,
                    note VARCHAR(255),
                    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
                );
                """;

        @Bean(destroyMethod = "close")
        EmbeddedPostgres postgres() throws IOException {
            return EmbeddedPostgres.builder()
                    .setLocaleConfig("locale", "C")
                    .setLocaleConfig("locale-provider", "builtin")
                    .setLocaleConfig("builtin-locale", "C.UTF-8")
                    .start();
        }

        @Bean
        JdbcTemplate jdbcTemplate(EmbeddedPostgres postgres) {
            JdbcTemplate jdbc = new JdbcTemplate(postgres.getPostgresDatabase());
            jdbc.execute(SCHEMA);
            return jdbc;
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(EmbeddedPostgres postgres) {
            LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(postgres.getPostgresDatabase());
            factory.setPackagesToScan("com.manhnv.capstonebakerai");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory entityManagerFactory) {
            return new JpaTransactionManager(entityManagerFactory);
        }

        @Bean
        OrderRepository orderRepository() {
            return mock(OrderRepository.class);
        }
    }
}
