package com.babata.chip.repository;

import com.babata.chip.repository.mapper.Pin2PinAgentRequestCustomMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
public class Pin2PinAgentRequestRepository {
    private final Pin2PinAgentRequestCustomMapper mapper;

    public Pin2PinAgentRequestRepository(Pin2PinAgentRequestCustomMapper mapper) {
        this.mapper = mapper;
    }

    public boolean claim(String requestId, String workspaceId, Integer userId, String requestType) {
        try {
            return mapper.insertClaim(requestId, workspaceId, Long.valueOf(userId), requestType) == 1;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    public void complete(String requestId, Integer userId) {
        mapper.updateStatus(requestId, Long.valueOf(userId), "completed", null);
    }

    public void fail(String requestId, Integer userId, String errorCode) {
        mapper.updateStatus(requestId, Long.valueOf(userId), "failed", errorCode);
    }
}
