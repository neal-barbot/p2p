package com.babata.chip.repository.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface Pin2PinAgentRequestCustomMapper {

    @Insert("""
            INSERT INTO pin2pin_agent_request(
                request_id, workspace_id, user_id, request_type, status
            ) VALUES(
                #{requestId}, #{workspaceId}, #{userId}, #{requestType}, 'running'
            )
            """)
    int insertClaim(
            @Param("requestId") String requestId,
            @Param("workspaceId") String workspaceId,
            @Param("userId") Long userId,
            @Param("requestType") String requestType
    );

    @Update("""
            UPDATE pin2pin_agent_request
            SET status = #{status}, error_code = #{errorCode}
            WHERE request_id = #{requestId} AND user_id = #{userId}
            """)
    int updateStatus(
            @Param("requestId") String requestId,
            @Param("userId") Long userId,
            @Param("status") String status,
            @Param("errorCode") String errorCode
    );
}
