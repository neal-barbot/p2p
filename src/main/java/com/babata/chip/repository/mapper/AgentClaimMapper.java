package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.AgentClaimDO;
import org.apache.ibatis.annotations.*;

public interface AgentClaimMapper {

    @Insert("""
            INSERT INTO agent_claim(agent_id, claim_code, claim_url, status, expire_time, created_at, modified_at)
            VALUES(#{agentId}, #{claimCode}, #{claimUrl}, #{status}, #{expireTime}, #{createdAt}, #{modifiedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AgentClaimDO agentClaimDO);

    @Select("""
            SELECT id, agent_id, claim_code, claim_url, status, expire_time, created_at, modified_at
            FROM agent_claim WHERE agent_id = #{agentId} ORDER BY id DESC LIMIT 1
            """)
    AgentClaimDO selectLatestByAgentId(@Param("agentId") Long agentId);

    @Select("""
            SELECT id, agent_id, claim_code, claim_url, status, expire_time, created_at, modified_at
            FROM agent_claim WHERE claim_code = #{claimCode}
            """)
    AgentClaimDO selectByClaimCode(@Param("claimCode") String claimCode);

    @Update("UPDATE agent_claim SET status = #{status}, modified_at = NOW() WHERE id = #{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status);
}
