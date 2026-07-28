package com.babata.chip.service;

import com.babata.chip.config.Pin2PinHandoffProperties;
import com.babata.chip.repository.Pin2PinHandoffRepository;
import com.babata.chip.repository.entity.Pin2PinHandoffDO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Date;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class Pin2PinHandoffService {
    private static final Pattern HANDOFF_CODE = Pattern.compile("[0-9a-fA-F]{64}");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long MAX_TTL_SECONDS = 300;

    private final Pin2PinHandoffRepository repository;
    private final Pin2PinHandoffProperties properties;
    private final Clock clock;

    @Autowired
    public Pin2PinHandoffService(Pin2PinHandoffRepository repository, Pin2PinHandoffProperties properties) {
        this(repository, properties, Clock.systemUTC());
    }

    Pin2PinHandoffService(Pin2PinHandoffRepository repository, Pin2PinHandoffProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    public String issue(Integer userId, String workspaceUuid) {
        requireRole(Pin2PinHandoffProperties.Role.ISSUER);
        validatedAgentBaseUri();
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("Pin2Pin handoff user id must be a positive integer");
        }
        long ttlSeconds = properties.getTtlSeconds();
        if (ttlSeconds <= 0) {
            throw new IllegalStateException("Pin2Pin handoff TTL must be greater than zero seconds");
        }
        if (ttlSeconds > MAX_TTL_SECONDS) {
            throw new IllegalStateException("Pin2Pin handoff TTL must not exceed " + MAX_TTL_SECONDS + " seconds");
        }

        String code = newCode();
        Date now = new Date(clock.millis());
        Pin2PinHandoffDO record = new Pin2PinHandoffDO();
        record.setCodeHash(sha256(code));
        record.setUserId(userId);
        record.setWorkspaceUuid(workspaceUuid);
        record.setCreatedAt(now);
        record.setExpiresAt(new Date(expiryMillis(now, ttlSeconds)));
        repository.create(record);
        return code;
    }

    public Optional<Pin2PinHandoffDO> consume(String code) {
        requireRole(Pin2PinHandoffProperties.Role.CONSUMER);
        validateCode(code);
        return Optional.ofNullable(repository.consume(sha256(code), new Date()));
    }

    public String agentHandoffUrl(String code) {
        requireRole(Pin2PinHandoffProperties.Role.ISSUER);
        validateCode(code);
        URI baseUri = validatedAgentBaseUri();
        return baseUri.getScheme() + "://" + baseUri.getAuthority()
                + "/auth/pin2pin/handoff?code=" + URLEncoder.encode(code, StandardCharsets.UTF_8);
    }

    private void requireRole(Pin2PinHandoffProperties.Role expectedRole) {
        if (properties.getRole() != expectedRole) {
            throw new IllegalStateException("Pin2Pin handoff role must be " + expectedRole.name().toLowerCase());
        }
    }

    private URI validatedAgentBaseUri() {
        String configuredUrl = properties.getAgentBaseUrl();
        if (configuredUrl == null || configuredUrl.isBlank()) {
            throw new IllegalStateException("Pin2Pin handoff agent base URL must be an HTTPS origin");
        }
        try {
            URI uri = new URI(configuredUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || (uri.getPath() != null && !uri.getPath().isEmpty() && !"/".equals(uri.getPath()))
                    || uri.getQuery() != null
                    || uri.getFragment() != null
                    || uri.getUserInfo() != null) {
                throw invalidBaseUrl();
            }
            return uri;
        } catch (URISyntaxException exception) {
            throw invalidBaseUrl();
        }
    }

    private IllegalStateException invalidBaseUrl() {
        return new IllegalStateException("Pin2Pin handoff agent base URL must be an HTTPS origin without path, query, fragment, or user info");
    }

    private long expiryMillis(Date issuedAt, long ttlSeconds) {
        try {
            return Math.addExact(issuedAt.getTime(), Math.multiplyExact(ttlSeconds, 1_000L));
        } catch (ArithmeticException exception) {
            throw new IllegalStateException("Pin2Pin handoff TTL produces an expiry outside the supported date range", exception);
        }
    }

    private void validateCode(String code) {
        if (code == null || !HANDOFF_CODE.matcher(code).matches()) {
            throw new IllegalArgumentException("Pin2Pin handoff code must be exactly 64 hexadecimal characters");
        }
    }

    private String newCode() {
        byte[] randomBytes = new byte[32];
        RANDOM.nextBytes(randomBytes);
        return toHex(randomBytes);
    }

    private String sha256(String value) {
        try {
            return toHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private String toHex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value >>> 4) & 0xf, 16));
            result.append(Character.forDigit(value & 0xf, 16));
        }
        return result.toString();
    }
}
