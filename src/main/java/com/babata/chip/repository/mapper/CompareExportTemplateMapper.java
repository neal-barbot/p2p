package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.CompareExportTemplateDO;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface CompareExportTemplateMapper {
    @Select("""
            SELECT id, template_name AS templateName, user_id AS userId, columns_config AS columnsConfig,
                   include_trace AS includeTrace, include_notes AS includeNotes, create_time AS createTime
            FROM compare_export_template
            WHERE id = #{id}
            LIMIT 1
            """)
    CompareExportTemplateDO getById(@Param("id") Integer id);

    @Select("""
            SELECT id, template_name AS templateName, user_id AS userId, columns_config AS columnsConfig,
                   include_trace AS includeTrace, include_notes AS includeNotes, create_time AS createTime
            FROM compare_export_template
            WHERE user_id IS NULL OR user_id = #{userId}
            ORDER BY user_id DESC, id ASC
            """)
    List<CompareExportTemplateDO> listForUser(@Param("userId") Integer userId);
}
