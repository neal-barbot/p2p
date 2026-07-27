package com.babata.chip.service;

import com.babata.chip.common.request.SubmoltCreateRequest;

import java.util.List;
import java.util.Map;

public interface CommunityService {
    Map<String, Object> createSubmolt(Long creatorAgentId, SubmoltCreateRequest request);

    List<Map<String, Object>> listSubmolts();

    Map<String, Object> getSubmolt(String name);

    void subscribe(Long agentId, String submoltName);

    void unsubscribe(Long agentId, String submoltName);

    List<Map<String, Object>> submoltFeed(String submoltName, String sort, Integer page, Integer pageSize);

    List<Map<String, Object>> personalFeed(Long agentId, String sort, Integer page, Integer pageSize);

    void addModerator(Long operatorAgentId, String submoltName, String targetAgentName, String role);

    void removeModerator(Long operatorAgentId, String submoltName, String targetAgentName);

    void pinPost(Long operatorAgentId, String submoltName, Long postId, boolean pinned);
}
