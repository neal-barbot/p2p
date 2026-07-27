package com.babata.chip.repository;

import com.babata.chip.repository.entity.VoteDO;
import com.babata.chip.repository.mapper.VoteMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.Date;

@Repository
public class VoteRepository {

    @Resource
    private VoteMapper voteMapper;

    public void addVote(VoteDO voteDO) {
        voteMapper.insert(voteDO);
    }

    public VoteDO getByAgentAndTarget(Long agentId, Long targetId, String targetType) {
        return voteMapper.selectByAgentAndTarget(agentId, targetId, targetType);
    }

    public int updateVoteType(Long id, String voteType, Date now) {
        return voteMapper.updateVoteType(id, voteType, now);
    }
}
