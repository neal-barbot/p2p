package com.babata.chip.repository;

import com.babata.chip.repository.entity.Pin2PinHandoffDO;
import com.babata.chip.repository.mapper.Pin2PinHandoffMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Date;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class Pin2PinHandoffMySqlIntegrationTest {
    private static final String FRESH_CODE_HASH = "a".repeat(64);
    private static final String EXPIRED_CODE_HASH = "b".repeat(64);

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("chip")
            .withUsername("chip")
            .withPassword("chip");

    @Autowired
    private Pin2PinHandoffRepository repository;

    @Autowired
    private Pin2PinHandoffMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM pin2pin_handoff");
    }

    @Test
    void initializesSchemaAndAllowsOnlyOneConcurrentFreshConsumeWhileExpiredCodeRemainsUnused() throws Exception {
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'pin2pin_handoff'
                """, Integer.class)).isEqualTo(1);

        Date now = new Date();
        Pin2PinHandoffDO fresh = handoff(FRESH_CODE_HASH, new Date(now.getTime() + TimeUnit.MINUTES.toMillis(5)));
        Pin2PinHandoffDO expired = handoff(EXPIRED_CODE_HASH, new Date(now.getTime() - TimeUnit.MINUTES.toMillis(5)));
        assertThat(repository.create(fresh).getId()).isNotNull();
        assertThat(repository.create(expired).getId()).isNotNull();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            Future<Pin2PinHandoffDO> first = executor.submit(() -> consumeWhenStarted(ready, start, now));
            Future<Pin2PinHandoffDO> second = executor.submit(() -> consumeWhenStarted(ready, start, now));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Pin2PinHandoffDO> results = Arrays.asList(
                    first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertThat(results).filteredOn(result -> result != null).hasSize(1);
        } finally {
            executor.shutdownNow();
        }

        Pin2PinHandoffDO consumed = mapper.selectByCodeHash(FRESH_CODE_HASH);
        assertThat(consumed.getCodeHash()).isEqualTo(FRESH_CODE_HASH);
        assertThat(consumed.getUserId()).isEqualTo(7);
        assertThat(consumed.getWorkspaceUuid()).isEqualTo("workspace-7");
        assertThat(consumed.getConsumedAt()).isNotNull();
        assertThat(repository.consume(EXPIRED_CODE_HASH, now)).isNull();
        assertThat(mapper.selectByCodeHash(EXPIRED_CODE_HASH).getConsumedAt()).isNull();
    }

    private Pin2PinHandoffDO consumeWhenStarted(CountDownLatch ready, CountDownLatch start, Date now) throws Exception {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Timed out waiting to consume handoff code");
        }
        return repository.consume(FRESH_CODE_HASH, now);
    }

    private Pin2PinHandoffDO handoff(String codeHash, Date expiresAt) {
        Pin2PinHandoffDO handoff = new Pin2PinHandoffDO();
        handoff.setCodeHash(codeHash);
        handoff.setUserId(7);
        handoff.setWorkspaceUuid("workspace-7");
        handoff.setExpiresAt(expiresAt);
        return handoff;
    }
}
