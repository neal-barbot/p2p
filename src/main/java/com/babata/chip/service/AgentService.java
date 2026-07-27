package com.babata.chip.service;

import com.babata.chip.repository.entity.AgentDO;

import java.util.List;
import java.util.Map;

public interface AgentService {
    Map<String, Object> register(String name, String description, String baseUrl);

    AgentDO authenticate(String apiKey);

    Map<String, Object> me(AgentDO agentDO);

    boolean updateProfile(Long agentId, String name, String description);

    boolean updateAvatar(Long agentId, String avatarUrl);

    Map<String, Object> status(Long agentId);

    Map<String, Object> rotateApiKey(Long agentId);

    void sendClaimEmailCode(String claimCode, String email);

    boolean confirmOwnerClaim(String claimCode, String email, String verificationCode,
                              String xHandle, String xName, String xAvatar,
                              Boolean xVerified, String verificationTweetId, Integer adminUserId);

    List<Map<String, Object>> ownerAgents(String ownerEmail);
}
