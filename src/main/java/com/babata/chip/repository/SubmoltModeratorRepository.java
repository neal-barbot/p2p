package com.babata.chip.repository;

import com.babata.chip.repository.entity.SubmoltModeratorDO;
import com.babata.chip.repository.mapper.SubmoltModeratorMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

@Repository
public class SubmoltModeratorRepository {

    @Resource
    private SubmoltModeratorMapper moderatorMapper;

    public int addModerator(SubmoltModeratorDO moderatorDO) {
        return moderatorMapper.insert(moderatorDO);
    }

    public int removeModerator(Long submoltId, Long agentId) {
        return moderatorMapper.delete(submoltId, agentId);
    }

    public SubmoltModeratorDO getBySubmoltAndAgent(Long submoltId, Long agentId) {
        return moderatorMapper.getBySubmoltAndAgent(submoltId, agentId);
    }
}
