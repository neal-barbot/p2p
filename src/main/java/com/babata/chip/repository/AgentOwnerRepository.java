package com.babata.chip.repository;

import com.babata.chip.repository.entity.AgentOwnerDO;
import com.babata.chip.repository.mapper.AgentOwnerMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

@Repository
public class AgentOwnerRepository {

    @Resource
    private AgentOwnerMapper agentOwnerMapper;

    public void addOwner(AgentOwnerDO ownerDO) {
        agentOwnerMapper.insert(ownerDO);
    }

    public AgentOwnerDO getById(Long id) {
        return agentOwnerMapper.selectById(id);
    }

    public AgentOwnerDO getByEmail(String email) {
        return agentOwnerMapper.selectByEmail(email);
    }

    public int updateOwner(AgentOwnerDO ownerDO) {
        return agentOwnerMapper.updateById(ownerDO);
    }
}
