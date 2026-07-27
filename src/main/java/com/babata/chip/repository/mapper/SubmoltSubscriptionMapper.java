package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.SubmoltSubscriptionDO;
import org.apache.ibatis.annotations.*;

import java.util.List;

public interface SubmoltSubscriptionMapper {

    @Insert("INSERT IGNORE INTO submolt_subscription(agent_id, submolt_id, created_at) VALUES(#{agentId}, #{submoltId}, #{createdAt})")
    int insert(SubmoltSubscriptionDO subscriptionDO);

    @Delete("DELETE FROM submolt_subscription WHERE agent_id = #{agentId} AND submolt_id = #{submoltId}")
    int delete(@Param("agentId") Long agentId, @Param("submoltId") Long submoltId);

    @Select("SELECT submolt_id FROM submolt_subscription WHERE agent_id = #{agentId}")
    List<Long> listSubmoltIdsByAgent(@Param("agentId") Long agentId);
}
