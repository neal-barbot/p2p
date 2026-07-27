package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.PdfTextCacheDO;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PdfTextCacheMapper {
    @Select("""
            SELECT id, file_md5 AS fileMd5, file_name AS fileName, text_content AS textContent,
                   status, error_msg AS errorMsg, create_time AS createTime, modify_time AS modifyTime
            FROM pdf_text_cache
            WHERE file_md5 = #{fileMd5}
            LIMIT 1
            """)
    PdfTextCacheDO selectByFileMd5(@Param("fileMd5") String fileMd5);

    @Select("""
            SELECT id, file_md5 AS fileMd5, file_name AS fileName, text_content AS textContent,
                   status, error_msg AS errorMsg, create_time AS createTime, modify_time AS modifyTime
            FROM pdf_text_cache
            WHERE file_name = #{fileName}
            ORDER BY id DESC
            LIMIT 1
            """)
    PdfTextCacheDO selectLatestByFileName(@Param("fileName") String fileName);

    @Insert("""
            INSERT INTO pdf_text_cache(file_md5, file_name, text_content, status, error_msg)
            VALUES(#{fileMd5}, #{fileName}, #{textContent}, #{status}, #{errorMsg})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(PdfTextCacheDO cacheDO);

    @Update("""
            UPDATE pdf_text_cache
            SET file_name = #{fileName},
                text_content = #{textContent},
                status = #{status},
                error_msg = #{errorMsg}
            WHERE file_md5 = #{fileMd5}
            """)
    int updateByFileMd5(PdfTextCacheDO cacheDO);
}
