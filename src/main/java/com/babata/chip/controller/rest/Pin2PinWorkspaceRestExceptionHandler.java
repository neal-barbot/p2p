package com.babata.chip.controller.rest;

import com.babata.chip.service.Pin2PinWorkspaceService.WorkspaceForbiddenException;
import com.babata.chip.service.Pin2PinWorkspaceService.WorkspaceNotFoundException;
import com.babata.chip.service.Pin2PinAgentFacadeService.InvalidAgentRequestException;
import com.babata.chip.service.Pin2PinSourceService.SourceForbiddenException;
import com.babata.chip.service.Pin2PinSourceService.SourceStateException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = Pin2PinWorkspaceRestController.class)
public class Pin2PinWorkspaceRestExceptionHandler {
    @ExceptionHandler(Pin2PinWorkspaceRestController.AuthenticationRequiredException.class)
    public ResponseEntity<ApiError> authenticationRequired() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiError("authentication_required", "请先登录后再打开 Workspace。"));
    }

    @ExceptionHandler(WorkspaceForbiddenException.class)
    public ResponseEntity<ApiError> workspaceForbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("workspace_forbidden", "你没有访问此 Workspace 的权限。"));
    }

    @ExceptionHandler(WorkspaceNotFoundException.class)
    public ResponseEntity<ApiError> workspaceNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError("workspace_not_found", "Workspace 不存在。"));
    }

    @ExceptionHandler(SourceForbiddenException.class)
    public ResponseEntity<ApiError> sourceForbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("source_forbidden", "Source 不存在或不属于当前 Workspace。"));
    }

    @ExceptionHandler(SourceStateException.class)
    public ResponseEntity<ApiError> sourceState(SourceStateException error) {
        return ResponseEntity.unprocessableEntity()
                .body(new ApiError(error.getCode(), "Source 当前状态不允许执行此操作。"));
    }

    @ExceptionHandler(InvalidAgentRequestException.class)
    public ResponseEntity<ApiError> invalidAgentRequest(InvalidAgentRequestException error) {
        return ResponseEntity.badRequest()
                .body(new ApiError(error.getCode(), "Agent 请求参数不完整。"));
    }

    public record ApiError(String code, String message) {
    }
}
