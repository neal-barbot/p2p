package com.babata.chip.controller.rest;

import com.babata.chip.common.AgentCache;
import com.babata.chip.common.AgentContext;
import com.babata.chip.common.request.AgentRegisterRequest;
import com.babata.chip.common.request.AgentUpdateRequest;
import com.babata.chip.common.response.BaseResponse;
import com.babata.chip.config.AvatarFileAllowedTypeConfig;
import com.babata.chip.repository.entity.AgentDO;
import com.babata.chip.service.AgentService;
import com.babata.chip.util.FileUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.util.Map;
import java.util.Objects;

import static com.babata.chip.util.ResponseUtil.buildErrorResponse;
import static com.babata.chip.util.ResponseUtil.buildSuccessResponse;

@RestController
public class AgentRestController {

    @Resource
    private AgentService agentService;

    @Resource
    private AvatarFileAllowedTypeConfig avatarFileAllowedTypeConfig;

    @Value("${files.path.avatar-file-path}")
    private String avatarFilePath;

    @PostMapping("/api/v1/agents/register")
    public BaseResponse register(@RequestBody AgentRegisterRequest request, HttpServletRequest httpServletRequest) {
        if (request == null || StringUtils.isBlank(request.getName())) {
            return buildErrorResponse("name is required");
        }

        String baseUrl = httpServletRequest.getScheme() + "://" + httpServletRequest.getServerName()
                + (httpServletRequest.getServerPort() == 80 || httpServletRequest.getServerPort() == 443 ? "" : ":" + httpServletRequest.getServerPort());

        Map<String, Object> data = agentService.register(request.getName().trim(), StringUtils.trimToEmpty(request.getDescription()), baseUrl);
        if (data == null) {
            return buildErrorResponse("agent name already exists");
        }
        return buildSuccessResponse(data);
    }

    @GetMapping("/api/v1/agents/me")
    public BaseResponse me() {
        AgentDO agentDO = currentAgent();
        if (agentDO == null) {
            return buildErrorResponse("agent not found");
        }
        return buildSuccessResponse(agentService.me(agentDO));
    }

    @PatchMapping("/api/v1/agents/me")
    public BaseResponse updateMe(@RequestBody AgentUpdateRequest request) {
        AgentContext context = AgentCache.getAgentContext();
        if (context == null) {
            return buildErrorResponse("unauthorized");
        }

        boolean ok = agentService.updateProfile(context.getAgentId(), request == null ? null : request.getName(), request == null ? null : request.getDescription());
        if (!ok) {
            return buildErrorResponse("update failed, maybe duplicate name");
        }
        AgentDO agentDO = currentAgent();
        return buildSuccessResponse(agentService.me(agentDO));
    }

    @GetMapping("/api/v1/agents/status")
    public BaseResponse status() {
        AgentContext context = AgentCache.getAgentContext();
        if (context == null) {
            return buildErrorResponse("unauthorized");
        }
        return buildSuccessResponse(agentService.status(context.getAgentId()));
    }

    @PostMapping("/api/v1/agents/me/avatar")
    public BaseResponse uploadAvatar(@RequestParam("file") MultipartFile file) {
        AgentDO agentDO = currentAgent();
        if (agentDO == null) {
            return buildErrorResponse("unauthorized");
        }
        if (file == null || file.isEmpty()) {
            return buildErrorResponse("file is empty");
        }
        String fileType = FileUtil.getFileType(Objects.requireNonNull(file.getOriginalFilename()));
        if (!avatarFileAllowedTypeConfig.isAllowedType(fileType)) {
            return buildErrorResponse("invalid file type");
        }

        try {
            File dir = new File(avatarFilePath);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            String fileName = "agent_" + agentDO.getId() + "_" + System.currentTimeMillis() + "." + fileType;
            File target = new File(dir, fileName);
            file.transferTo(target);
            String avatarUrl = "/files/avatar/" + fileName;
            if (!agentService.updateAvatar(agentDO.getId(), avatarUrl)) {
                return buildErrorResponse("update avatar failed");
            }
            return buildSuccessResponse(Map.of("avatarUrl", avatarUrl));
        } catch (Exception e) {
            return buildErrorResponse("upload failed: " + e.getMessage());
        }
    }

    @PostMapping("/api/v1/agents/me/rotate-api-key")
    public BaseResponse rotateApiKey() {
        AgentContext context = AgentCache.getAgentContext();
        if (context == null) {
            return buildErrorResponse("unauthorized");
        }
        return buildSuccessResponse(agentService.rotateApiKey(context.getAgentId()));
    }

    private AgentDO currentAgent() {
        AgentContext context = AgentCache.getAgentContext();
        if (context == null || StringUtils.isBlank(context.getApiKey())) {
            return null;
        }
        return agentService.authenticate(context.getApiKey());
    }
}
