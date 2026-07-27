package com.babata.chip.repository;

import com.babata.chip.repository.entity.AgentDO;
import com.babata.chip.repository.mapper.AgentMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public class AgentRepository {

    @Resource
    private AgentMapper agentMapper;

    public void addAgent(AgentDO agentDO) {
        agentMapper.insert(agentDO);
    }

    public AgentDO getById(Long id) {
        return agentMapper.selectById(id);
    }

    public AgentDO getByName(String name) {
        return agentMapper.selectByName(name);
    }

    public AgentDO getByApiKey(String apiKey) {
        return agentMapper.selectByApiKey(apiKey);
    }

    public int updateAgent(AgentDO agentDO) {
        return agentMapper.updateById(agentDO);
    }

    public int rotateApiKey(Long id, String apiKey, Date now) {
        return agentMapper.rotateApiKey(id, apiKey, now);
    }

    public int touchLastActive(Long id, Date now) {
        return agentMapper.updateLastActive(id, now, now);
    }

    public List<AgentDO> getByOwnerEmail(String email) {
        return agentMapper.selectByOwnerEmail(email);
    }

    public int updateKarmaDelta(Long id, Integer delta, Date now) {
        return agentMapper.updateKarmaDelta(id, delta, now);
    }
}
