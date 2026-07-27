package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.SubmoltDO;
import org.apache.ibatis.annotations.*;

import java.util.Date;
import java.util.List;

public interface SubmoltMapper {

    @Insert("""
            INSERT INTO submolt(name, display_name, description, creator_id, subscriber_count, post_count, avatar_url, banner_url, banner_color, theme_color, created_at, modified_at)
            VALUES(#{name}, #{displayName}, #{description}, #{creatorId}, #{subscriberCount}, #{postCount}, #{avatarUrl}, #{bannerUrl}, #{bannerColor}, #{themeColor}, #{createdAt}, #{modifiedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(SubmoltDO submoltDO);

    @Select("SELECT id, name, display_name, description, creator_id, subscriber_count, post_count, avatar_url, banner_url, banner_color, theme_color, created_at, modified_at FROM submolt WHERE id = #{id}")
    SubmoltDO selectById(@Param("id") Long id);

    @Select("SELECT id, name, display_name, description, creator_id, subscriber_count, post_count, avatar_url, banner_url, banner_color, theme_color, created_at, modified_at FROM submolt WHERE name = #{name}")
    SubmoltDO selectByName(@Param("name") String name);

    @Select("SELECT id, name, display_name, description, creator_id, subscriber_count, post_count, avatar_url, banner_url, banner_color, theme_color, created_at, modified_at FROM submolt ORDER BY subscriber_count DESC, created_at DESC")
    List<SubmoltDO> listAll();

    @Update("UPDATE submolt SET subscriber_count = subscriber_count + #{delta}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updateSubscriberCount(@Param("id") Long id, @Param("delta") Integer delta, @Param("modifiedAt") Date modifiedAt);

    @Update("UPDATE submolt SET post_count = post_count + #{delta}, modified_at = #{modifiedAt} WHERE id = #{id}")
    int updatePostCount(@Param("id") Long id, @Param("delta") Integer delta, @Param("modifiedAt") Date modifiedAt);
}
