package com.babata.chip.repository.mapper;

import com.babata.chip.repository.entity.Pin2PinHandoffDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

public interface Pin2PinHandoffMapper {

    @Insert("""
            INSERT INTO pin2pin_handoff(code_hash, user_id, workspace_uuid, expires_at, consumed_at, created_at)
            VALUES(#{codeHash}, #{userId}, #{workspaceUuid}, #{expiresAt}, #{consumedAt},
                    COALESCE(#{createdAt}, CURRENT_TIMESTAMP))
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Pin2PinHandoffDO record);

    @Update("""
            UPDATE pin2pin_handoff
            SET consumed_at = #{now}
            WHERE code_hash = #{codeHash}
              AND consumed_at IS NULL
              AND expires_at > #{now}
            """)
    int consume(@Param("codeHash") String codeHash, @Param("now") Date now);

    @Select("""
            SELECT id, code_hash, user_id, workspace_uuid, expires_at, consumed_at, created_at
            FROM pin2pin_handoff
            WHERE code_hash = #{codeHash}
            """)
    Pin2PinHandoffDO selectByCodeHash(@Param("codeHash") String codeHash);
}
