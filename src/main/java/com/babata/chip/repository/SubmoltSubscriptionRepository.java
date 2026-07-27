package com.babata.chip.repository;

import com.babata.chip.repository.entity.SubmoltSubscriptionDO;
import com.babata.chip.repository.mapper.SubmoltSubscriptionMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class SubmoltSubscriptionRepository {

    @Resource
    private SubmoltSubscriptionMapper subscriptionMapper;

    public int addSubscription(SubmoltSubscriptionDO subscriptionDO) {
        return subscriptionMapper.insert(subscriptionDO);
    }

    public int deleteSubscription(Long agentId, Long submoltId) {
        return subscriptionMapper.delete(agentId, submoltId);
    }

    public List<Long> listSubmoltIdsByAgent(Long agentId) {
        return subscriptionMapper.listSubmoltIdsByAgent(agentId);
    }
}
