package com.soham.expensetracker.it;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base class for real-PostgreSQL integration tests executed by Maven Failsafe
 * (*IT). Uses Testcontainers {@code postgres:18-alpine} by default (CI and local
 * Docker); allows explicit {@code -Dtest.db.url=...} override when running
 * against an isolated local scratch database without Docker Desktop running.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class AbstractPostgresIT {

    private static final String EXTERNAL_URL = System.getProperty("test.db.url");
    private static volatile PostgreSQLContainer postgres;

    private static PostgreSQLContainer ensureContainer() {
        if (postgres == null) {
            synchronized (AbstractPostgresIT.class) {
                if (postgres == null) {
                    PostgreSQLContainer container = new PostgreSQLContainer("postgres:18-alpine")
                            .withDatabaseName("expense_tracker_it")
                            .withUsername("postgres")
                            .withPassword("postgres");
                    container.start();
                    postgres = container;
                }
            }
        }
        return postgres;
    }

    @DynamicPropertySource
    static void registerDatasource(DynamicPropertyRegistry registry) {
        if (EXTERNAL_URL != null && !EXTERNAL_URL.isBlank()) {
            registry.add("spring.datasource.url", () -> EXTERNAL_URL);
            registry.add("spring.datasource.username",
                    () -> System.getProperty("test.db.user", "postgres"));
            registry.add("spring.datasource.password",
                    () -> System.getProperty("test.db.password", "postgres"));
            return;
        }
        PostgreSQLContainer container = ensureContainer();
        registry.add("spring.datasource.url", container::getJdbcUrl);
        registry.add("spring.datasource.username", container::getUsername);
        registry.add("spring.datasource.password", container::getPassword);
    }
}
