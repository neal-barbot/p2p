package com.babata.chip.repository.mapper;

import com.babata.chip.repository.model.Pin2PinSourceRecord;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface Pin2PinSourceCustomMapper {
    String COLUMNS = """
            id, workspace_id AS workspaceId, user_id AS userId,
            original_file_name AS originalFileName, storage_key AS storageKey,
            file_md5 AS fileMd5, chip_part_number AS chipPartNumber,
            size_bytes AS sizeBytes, status, parse_revision_id AS parseRevisionId,
            evidence_usable AS evidenceUsable, warning_code AS warningCode,
            error_code AS errorCode, create_time AS createTime, modify_time AS modifyTime
            """;

    @Insert("""
            INSERT INTO pin2pin_source(
                id, workspace_id, user_id, original_file_name, storage_key,
                file_md5, chip_part_number, size_bytes, status,
                parse_revision_id, evidence_usable, warning_code, error_code
            ) VALUES(
                #{id}, #{workspaceId}, #{userId}, #{originalFileName}, #{storageKey},
                #{fileMd5}, #{chipPartNumber}, #{sizeBytes}, #{status},
                #{parseRevisionId}, #{evidenceUsable}, #{warningCode}, #{errorCode}
            )
            """)
    int insert(Pin2PinSourceRecord source);

    @Select("SELECT " + COLUMNS + """
            FROM pin2pin_source
            WHERE workspace_id = #{workspaceId} AND user_id = #{userId}
            ORDER BY create_time ASC
            """)
    List<Pin2PinSourceRecord> selectByWorkspaceAndUser(
            @Param("workspaceId") String workspaceId,
            @Param("userId") Long userId
    );

    @Select("SELECT " + COLUMNS + """
            FROM pin2pin_source
            WHERE id = #{sourceId} AND workspace_id = #{workspaceId} AND user_id = #{userId}
            LIMIT 1
            """)
    Pin2PinSourceRecord selectAuthorized(
            @Param("sourceId") String sourceId,
            @Param("workspaceId") String workspaceId,
            @Param("userId") Long userId
    );

    @Update("""
            UPDATE pin2pin_source
            SET status = #{status},
                parse_revision_id = #{parseRevisionId},
                evidence_usable = #{evidenceUsable},
                warning_code = #{warningCode},
                error_code = #{errorCode}
            WHERE id = #{id}
            """)
    int updateParseState(Pin2PinSourceRecord source);

    @Delete("""
            DELETE FROM pin2pin_source
            WHERE id = #{sourceId} AND workspace_id = #{workspaceId} AND user_id = #{userId}
            """)
    int deleteAuthorized(
            @Param("sourceId") String sourceId,
            @Param("workspaceId") String workspaceId,
            @Param("userId") Long userId
    );
}
