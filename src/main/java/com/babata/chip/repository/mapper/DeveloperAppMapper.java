package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.DeveloperAppDO;
import org.apache.ibatis.annotations.*;

import java.util.List;

public interface DeveloperAppMapper {

    @Insert("""
            INSERT INTO developer_app(owner_id, app_name, app_key, description, redirect_url, status, created_at, modified_at)
            VALUES(#{ownerId}, #{appName}, #{appKey}, #{description}, #{redirectUrl}, #{status}, #{createdAt}, #{modifiedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DeveloperAppDO appDO);

    @Select("SELECT id, owner_id, app_name, app_key, description, redirect_url, status, created_at, modified_at FROM developer_app WHERE id = #{id}")
    DeveloperAppDO selectById(@Param("id") Long id);

    @Select("SELECT id, owner_id, app_name, app_key, description, redirect_url, status, created_at, modified_at FROM developer_app WHERE app_key = #{appKey}")
    DeveloperAppDO selectByAppKey(@Param("appKey") String appKey);

    @Select("SELECT id, owner_id, app_name, app_key, description, redirect_url, status, created_at, modified_at FROM developer_app WHERE owner_id = #{ownerId} ORDER BY created_at DESC")
    List<DeveloperAppDO> listByOwner(@Param("ownerId") Long ownerId);
}
