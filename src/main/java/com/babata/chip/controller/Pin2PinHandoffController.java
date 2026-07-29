package com.babata.chip.controller;

import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import com.babata.chip.repository.AdminRepository;
import com.babata.chip.repository.entity.AdminDO;
import com.babata.chip.repository.entity.Pin2PinHandoffDO;
import com.babata.chip.service.Pin2PinHandoffService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.net.URI;
import java.util.Optional;
import java.util.regex.Pattern;

@Controller
public class Pin2PinHandoffController {
    private static final Pattern WORKSPACE_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final String DEFAULT_DESTINATION = "/chip/compare-v2";

    private final Pin2PinHandoffService handoffService;
    private final AdminRepository adminRepository;

    public Pin2PinHandoffController(Pin2PinHandoffService handoffService, AdminRepository adminRepository) {
        this.handoffService = handoffService;
        this.adminRepository = adminRepository;
    }

    @GetMapping("/chip/compare-v2/launch")
    public ResponseEntity<String> launch(
            @RequestParam(required = false) String workspaceId) {
        UserContext user = UserCache.getUserContext();
        if (user == null || !Boolean.TRUE.equals(user.getLoginFlag()) || user.getUserid() == null) {
            return chineseText(HttpStatus.UNAUTHORIZED, "请先登录后再打开 Workspace。");
        }
        if (workspaceId != null && !WORKSPACE_ID.matcher(workspaceId).matches()) {
            return chineseText(HttpStatus.BAD_REQUEST, "workspaceId 格式不合法。");
        }
        try {
            String code = handoffService.issue(user.getUserid(), workspaceId);
            return redirect(handoffService.agentHandoffUrl(code));
        } catch (IllegalStateException exception) {
            return handoffUnavailable();
        }
    }

    @GetMapping("/auth/pin2pin/handoff")
    public ResponseEntity<String> consume(
            @RequestParam(required = false) String code,
            HttpServletRequest request) {
        Optional<Pin2PinHandoffDO> handoff;
        try {
            handoff = handoffService.consume(code);
        } catch (IllegalArgumentException exception) {
            return invalidHandoff();
        } catch (IllegalStateException exception) {
            return handoffUnavailable();
        }
        if (handoff.isEmpty() || handoff.get().getUserId() == null) {
            return invalidHandoff();
        }

        AdminDO admin = adminRepository.getAdminById(handoff.get().getUserId());
        if (admin == null) {
            return invalidHandoff();
        }

        HttpSession session = request.getSession();
        session.setAttribute("userid", admin.getId());
        session.setAttribute("username", admin.getUsername());
        session.setAttribute("nickname", admin.getNickname());
        session.setAttribute("sex", admin.getSex());
        session.setAttribute("authority", admin.getAuthority());
        session.setMaxInactiveInterval(60 * 60 * 24);
        return redirect(destinationFor(handoff.get().getWorkspaceUuid()));
    }

    private ResponseEntity<String> redirect(String location) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(location)).build();
    }

    private String destinationFor(String workspaceId) {
        if (workspaceId != null && WORKSPACE_ID.matcher(workspaceId).matches()) {
            return DEFAULT_DESTINATION + "?workspaceId=" + workspaceId;
        }
        return DEFAULT_DESTINATION;
    }

    private ResponseEntity<String> invalidHandoff() {
        return chineseText(HttpStatus.UNAUTHORIZED, "Handoff 无效、已过期或已使用。");
    }

    private ResponseEntity<String> handoffUnavailable() {
        return chineseText(HttpStatus.SERVICE_UNAVAILABLE, "Pin2Pin Handoff 服务未启用。");
    }

    private ResponseEntity<String> chineseText(HttpStatus status, String message) {
        return ResponseEntity.status(status)
                .contentType(new MediaType("text", "plain", java.nio.charset.StandardCharsets.UTF_8))
                .body(message);
    }
}
