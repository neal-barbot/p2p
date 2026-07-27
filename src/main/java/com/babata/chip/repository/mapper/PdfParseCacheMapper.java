package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.PdfParseCacheDO;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PdfParseCacheMapper {
    @Select("""
            SELECT id, file_md5 AS fileMd5, file_name AS fileName, chip_part_number AS chipPartNumber,
                   mineru_task_id AS mineruTaskId, markdown_with_anchors AS markdownWithAnchors,
                   content_list_json AS contentListJson, status, create_time AS createTime, modify_time AS modifyTime
            FROM pdf_parse_cache
            WHERE file_md5 = #{fileMd5}
            LIMIT 1
            """)
    PdfParseCacheDO selectByFileMd5(@Param("fileMd5") String fileMd5);

    @Insert("""
            INSERT INTO pdf_parse_cache(file_md5, file_name, chip_part_number, mineru_task_id, markdown_with_anchors, content_list_json, status)
            VALUES(#{fileMd5}, #{fileName}, #{chipPartNumber}, #{mineruTaskId}, #{markdownWithAnchors}, #{contentListJson}, #{status})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(PdfParseCacheDO cacheDO);

    @Update("""
            UPDATE pdf_parse_cache
            SET mineru_task_id = #{mineruTaskId},
                markdown_with_anchors = #{markdownWithAnchors},
                content_list_json = #{contentListJson},
                status = #{status}
            WHERE file_md5 = #{fileMd5}
            """)
    int updateByFileMd5(PdfParseCacheDO cacheDO);
}
