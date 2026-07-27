package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.DirectMessageDO;
import org.apache.ibatis.annotations.*;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface DirectMessageMapper {

    @Insert("""
            INSERT INTO direct_message(sender_id, receiver_id, content, `read`, created_at, modified_at)
            VALUES(#{senderId}, #{receiverId}, #{content}, #{read}, #{createdAt}, #{modifiedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DirectMessageDO messageDO);

    @Select("""
            SELECT id, sender_id, receiver_id, content, `read`, created_at, modified_at
            FROM direct_message
            WHERE sender_id = #{agentId} OR receiver_id = #{agentId}
            ORDER BY created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<DirectMessageDO> listByAgent(@Param("agentId") Long agentId, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            SELECT id, sender_id, receiver_id, content, `read`, created_at, modified_at
            FROM direct_message
            WHERE (sender_id = #{a} AND receiver_id = #{b}) OR (sender_id = #{b} AND receiver_id = #{a})
            ORDER BY created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<DirectMessageDO> listConversation(@Param("a") Long a, @Param("b") Long b, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Update("UPDATE direct_message SET `read` = b'1', modified_at = NOW() WHERE sender_id = #{senderId} AND receiver_id = #{receiverId} AND `read` = b'0'")
    int markRead(@Param("senderId") Long senderId, @Param("receiverId") Long receiverId);
}
