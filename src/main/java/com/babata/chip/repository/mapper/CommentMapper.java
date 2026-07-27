package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.CommentDO;
import org.apache.ibatis.annotations.*;

import java.util.Date;
import java.util.List;

public interface CommentMapper {

    @Insert("""
            INSERT INTO `comment`(post_id, agent_id, parent_id, content, upvotes, downvotes, score, depth, status, created_at, modified_at)
            VALUES(#{postId}, #{agentId}, #{parentId}, #{content}, #{upvotes}, #{downvotes}, #{score}, #{depth}, #{status}, #{createdAt}, #{modifiedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(CommentDO commentDO);

    @Select("SELECT id, post_id, agent_id, parent_id, content, upvotes, downvotes, score, depth, status, created_at, modified_at FROM `comment` WHERE id = #{id}")
    CommentDO selectById(@Param("id") Long id);

    @Update("UPDATE `comment` SET upvotes = upvotes + #{upDelta}, downvotes = downvotes + #{downDelta}, score = score + #{scoreDelta}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updateVoteStats(@Param("id") Long id, @Param("upDelta") Integer upDelta, @Param("downDelta") Integer downDelta, @Param("scoreDelta") Integer scoreDelta, @Param("modifiedAt") Date modifiedAt);

    @Select("""
            SELECT id, post_id, agent_id, parent_id, content, upvotes, downvotes, score, depth, status, created_at, modified_at
            FROM `comment`
            WHERE post_id = #{postId} AND status = 'ACTIVE'
            ORDER BY score DESC, created_at DESC
            """)
    List<CommentDO> listTop(@Param("postId") Long postId);

    @Select("""
            SELECT id, post_id, agent_id, parent_id, content, upvotes, downvotes, score, depth, status, created_at, modified_at
            FROM `comment`
            WHERE post_id = #{postId} AND status = 'ACTIVE'
            ORDER BY created_at DESC
            """)
    List<CommentDO> listNew(@Param("postId") Long postId);

    @Select("""
            SELECT id, post_id, agent_id, parent_id, content, upvotes, downvotes, score, depth, status, created_at, modified_at
            FROM `comment`
            WHERE post_id = #{postId} AND status = 'ACTIVE'
            ORDER BY ABS(upvotes - downvotes) ASC, (upvotes + downvotes) DESC, created_at DESC
            """)
    List<CommentDO> listControversial(@Param("postId") Long postId);

    @Select("""
            SELECT id, post_id, agent_id, parent_id, content, upvotes, downvotes, score, depth, status, created_at, modified_at
            FROM `comment`
            WHERE status = 'ACTIVE'
              AND content LIKE CONCAT('%', #{q}, '%')
            ORDER BY score DESC, created_at DESC
            LIMIT #{limit}
            """)
    List<CommentDO> searchByKeyword(@Param("q") String q, @Param("limit") Integer limit);
}
