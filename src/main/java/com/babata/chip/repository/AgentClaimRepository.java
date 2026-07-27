package com.babata.chip.repository;

import com.babata.chip.repository.entity.AgentClaimDO;
import com.babata.chip.repository.mapper.AgentClaimMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

@Repository
public class AgentClaimRepository {

    @Resource
    private AgentClaimMapper agentClaimMapper;

    public void addClaim(AgentClaimDO claimDO) {
        agentClaimMapper.insert(claimDO);
    }

    public AgentClaimDO getLatestByAgentId(Long agentId) {
        return agentClaimMapper.selectLatestByAgentId(agentId);
    }

    public AgentClaimDO getByClaimCode(String claimCode) {
        return agentClaimMapper.selectByClaimCode(claimCode);
    }

    public int updateStatus(Long id, String status) {
        return agentClaimMapper.updateStatus(id, status);
    }
}
