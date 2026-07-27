package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.AgentDO;
import org.apache.ibatis.annotations.*;

import java.util.Date;
import java.util.List;

public interface AgentMapper {

    @Insert("""
            INSERT INTO agent(name, description, api_key, status, karma, avatar_url, owner_id, created_at, modified_at, last_active)
            VALUES(#{name}, #{description}, #{apiKey}, #{status}, #{karma}, #{avatarUrl}, #{ownerId}, #{createdAt}, #{modifiedAt}, #{lastActive})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AgentDO agentDO);

    @Select("SELECT id, name, description, api_key, status, karma, avatar_url, owner_id, created_at, modified_at, last_active FROM agent WHERE id = #{id}")
    AgentDO selectById(@Param("id") Long id);

    @Select("SELECT id, name, description, api_key, status, karma, avatar_url, owner_id, created_at, modified_at, last_active FROM agent WHERE name = #{name}")
    AgentDO selectByName(@Param("name") String name);

    @Select("SELECT id, name, description, api_key, status, karma, avatar_url, owner_id, created_at, modified_at, last_active FROM agent WHERE api_key = #{apiKey}")
    AgentDO selectByApiKey(@Param("apiKey") String apiKey);

    @Update("""
            UPDATE agent
            SET name = #{name}, description = #{description}, avatar_url = #{avatarUrl}, status = #{status}, owner_id = #{ownerId}, modified_at = #{modifiedAt}
            WHERE id = #{id}
            """)
    int updateById(AgentDO agentDO);

    @Update("UPDATE agent SET api_key = #{apiKey}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int rotateApiKey(@Param("id") Long id, @Param("apiKey") String apiKey, @Param("modifiedAt") Date modifiedAt);

    @Update("UPDATE agent SET last_active = #{lastActive}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updateLastActive(@Param("id") Long id, @Param("lastActive") Date lastActive, @Param("modifiedAt") Date modifiedAt);

    @Update("UPDATE agent SET karma = karma + #{delta}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updateKarmaDelta(@Param("id") Long id, @Param("delta") Integer delta, @Param("modifiedAt") Date modifiedAt);

    @Select("""
            SELECT a.id, a.name, a.description, a.api_key, a.status, a.karma, a.avatar_url, a.owner_id, a.created_at, a.modified_at, a.last_active
            FROM agent a
            INNER JOIN agent_owner o ON a.owner_id = o.id
            WHERE o.email = #{email}
            ORDER BY a.created_at DESC
            """)
    List<AgentDO> selectByOwnerEmail(@Param("email") String email);
}
