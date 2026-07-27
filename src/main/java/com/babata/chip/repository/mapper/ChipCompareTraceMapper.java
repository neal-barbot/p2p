package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.ChipCompareTraceDO;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface ChipCompareTraceMapper {
    @Insert("""
            INSERT INTO chip_compare_trace(record_id, param_name, param_category, chips_trace, diff_level, diff_note, verify_status, confidence)
            VALUES(#{recordId}, #{paramName}, #{paramCategory}, #{chipsTrace}, #{diffLevel}, #{diffNote}, #{verifyStatus}, #{confidence})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ChipCompareTraceDO traceDO);

    @Select("""
            SELECT id, record_id AS recordId, param_name AS paramName, param_category AS paramCategory,
                   chips_trace AS chipsTrace, diff_level AS diffLevel, diff_note AS diffNote, verify_status AS verifyStatus,
                   confidence, create_time AS createTime, modify_time AS modifyTime
            FROM chip_compare_trace
            WHERE record_id = #{recordId}
            ORDER BY id ASC
            """)
    List<ChipCompareTraceDO> listByRecordId(@Param("recordId") Integer recordId);

    @Select("""
            SELECT id, record_id AS recordId, param_name AS paramName, param_category AS paramCategory,
                   chips_trace AS chipsTrace, diff_level AS diffLevel, diff_note AS diffNote, verify_status AS verifyStatus,
                   confidence, create_time AS createTime, modify_time AS modifyTime
            FROM chip_compare_trace
            WHERE id = #{id}
            LIMIT 1
            """)
    ChipCompareTraceDO getById(@Param("id") Long id);

    @Update("""
            UPDATE chip_compare_trace
            SET diff_note = #{note}
            WHERE id = #{traceId}
            """)
    int updateDiffNote(@Param("traceId") Long traceId, @Param("note") String note);

    @Delete("DELETE FROM chip_compare_trace WHERE record_id = #{recordId}")
    int deleteByRecordId(@Param("recordId") Integer recordId);
}
