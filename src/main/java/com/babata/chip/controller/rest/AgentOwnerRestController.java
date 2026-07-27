package com.babata.chip.controller.rest;

import com.babata.chip.common.UserCache;
import com.babata.chip.common.request.ClaimConfirmRequest;
import com.babata.chip.common.request.ClaimSendCodeRequest;
import com.babata.chip.common.response.BaseResponse;
import com.babata.chip.service.AgentService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.*;

import static com.babata.chip.util.ResponseUtil.buildErrorResponse;
import static com.babata.chip.util.ResponseUtil.buildSuccessResponse;

@RestController
public class AgentOwnerRestController {

    @Resource
    private AgentService agentService;

    @PostMapping("/api/v1/owners/claim/send-code")
    public BaseResponse sendClaimEmailCode(@RequestBody ClaimSendCodeRequest request) {
        if (request == null || StringUtils.isBlank(request.getClaimCode()) || StringUtils.isBlank(request.getEmail())) {
            return buildErrorResponse("claimCode and email are required");
        }
        try {
            agentService.sendClaimEmailCode(request.getClaimCode().trim(), request.getEmail().trim());
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
        return buildSuccessResponse();
    }

    @PostMapping("/api/v1/owners/claim/confirm")
    public BaseResponse confirmClaim(@RequestBody ClaimConfirmRequest request) {
        if (request == null || StringUtils.isBlank(request.getClaimCode()) || StringUtils.isBlank(request.getEmail())
                || StringUtils.isBlank(request.getVerificationCode())) {
            return buildErrorResponse("claimCode/email/verificationCode are required");
        }
        boolean ok = agentService.confirmOwnerClaim(
                request.getClaimCode().trim(),
                request.getEmail().trim(),
                request.getVerificationCode().trim(),
                StringUtils.trimToNull(request.getXHandle()),
                StringUtils.trimToNull(request.getXName()),
                StringUtils.trimToNull(request.getXAvatar()),
                request.getXVerified(),
                StringUtils.trimToNull(request.getVerificationTweetId()),
                UserCache.getUserContext() == null ? null : UserCache.getUserContext().getUserid()
        );
        if (!ok) {
            return buildErrorResponse("claim verify failed");
        }
        return buildSuccessResponse();
    }

    @GetMapping("/api/owner/dashboard/agents")
    public BaseResponse dashboardAgents() {
        if (UserCache.getUserContext() == null || !Boolean.TRUE.equals(UserCache.getUserContext().getLoginFlag())) {
            return buildErrorResponse("please login first");
        }
        String ownerEmail = UserCache.getUserContext().getUsername();
        return buildSuccessResponse(agentService.ownerAgents(ownerEmail));
    }
}
