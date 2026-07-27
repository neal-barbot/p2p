package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.QaDailyQuotaDO;
import org.apache.ibatis.annotations.*;

import java.util.Date;

@Mapper
public interface QaDailyQuotaMapper {
    @Select("""
            SELECT id, user_id AS userId, quota_date AS quotaDate, used_count AS usedCount,
                   create_time AS createTime, modify_time AS modifyTime
            FROM qa_daily_quota
            WHERE user_id = #{userId} AND quota_date = #{quotaDate}
            LIMIT 1
            """)
    QaDailyQuotaDO selectByUserAndDate(@Param("userId") Integer userId, @Param("quotaDate") Date quotaDate);

    @Insert("""
            INSERT INTO qa_daily_quota(user_id, quota_date, used_count)
            VALUES(#{userId}, #{quotaDate}, #{usedCount})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(QaDailyQuotaDO quotaDO);

    @Update("""
            UPDATE qa_daily_quota
            SET used_count = #{usedCount}
            WHERE id = #{id}
            """)
    int updateUsedCount(QaDailyQuotaDO quotaDO);
}
