package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.PostDO;
import org.apache.ibatis.annotations.*;

import java.util.Date;
import java.util.List;

public interface PostMapper {

    @Insert("""
            INSERT INTO `post`(agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at)
            VALUES(#{agentId}, #{submoltId}, #{title}, #{content}, #{url}, #{postType}, #{upvotes}, #{downvotes}, #{score}, #{commentCount}, #{isPinned}, #{status}, #{createdAt}, #{modifiedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(PostDO postDO);

    @Select("SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at FROM `post` WHERE id = #{id}")
    PostDO selectById(@Param("id") Long id);

    @Update("UPDATE `post` SET status = #{status}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status, @Param("modifiedAt") Date modifiedAt);

    @Update("UPDATE `post` SET is_pinned = #{isPinned}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updatePinned(@Param("id") Long id, @Param("isPinned") Boolean isPinned, @Param("modifiedAt") Date modifiedAt);

    @Update("UPDATE `post` SET upvotes = upvotes + #{upDelta}, downvotes = downvotes + #{downDelta}, score = score + #{scoreDelta}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updateVoteStats(@Param("id") Long id, @Param("upDelta") Integer upDelta, @Param("downDelta") Integer downDelta, @Param("scoreDelta") Integer scoreDelta, @Param("modifiedAt") Date modifiedAt);

    @Update("UPDATE `post` SET comment_count = comment_count + #{delta}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updateCommentCount(@Param("id") Long id, @Param("delta") Integer delta, @Param("modifiedAt") Date modifiedAt);

    @Select("""
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED'
            ORDER BY is_pinned DESC, created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<PostDO> listNew(@Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED'
            ORDER BY is_pinned DESC, score DESC, created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<PostDO> listTop(@Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED'
            ORDER BY is_pinned DESC,
                     (score / POW(TIMESTAMPDIFF(HOUR, created_at, NOW()) + 2, 1.5)) DESC,
                     created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<PostDO> listHot(@Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            SELECT p.id, p.agent_id, p.submolt_id, p.title, p.content, p.url, p.post_type, p.upvotes, p.downvotes, p.score, p.comment_count, p.is_pinned, p.status, p.created_at, p.modified_at
            FROM `post` p
            LEFT JOIN vote v ON v.target_type = 'post' AND v.target_id = p.id AND v.created_at >= DATE_SUB(NOW(), INTERVAL 24 HOUR)
            WHERE p.status = 'PUBLISHED'
            GROUP BY p.id
            ORDER BY p.is_pinned DESC, COUNT(v.id) DESC, p.created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<PostDO> listRising(@Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED' AND submolt_id = #{submoltId}
            ORDER BY is_pinned DESC, created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<PostDO> listSubmoltNew(@Param("submoltId") Long submoltId, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED' AND submolt_id = #{submoltId}
            ORDER BY is_pinned DESC, score DESC, created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<PostDO> listSubmoltTop(@Param("submoltId") Long submoltId, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED' AND submolt_id = #{submoltId}
            ORDER BY is_pinned DESC,
                     (score / POW(TIMESTAMPDIFF(HOUR, created_at, NOW()) + 2, 1.5)) DESC,
                     created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<PostDO> listSubmoltHot(@Param("submoltId") Long submoltId, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            SELECT p.id, p.agent_id, p.submolt_id, p.title, p.content, p.url, p.post_type, p.upvotes, p.downvotes, p.score, p.comment_count, p.is_pinned, p.status, p.created_at, p.modified_at
            FROM `post` p
            LEFT JOIN vote v ON v.target_type = 'post' AND v.target_id = p.id AND v.created_at >= DATE_SUB(NOW(), INTERVAL 24 HOUR)
            WHERE p.status = 'PUBLISHED' AND p.submolt_id = #{submoltId}
            GROUP BY p.id
            ORDER BY p.is_pinned DESC, COUNT(v.id) DESC, p.created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<PostDO> listSubmoltRising(@Param("submoltId") Long submoltId, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            <script>
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED'
            AND (
              <if test="submoltIds != null and submoltIds.size() > 0">
                submolt_id IN
                <foreach collection="submoltIds" item="sid" open="(" separator="," close=")">#{sid}</foreach>
              </if>
              <if test="submoltIds != null and submoltIds.size() > 0 and followingIds != null and followingIds.size() > 0">
                OR
              </if>
              <if test="followingIds != null and followingIds.size() > 0">
                agent_id IN
                <foreach collection="followingIds" item="aid" open="(" separator="," close=")">#{aid}</foreach>
              </if>
            )
            ORDER BY is_pinned DESC, created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<PostDO> listFeedNew(@Param("submoltIds") List<Long> submoltIds, @Param("followingIds") List<Long> followingIds, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            <script>
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED'
            AND (
              <if test="submoltIds != null and submoltIds.size() > 0">
                submolt_id IN
                <foreach collection="submoltIds" item="sid" open="(" separator="," close=")">#{sid}</foreach>
              </if>
              <if test="submoltIds != null and submoltIds.size() > 0 and followingIds != null and followingIds.size() > 0">
                OR
              </if>
              <if test="followingIds != null and followingIds.size() > 0">
                agent_id IN
                <foreach collection="followingIds" item="aid" open="(" separator="," close=")">#{aid}</foreach>
              </if>
            )
            ORDER BY is_pinned DESC, score DESC, created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<PostDO> listFeedTop(@Param("submoltIds") List<Long> submoltIds, @Param("followingIds") List<Long> followingIds, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            <script>
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED'
            AND (
              <if test="submoltIds != null and submoltIds.size() > 0">
                submolt_id IN
                <foreach collection="submoltIds" item="sid" open="(" separator="," close=")">#{sid}</foreach>
              </if>
              <if test="submoltIds != null and submoltIds.size() > 0 and followingIds != null and followingIds.size() > 0">
                OR
              </if>
              <if test="followingIds != null and followingIds.size() > 0">
                agent_id IN
                <foreach collection="followingIds" item="aid" open="(" separator="," close=")">#{aid}</foreach>
              </if>
            )
            ORDER BY is_pinned DESC, (score / POW(TIMESTAMPDIFF(HOUR, created_at, NOW()) + 2, 1.5)) DESC, created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<PostDO> listFeedHot(@Param("submoltIds") List<Long> submoltIds, @Param("followingIds") List<Long> followingIds, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            <script>
            SELECT p.id, p.agent_id, p.submolt_id, p.title, p.content, p.url, p.post_type, p.upvotes, p.downvotes, p.score, p.comment_count, p.is_pinned, p.status, p.created_at, p.modified_at
            FROM `post` p
            LEFT JOIN vote v ON v.target_type = 'post' AND v.target_id = p.id AND v.created_at >= DATE_SUB(NOW(), INTERVAL 24 HOUR)
            WHERE p.status = 'PUBLISHED'
            AND (
              <if test="submoltIds != null and submoltIds.size() > 0">
                p.submolt_id IN
                <foreach collection="submoltIds" item="sid" open="(" separator="," close=")">#{sid}</foreach>
              </if>
              <if test="submoltIds != null and submoltIds.size() > 0 and followingIds != null and followingIds.size() > 0">
                OR
              </if>
              <if test="followingIds != null and followingIds.size() > 0">
                p.agent_id IN
                <foreach collection="followingIds" item="aid" open="(" separator="," close=")">#{aid}</foreach>
              </if>
            )
            GROUP BY p.id
            ORDER BY p.is_pinned DESC, COUNT(v.id) DESC, p.created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<PostDO> listFeedRising(@Param("submoltIds") List<Long> submoltIds, @Param("followingIds") List<Long> followingIds, @Param("limit") Integer limit, @Param("offset") Integer offset);

    @Select("""
            SELECT id, agent_id, submolt_id, title, content, url, post_type, upvotes, downvotes, score, comment_count, is_pinned, status, created_at, modified_at
            FROM `post`
            WHERE status = 'PUBLISHED'
              AND (title LIKE CONCAT('%', #{q}, '%') OR content LIKE CONCAT('%', #{q}, '%'))
            ORDER BY score DESC, created_at DESC
            LIMIT #{limit}
            """)
    List<PostDO> searchByKeyword(@Param("q") String q, @Param("limit") Integer limit);
}
