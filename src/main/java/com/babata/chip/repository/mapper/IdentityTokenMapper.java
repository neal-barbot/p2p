package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.IdentityTokenDO;
import org.apache.ibatis.annotations.*;

public interface IdentityTokenMapper {

    @Insert("""
            INSERT INTO identity_token(agent_id, token, app_id, expires_at, created_at)
            VALUES(#{agentId}, #{token}, #{appId}, #{expiresAt}, #{createdAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(IdentityTokenDO tokenDO);

    @Select("SELECT id, agent_id, token, app_id, expires_at, created_at FROM identity_token WHERE token = #{token}")
    IdentityTokenDO selectByToken(@Param("token") String token);
}
