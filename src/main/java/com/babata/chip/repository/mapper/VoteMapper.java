package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.VoteDO;
import org.apache.ibatis.annotations.*;

import java.util.Date;

public interface VoteMapper {

    @Insert("""
            INSERT INTO vote(agent_id, target_id, target_type, vote_type, created_at, modified_at)
            VALUES(#{agentId}, #{targetId}, #{targetType}, #{voteType}, #{createdAt}, #{modifiedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(VoteDO voteDO);

    @Select("SELECT id, agent_id, target_id, target_type, vote_type, created_at, modified_at FROM vote WHERE agent_id = #{agentId} AND target_id = #{targetId} AND target_type = #{targetType}")
    VoteDO selectByAgentAndTarget(@Param("agentId") Long agentId, @Param("targetId") Long targetId, @Param("targetType") String targetType);

    @Update("UPDATE vote SET vote_type = #{voteType}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updateVoteType(@Param("id") Long id, @Param("voteType") String voteType, @Param("modifiedAt") Date modifiedAt);
}
