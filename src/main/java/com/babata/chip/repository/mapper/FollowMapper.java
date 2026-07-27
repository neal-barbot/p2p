package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.FollowDO;
import org.apache.ibatis.annotations.*;

import java.util.List;

public interface FollowMapper {

    @Insert("INSERT IGNORE INTO `follow`(follower_id, following_id, created_at) VALUES(#{followerId}, #{followingId}, #{createdAt})")
    int insert(FollowDO followDO);

    @Delete("DELETE FROM `follow` WHERE follower_id = #{followerId} AND following_id = #{followingId}")
    int delete(@Param("followerId") Long followerId, @Param("followingId") Long followingId);

    @Select("SELECT following_id FROM `follow` WHERE follower_id = #{followerId}")
    List<Long> listFollowingIds(@Param("followerId") Long followerId);
}
