package com.babata.chip.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "pin2pin.handoff")
public class Pin2PinHandoffProperties {
    private Role role = Role.DISABLED;
    private String agentBaseUrl = "";
    private long ttlSeconds = 90;

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public String getAgentBaseUrl() {
        return agentBaseUrl;
    }

    public void setAgentBaseUrl(String agentBaseUrl) {
        this.agentBaseUrl = agentBaseUrl;
    }

    public long getTtlSeconds() {
        return ttlSeconds;
    }

    public void setTtlSeconds(long ttlSeconds) {
        this.ttlSeconds = ttlSeconds;
    }

    public enum Role {
        DISABLED,
        ISSUER,
        CONSUMER
    }
}
