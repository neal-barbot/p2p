package com.babata.chip.service;

import com.babata.chip.common.request.DeveloperAppCreateRequest;
import com.babata.chip.common.request.SendMessageRequest;

import java.util.List;
import java.util.Map;

public interface AdvancedService {

    List<Map<String, Object>> semanticSearch(String q, String type, Integer limit);

    Map<String, Object> sendMessage(Long senderId, SendMessageRequest request);

    List<Map<String, Object>> listMessages(Long agentId, Integer page, Integer pageSize);

    List<Map<String, Object>> listConversation(Long me, String otherAgentName, Integer page, Integer pageSize);

    Map<String, Object> createDeveloperApp(Long ownerId, DeveloperAppCreateRequest request);

    List<Map<String, Object>> listDeveloperApps(Long ownerId);

    Map<String, Object> createIdentityToken(Long agentId, String appKey);

    Map<String, Object> verifyIdentityToken(String token);
}
