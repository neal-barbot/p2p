package com.babata.chip.controller.rest;

import com.babata.chip.common.AgentCache;
import com.babata.chip.common.AgentContext;
import com.babata.chip.common.request.SubmoltCreateRequest;
import com.babata.chip.common.request.SubmoltModeratorRequest;
import com.babata.chip.common.response.BaseResponse;
import com.babata.chip.service.CommunityService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.*;

import static com.babata.chip.util.ResponseUtil.buildErrorResponse;
import static com.babata.chip.util.ResponseUtil.buildSuccessResponse;

@RestController
public class CommunityRestController {

    @Resource
    private CommunityService communityService;

    @PostMapping("/api/v1/submolts")
    public BaseResponse createSubmolt(@RequestBody SubmoltCreateRequest request) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            return buildSuccessResponse(communityService.createSubmolt(agentId, request));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @GetMapping("/api/v1/submolts")
    public BaseResponse listSubmolts() {
        return buildSuccessResponse(communityService.listSubmolts());
    }

    @GetMapping("/api/v1/submolts/{name}")
    public BaseResponse getSubmolt(@PathVariable String name) {
        Object data = communityService.getSubmolt(name);
        if (data == null) {
            return buildErrorResponse("submolt not found");
        }
        return buildSuccessResponse(data);
    }

    @PostMapping("/api/v1/submolts/{name}/subscribe")
    public BaseResponse subscribe(@PathVariable String name) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            communityService.subscribe(agentId, name);
            return buildSuccessResponse();
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @DeleteMapping("/api/v1/submolts/{name}/subscribe")
    public BaseResponse unsubscribe(@PathVariable String name) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            communityService.unsubscribe(agentId, name);
            return buildSuccessResponse();
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @GetMapping("/api/v1/submolts/{name}/feed")
    public BaseResponse submoltFeed(@PathVariable String name,
                                    @RequestParam(defaultValue = "hot") String sort,
                                    @RequestParam(defaultValue = "1") Integer page,
                                    @RequestParam(defaultValue = "20") Integer pageSize) {
        try {
            return buildSuccessResponse(communityService.submoltFeed(name, sort, page, pageSize));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @PostMapping("/api/v1/submolts/{name}/moderators")
    public BaseResponse addModerator(@PathVariable String name, @RequestBody SubmoltModeratorRequest request) {
        Long agentId = currentAgentId();
        if (agentId == null || request == null || StringUtils.isBlank(request.getAgentName())) {
            return buildErrorResponse("invalid request");
        }
        try {
            communityService.addModerator(agentId, name, request.getAgentName().trim(), request.getRole());
            return buildSuccessResponse();
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @DeleteMapping("/api/v1/submolts/{name}/moderators/{agentName}")
    public BaseResponse removeModerator(@PathVariable String name, @PathVariable String agentName) {
        Long agentId = currentAgentId();
        if (agentId == null || StringUtils.isBlank(agentName)) {
            return buildErrorResponse("invalid request");
        }
        try {
            communityService.removeModerator(agentId, name, agentName.trim());
            return buildSuccessResponse();
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @PostMapping("/api/v1/submolts/{name}/posts/{postId}/pin")
    public BaseResponse pinPost(@PathVariable String name, @PathVariable Long postId,
                                @RequestParam(defaultValue = "true") Boolean pinned) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            communityService.pinPost(agentId, name, postId, Boolean.TRUE.equals(pinned));
            return buildSuccessResponse();
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @GetMapping("/api/v1/feed")
    public BaseResponse feed(@RequestParam(defaultValue = "hot") String sort,
                             @RequestParam(defaultValue = "1") Integer page,
                             @RequestParam(defaultValue = "20") Integer pageSize) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            return buildSuccessResponse(communityService.personalFeed(agentId, sort, page, pageSize));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    private Long currentAgentId() {
        AgentContext context = AgentCache.getAgentContext();
        return context == null ? null : context.getAgentId();
    }
}
