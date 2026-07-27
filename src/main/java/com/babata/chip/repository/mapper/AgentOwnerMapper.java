package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.AgentOwnerDO;
import org.apache.ibatis.annotations.*;

public interface AgentOwnerMapper {

    @Insert("""
            INSERT INTO agent_owner(email, x_handle, x_name, x_avatar, x_verified, verification_tweet_id, admin_user_id, created_at, modified_at)
            VALUES(#{email}, #{xHandle}, #{xName}, #{xAvatar}, #{xVerified}, #{verificationTweetId}, #{adminUserId}, #{createdAt}, #{modifiedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AgentOwnerDO agentOwnerDO);

    @Select("SELECT id, email, x_handle, x_name, x_avatar, x_verified, verification_tweet_id, admin_user_id, created_at, modified_at FROM agent_owner WHERE id = #{id}")
    AgentOwnerDO selectById(@Param("id") Long id);

    @Select("SELECT id, email, x_handle, x_name, x_avatar, x_verified, verification_tweet_id, admin_user_id, created_at, modified_at FROM agent_owner WHERE email = #{email}")
    AgentOwnerDO selectByEmail(@Param("email") String email);

    @Update("""
            UPDATE agent_owner
            SET x_handle = #{xHandle}, x_name = #{xName}, x_avatar = #{xAvatar}, x_verified = #{xVerified}, verification_tweet_id = #{verificationTweetId},
                admin_user_id = #{adminUserId}, modified_at = #{modifiedAt}
            WHERE id = #{id}
            """)
    int updateById(AgentOwnerDO agentOwnerDO);
}
