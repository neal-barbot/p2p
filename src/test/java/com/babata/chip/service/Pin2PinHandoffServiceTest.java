package com.babata.chip.service;

import com.babata.chip.config.Pin2PinHandoffProperties;
import com.babata.chip.repository.Pin2PinHandoffRepository;
import com.babata.chip.repository.entity.Pin2PinHandoffDO;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Pin2PinHandoffServiceTest {
    private final ApplicationContextRunner propertiesContext = new ApplicationContextRunner()
            .withUserConfiguration(HandoffPropertiesConfiguration.class);

    @Test
    void handoffPropertiesBindDefaultsAndEachExplicitRole() {
        propertiesContext.run(context -> {
            Pin2PinHandoffProperties properties = context.getBean(Pin2PinHandoffProperties.class);
            assertThat(properties.getRole()).isEqualTo(Pin2PinHandoffProperties.Role.DISABLED);
            assertThat(properties.getAgentBaseUrl()).isEmpty();
            assertThat(properties.getTtlSeconds()).isEqualTo(90);
        });

        for (Pin2PinHandoffProperties.Role role : Pin2PinHandoffProperties.Role.values()) {
            propertiesContext.withPropertyValues("pin2pin.handoff.role=" + role.name().toLowerCase())
                    .run(context -> assertThat(context.getBean(Pin2PinHandoffProperties.class).getRole()).isEqualTo(role));
        }
    }

    @Test
    void applicationYamlBindsAgentBaseUrlFromDocumentedEnvironmentVariable() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(HandoffPropertiesConfiguration.class)
                .withPropertyValues("PIN2PIN_AGENT_BASE_URL=https://agent.example.com")
                .run(context -> assertThat(context.getBean(Pin2PinHandoffProperties.class).getAgentBaseUrl())
                        .isEqualTo("https://agent.example.com"));
    }

    @Test
    void issueStoresOnlyHashAndExpiryWithinConfiguredTtl() {
        Pin2PinHandoffRepository repository = mock(Pin2PinHandoffRepository.class);
        Pin2PinHandoffProperties properties = issuerProperties();
        properties.setTtlSeconds(90);
        Pin2PinHandoffService service = new Pin2PinHandoffService(repository, properties);
        Date beforeIssue = new Date();

        String code = service.issue(42, "workspace-uuid");
        Date afterIssue = new Date();

        assertThat(code).matches("[0-9a-f]{64}");
        org.mockito.ArgumentCaptor<Pin2PinHandoffDO> record = org.mockito.ArgumentCaptor.forClass(Pin2PinHandoffDO.class);
        verify(repository).create(record.capture());
        assertThat(record.getValue().getCodeHash())
                .isEqualTo(sha256(code))
                .isNotEqualTo(code)
                .matches("[0-9a-f]{64}");
        assertThat(record.getValue().getUserId()).isEqualTo(42);
        assertThat(record.getValue().getWorkspaceUuid()).isEqualTo("workspace-uuid");
        assertThat(record.getValue().getExpiresAt()).isBetween(
                new Date(beforeIssue.getTime() + 89_000), new Date(afterIssue.getTime() + 91_000));
    }

    @Test
    void consumeClaimsAValidCodeOnlyOnce() {
        Pin2PinHandoffRepository repository = mock(Pin2PinHandoffRepository.class);
        Pin2PinHandoffProperties properties = consumerProperties();
        Pin2PinHandoffDO handoff = new Pin2PinHandoffDO();
        when(repository.consume(any(), any())).thenReturn(handoff).thenReturn(null);
        Pin2PinHandoffService service = new Pin2PinHandoffService(repository, properties);
        String code = "a".repeat(64);

        assertThat(service.consume(code)).containsSame(handoff);
        assertThat(service.consume(code)).isEmpty();
        verify(repository, org.mockito.Mockito.times(2)).consume(any(), any());
    }

    @Test
    void disabledRoleRejectsAllOperations() {
        Pin2PinHandoffRepository repository = mock(Pin2PinHandoffRepository.class);
        Pin2PinHandoffService service = new Pin2PinHandoffService(repository, new Pin2PinHandoffProperties());

        assertThatIllegalStateException().isThrownBy(() -> service.issue(1, "workspace"));
        assertThatIllegalStateException().isThrownBy(() -> service.consume("a".repeat(64)));
        assertThatIllegalStateException().isThrownBy(() -> service.agentHandoffUrl("a".repeat(64)));
        verify(repository, never()).create(any());
        verify(repository, never()).consume(any(), any());
    }

    @Test
    void consumerCannotIssueAndIssuerCannotConsume() {
        Pin2PinHandoffRepository repository = mock(Pin2PinHandoffRepository.class);

        assertThatIllegalStateException().isThrownBy(
                () -> new Pin2PinHandoffService(repository, consumerProperties()).issue(1, "workspace"));
        assertThatIllegalStateException().isThrownBy(
                () -> new Pin2PinHandoffService(repository, issuerProperties()).consume("a".repeat(64)));
        assertThatIllegalStateException().isThrownBy(
                () -> new Pin2PinHandoffService(repository, consumerProperties()).agentHandoffUrl("a".repeat(64)));
    }

    @Test
    void malformedCodeIsRejectedBeforeRepositoryAccess() {
        Pin2PinHandoffRepository repository = mock(Pin2PinHandoffRepository.class);
        Pin2PinHandoffService service = new Pin2PinHandoffService(repository, consumerProperties());

        assertThatIllegalArgumentException().isThrownBy(() -> service.consume("not-a-code"));
        assertThatIllegalArgumentException().isThrownBy(() -> service.consume("A".repeat(63) + "g"));
        verify(repository, never()).consume(any(), any());
    }

    @Test
    void agentHandoffUrlAcceptsValidBaseUrl() {
        Pin2PinHandoffProperties properties = issuerProperties();
        properties.setAgentBaseUrl("https://agent.example.com/");
        Pin2PinHandoffService service = new Pin2PinHandoffService(mock(Pin2PinHandoffRepository.class), properties);
        String code = "a".repeat(64);

        assertThat(service.agentHandoffUrl(code))
                .isEqualTo("https://agent.example.com/auth/pin2pin/handoff?code=" + code);
    }

    @Test
    void agentHandoffUrlRejectsInvalidBaseUrlVariants() {
        String[] invalidBaseUrls = {
                "",
                "http://agent.example.com",
                "https:///auth",
                "https://agent.example.com/other",
                "https://agent.example.com?x=1",
                "https://agent.example.com#fragment",
                "https://user@agent.example.com"
        };

        for (String invalidBaseUrl : invalidBaseUrls) {
            Pin2PinHandoffProperties properties = issuerProperties();
            properties.setAgentBaseUrl(invalidBaseUrl);
            Pin2PinHandoffService service = new Pin2PinHandoffService(mock(Pin2PinHandoffRepository.class), properties);

            assertThatIllegalStateException().isThrownBy(() -> service.agentHandoffUrl("a".repeat(64)));
        }
    }

    @Test
    void issueRejectsNonPositiveTtlAndInvalidUserId() {
        Pin2PinHandoffProperties properties = issuerProperties();
        properties.setTtlSeconds(0);
        Pin2PinHandoffService service = new Pin2PinHandoffService(mock(Pin2PinHandoffRepository.class), properties);

        assertThatIllegalStateException().isThrownBy(() -> service.issue(1, "workspace"));
        properties.setTtlSeconds(90);
        assertThatIllegalArgumentException().isThrownBy(() -> service.issue(0, "workspace"));
        properties.setTtlSeconds(-1);
        assertThatIllegalStateException().isThrownBy(() -> service.issue(1, "workspace"));
    }

    @Test
    void issueRejectsMissingOrInvalidAgentBaseUrlBeforeCreatingHandoff() {
        for (String agentBaseUrl : new String[]{"", "http://agent.example.com"}) {
            Pin2PinHandoffRepository repository = mock(Pin2PinHandoffRepository.class);
            Pin2PinHandoffProperties properties = issuerProperties();
            properties.setAgentBaseUrl(agentBaseUrl);
            Pin2PinHandoffService service = new Pin2PinHandoffService(repository, properties);

            assertThatIllegalStateException().isThrownBy(() -> service.issue(1, "workspace"));
            verify(repository, never()).create(any());
        }
    }

    @Test
    void issueRejectsTtlAboveSafeMaximumBeforeCreatingHandoff() {
        Pin2PinHandoffRepository repository = mock(Pin2PinHandoffRepository.class);
        Pin2PinHandoffProperties properties = issuerProperties();
        properties.setTtlSeconds(Long.MAX_VALUE);
        Pin2PinHandoffService service = new Pin2PinHandoffService(repository, properties);

        assertThatIllegalStateException().isThrownBy(() -> service.issue(1, "workspace"));
        verify(repository, never()).create(any());
    }

    @Test
    void issueConvertsExpiryArithmeticOverflowToClearConfigurationError() {
        Pin2PinHandoffRepository repository = mock(Pin2PinHandoffRepository.class);
        Pin2PinHandoffProperties properties = issuerProperties();
        properties.setTtlSeconds(1);
        Pin2PinHandoffService service = new Pin2PinHandoffService(repository, properties,
                Clock.fixed(Instant.ofEpochMilli(Long.MAX_VALUE - 500), ZoneOffset.UTC));

        assertThatIllegalStateException().isThrownBy(() -> service.issue(1, "workspace"))
                .withMessageContaining("expiry outside the supported date range");
        verify(repository, never()).create(any());
    }

    private Pin2PinHandoffProperties issuerProperties() {
        Pin2PinHandoffProperties properties = new Pin2PinHandoffProperties();
        properties.setRole(Pin2PinHandoffProperties.Role.ISSUER);
        properties.setAgentBaseUrl("https://agent.example.com");
        return properties;
    }

    private Pin2PinHandoffProperties consumerProperties() {
        Pin2PinHandoffProperties properties = new Pin2PinHandoffProperties();
        properties.setRole(Pin2PinHandoffProperties.Role.CONSUMER);
        return properties;
    }

    private String sha256(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte valueByte : hash) {
                hex.append(Character.forDigit((valueByte >>> 4) & 0xf, 16));
                hex.append(Character.forDigit(valueByte & 0xf, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new AssertionError(exception);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(Pin2PinHandoffProperties.class)
    static class HandoffPropertiesConfiguration {
    }
}
