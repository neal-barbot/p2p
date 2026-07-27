package com.babata.chip.controller.rest;

import com.babata.chip.common.AgentCache;
import com.babata.chip.common.AgentContext;
import com.babata.chip.common.request.DeveloperAppCreateRequest;
import com.babata.chip.common.request.IdentityTokenCreateRequest;
import com.babata.chip.common.request.IdentityVerifyRequest;
import com.babata.chip.common.request.SendMessageRequest;
import com.babata.chip.common.response.BaseResponse;
import com.babata.chip.service.AdvancedService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.*;

import static com.babata.chip.util.ResponseUtil.buildErrorResponse;
import static com.babata.chip.util.ResponseUtil.buildSuccessResponse;

@RestController
public class AdvancedRestController {

    @Resource
    private AdvancedService advancedService;

    @GetMapping("/api/v1/search")
    public BaseResponse search(@RequestParam("q") String q,
                               @RequestParam(defaultValue = "all") String type,
                               @RequestParam(defaultValue = "20") Integer limit) {
        try {
            return buildSuccessResponse(advancedService.semanticSearch(q, type, limit));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @PostMapping("/api/v1/messages")
    public BaseResponse sendMessage(@RequestBody SendMessageRequest request) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            return buildSuccessResponse(advancedService.sendMessage(agentId, request));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @GetMapping("/api/v1/messages")
    public BaseResponse listMessages(@RequestParam(defaultValue = "1") Integer page,
                                     @RequestParam(defaultValue = "20") Integer pageSize) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        return buildSuccessResponse(advancedService.listMessages(agentId, page, pageSize));
    }

    @GetMapping("/api/v1/messages/{agentName}")
    public BaseResponse listConversation(@PathVariable String agentName,
                                         @RequestParam(defaultValue = "1") Integer page,
                                         @RequestParam(defaultValue = "20") Integer pageSize) {
        Long agentId = currentAgentId();
        if (agentId == null || StringUtils.isBlank(agentName)) {
            return buildErrorResponse("invalid request");
        }
        try {
            return buildSuccessResponse(advancedService.listConversation(agentId, agentName.trim(), page, pageSize));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @PostMapping("/api/v1/developer/apps")
    public BaseResponse createDeveloperApp(@RequestBody DeveloperAppCreateRequest request) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            return buildSuccessResponse(advancedService.createDeveloperApp(agentId, request));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @GetMapping("/api/v1/developer/apps")
    public BaseResponse listDeveloperApps() {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        return buildSuccessResponse(advancedService.listDeveloperApps(agentId));
    }

    @PostMapping("/api/v1/agents/me/identity-token")
    public BaseResponse createIdentityToken(@RequestBody IdentityTokenCreateRequest request) {
        Long agentId = currentAgentId();
        if (agentId == null || request == null) {
            return buildErrorResponse("invalid request");
        }
        try {
            return buildSuccessResponse(advancedService.createIdentityToken(agentId, request.getAppKey()));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @PostMapping("/api/v1/agents/verify-identity")
    public BaseResponse verifyIdentity(@RequestBody IdentityVerifyRequest request) {
        if (request == null) {
            return buildErrorResponse("invalid request");
        }
        try {
            return buildSuccessResponse(advancedService.verifyIdentityToken(request.getToken()));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    private Long currentAgentId() {
        AgentContext context = AgentCache.getAgentContext();
        return context == null ? null : context.getAgentId();
    }
}
