package com.babata.chip.controller.rest;

import com.babata.chip.common.response.Pin2PinWorkspaceSnapshot;
import com.babata.chip.service.Pin2PinWorkspaceService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/pin2pin/v2")
public class Pin2PinWorkspaceRestController {
    private final Pin2PinWorkspaceService workspaceService;

    public Pin2PinWorkspaceRestController(Pin2PinWorkspaceService workspaceService) {
        this.workspaceService = workspaceService;
    }

    @GetMapping("/workspaces/{workspaceId}")
    public Pin2PinWorkspaceSnapshot loadWorkspace(
            @PathVariable String workspaceId,
            HttpServletRequest request
    ) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute("userid") instanceof Integer userId)) {
            throw new AuthenticationRequiredException();
        }
        return workspaceService.loadAuthorizedSnapshot(workspaceId, userId);
    }

    public static final class AuthenticationRequiredException extends RuntimeException {
    }
}
