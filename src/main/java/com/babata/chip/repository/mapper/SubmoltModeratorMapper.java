package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.SubmoltModeratorDO;
import org.apache.ibatis.annotations.*;

public interface SubmoltModeratorMapper {

    @Insert("INSERT IGNORE INTO submolt_moderator(submolt_id, agent_id, role, created_at) VALUES(#{submoltId}, #{agentId}, #{role}, #{createdAt})")
    int insert(SubmoltModeratorDO moderatorDO);

    @Delete("DELETE FROM submolt_moderator WHERE submolt_id = #{submoltId} AND agent_id = #{agentId}")
    int delete(@Param("submoltId") Long submoltId, @Param("agentId") Long agentId);

    @Select("SELECT id, submolt_id, agent_id, role, created_at FROM submolt_moderator WHERE submolt_id = #{submoltId} AND agent_id = #{agentId}")
    SubmoltModeratorDO getBySubmoltAndAgent(@Param("submoltId") Long submoltId, @Param("agentId") Long agentId);
}
