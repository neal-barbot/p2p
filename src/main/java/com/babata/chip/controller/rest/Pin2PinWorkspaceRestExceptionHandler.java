package com.babata.chip.controller.rest;

import com.babata.chip.service.Pin2PinWorkspaceService.WorkspaceForbiddenException;
import com.babata.chip.service.Pin2PinWorkspaceService.WorkspaceNotFoundException;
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

    public record ApiError(String code, String message) {
    }
}
