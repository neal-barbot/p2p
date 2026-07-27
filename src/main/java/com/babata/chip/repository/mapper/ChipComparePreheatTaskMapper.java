package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.ChipComparePreheatTaskDO;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ChipComparePreheatTaskMapper {
    @Insert("""
            INSERT INTO chip_compare_preheat_task(task_id, user_id, request_json, status, message, record_id)
            VALUES(#{taskId}, #{userId}, #{requestJson}, #{status}, #{message}, #{recordId})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ChipComparePreheatTaskDO taskDO);

    @Select("""
            SELECT id, task_id AS taskId, user_id AS userId, request_json AS requestJson,
                   status, message, record_id AS recordId, create_time AS createTime, modify_time AS modifyTime
            FROM chip_compare_preheat_task
            WHERE task_id = #{taskId}
            LIMIT 1
            """)
    ChipComparePreheatTaskDO getByTaskId(@Param("taskId") String taskId);

    @Update("""
            UPDATE chip_compare_preheat_task
            SET status = #{status},
                message = #{message},
                record_id = #{recordId}
            WHERE task_id = #{taskId}
            """)
    int updateStatus(@Param("taskId") String taskId,
                     @Param("status") String status,
                     @Param("message") String message,
                     @Param("recordId") Integer recordId);
}
