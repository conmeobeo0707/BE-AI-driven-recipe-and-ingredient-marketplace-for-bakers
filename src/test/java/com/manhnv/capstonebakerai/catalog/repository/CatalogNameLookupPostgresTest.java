package com.manhnv.capstonebakerai.catalog.repository;

import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the catalog name lookups on a real PostgreSQL. The entities have a @Formula field (nameSortKey), which a
 * native SELECT * does not return; mocked repositories cannot catch that.
 * The database is started by the test, so application.properties and the shared database are not used.
 */
@SpringJUnitConfig(CatalogNameLookupPostgresTest.Config.class)
@Transactional
class CatalogNameLookupPostgresTest {

    @Autowired
    private IngredientRepository ingredientRepository;
    @Autowired
    private ToolRepository toolRepository;
    @Autowired
    private MeasurementUnitRepository unitRepository;

    @Test
    void findsInsertedAiIngredientIgnoringCaseAndOuterSpaces() {
        assertThat(ingredientRepository.insertAiGeneratedIfAbsent("Đường Nâu")).isEqualTo(1);

        Ingredient found = ingredientRepository.findByNormalizedName("  đường nâu ").orElseThrow();

        assertThat(found.getName()).isEqualTo("Đường Nâu");
        assertThat(found.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
        assertThat(found.getNameSortKey()).isEqualTo("Đường Nâu");
        assertThat(ingredientRepository.findByNormalizedName("duong nau")).isEmpty();
    }

    @Test
    void findsInsertedAiToolIgnoringCaseAndOuterSpaces() {
        assertThat(toolRepository.insertAiGeneratedIfAbsent("Phới Lồng")).isEqualTo(1);

        Tool found = toolRepository.findByNormalizedName("  phới lồng ").orElseThrow();

        assertThat(found.getName()).isEqualTo("Phới Lồng");
        assertThat(found.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
        assertThat(found.getNameSortKey()).isEqualTo("Phới Lồng");
        assertThat(toolRepository.findByNormalizedName("phoi long")).isEmpty();
    }

    @Test
    void findsInsertedAiUnitIgnoringCaseAndOuterSpaces() {
        assertThat(unitRepository.insertAiGeneratedIfAbsent("Muỗng Canh")).isEqualTo(1);

        MeasurementUnit found = unitRepository.findByNormalizedName("  muỗng canh ").orElseThrow();

        assertThat(found.getName()).isEqualTo("Muỗng Canh");
        assertThat(found.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
        assertThat(found.getNameSortKey()).isEqualTo("Muỗng Canh");
        assertThat(unitRepository.findByNormalizedName("muong canh")).isEmpty();
    }

    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = IngredientRepository.class)
    static class Config {

        // Only the tables under test, with the unique name indexes of migrations V60 and V64.
        private static final String SCHEMA = """
                CREATE TABLE ingredients (
                    id UUID PRIMARY KEY,
                    name VARCHAR(255) NOT NULL,
                    status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED',
                    vegetarian_status VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN'
                );
                CREATE UNIQUE INDEX uk_ingredients_name_ci ON ingredients (lower(btrim(name)));
                CREATE TABLE tools (
                    id UUID PRIMARY KEY,
                    name VARCHAR(255) NOT NULL,
                    status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED'
                );
                CREATE UNIQUE INDEX uk_tools_name_ci ON tools (lower(btrim(name)));
                CREATE TABLE measurement_units (
                    id UUID PRIMARY KEY,
                    name VARCHAR(50) NOT NULL,
                    status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED',
                    created_at TIMESTAMP(6) WITH TIME ZONE DEFAULT now()
                );
                CREATE UNIQUE INDEX uk_measurement_units_name_ci ON measurement_units (lower(btrim(name)));
                """;

        // C.UTF-8 like the shared database, from PostgreSQL itself so that Windows and Linux behave the same.
        @Bean(destroyMethod = "close")
        EmbeddedPostgres postgres() throws IOException, SQLException {
            EmbeddedPostgres postgres = EmbeddedPostgres.builder()
                    .setLocaleConfig("locale", "C")
                    .setLocaleConfig("locale-provider", "builtin")
                    .setLocaleConfig("builtin-locale", "C.UTF-8")
                    .start();
            try (Connection connection = postgres.getPostgresDatabase().getConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute(SCHEMA);
            }
            return postgres;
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
    }
}
