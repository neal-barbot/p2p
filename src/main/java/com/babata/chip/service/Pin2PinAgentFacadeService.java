package com.babata.chip.service;

import com.babata.chip.common.UserContext;
import com.babata.chip.common.request.ChipAnalyzeRequest;
import com.babata.chip.common.request.ChipQaRequest;
import com.babata.chip.common.request.Pin2PinCompareRequest;
import com.babata.chip.common.request.Pin2PinQuestionRequest;
import com.babata.chip.repository.entity.SessionDO;
import com.babata.chip.repository.Pin2PinAgentRequestRepository;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@Service
public class Pin2PinAgentFacadeService {
    private final Pin2PinWorkspaceService workspaceService;
    private final Pin2PinSourceService sourceService;
    private final ChipQaService chipQaService;
    private final ChipComparePipelineService comparePipelineService;
    private final Pin2PinAgentRequestRepository requestRepository;

    public Pin2PinAgentFacadeService(
            Pin2PinWorkspaceService workspaceService,
            Pin2PinSourceService sourceService,
            ChipQaService chipQaService,
            ChipComparePipelineService comparePipelineService,
            Pin2PinAgentRequestRepository requestRepository
    ) {
        this.workspaceService = workspaceService;
        this.sourceService = sourceService;
        this.chipQaService = chipQaService;
        this.comparePipelineService = comparePipelineService;
        this.requestRepository = requestRepository;
    }

    public void ask(
            String workspaceId,
            Pin2PinQuestionRequest request,
            UserContext userContext,
            SseEmitter emitter
    ) throws Exception {
        if (request == null || StringUtils.isBlank(request.question())) {
            throw new InvalidAgentRequestException("question_required");
        }
        validateRequestId(request.requestId());
        SessionDO workspace = workspaceService.requireAuthorizedSession(workspaceId, userContext.getUserid());
        List<Pin2PinSourceService.ResolvedSource> sources =
                sourceService.resolveUsableSources(workspaceId, userContext.getUserid(), request.sources());

        ChipQaRequest legacy = new ChipQaRequest();
        legacy.setQuestion(request.question());
        legacy.setSessionId(workspace.getId());
        legacy.setFileList(sources.stream().map(Pin2PinSourceService.ResolvedSource::storageKey).toList());
        legacy.setChipPartNumberList(sources.stream().map(Pin2PinSourceService.ResolvedSource::chipPartNumber).toList());
        legacy.setParseRevisionIdList(sources.stream().map(Pin2PinSourceService.ResolvedSource::parseRevisionId).toList());
        legacy.setLanguage(request.language());
        legacy.setModelName(request.modelName());
        claimRequest(request.requestId(), workspaceId, userContext.getUserid(), "question");
        try {
            chipQaService.askWithStream(emitter, legacy, userContext);
            requestRepository.complete(request.requestId(), userContext.getUserid());
        } catch (Exception error) {
            requestRepository.fail(request.requestId(), userContext.getUserid(), "agent_execution_failed");
            throw error;
        }
    }

    public void compare(
            String workspaceId,
            Pin2PinCompareRequest request,
            UserContext userContext,
            SseEmitter emitter
    ) throws Exception {
        if (request == null) {
            throw new InvalidAgentRequestException("comparison_required");
        }
        validateRequestId(request.requestId());
        SessionDO workspace = workspaceService.requireAuthorizedSession(workspaceId, userContext.getUserid());
        List<Pin2PinSourceService.ResolvedSource> sources =
                sourceService.resolveUsableSources(workspaceId, userContext.getUserid(), request.sources());
        if (sources.size() < 2) {
            throw new InvalidAgentRequestException("comparison_requires_two_sources");
        }

        ChipAnalyzeRequest legacy = new ChipAnalyzeRequest();
        legacy.setSessionId(workspace.getId());
        legacy.setFileList(sources.stream().map(Pin2PinSourceService.ResolvedSource::storageKey).toList());
        legacy.setChipPartNumberList(sources.stream().map(Pin2PinSourceService.ResolvedSource::chipPartNumber).toList());
        legacy.setParseRevisionIdList(sources.stream().map(Pin2PinSourceService.ResolvedSource::parseRevisionId).toList());
        legacy.setUserPrompt(request.prompt());
        legacy.setLanguage(request.language());
        legacy.setModelName(request.modelName());
        legacy.setStream(true);
        claimRequest(request.requestId(), workspaceId, userContext.getUserid(), "comparison");
        try {
            comparePipelineService.analyzeWithStream(emitter, legacy, userContext);
            requestRepository.complete(request.requestId(), userContext.getUserid());
        } catch (Exception error) {
            requestRepository.fail(request.requestId(), userContext.getUserid(), "agent_execution_failed");
            throw error;
        }
    }

    private void validateRequestId(String requestId) {
        if (StringUtils.isBlank(requestId) || requestId.length() > 80) {
            throw new InvalidAgentRequestException("request_id_invalid");
        }
    }

    private void claimRequest(String requestId, String workspaceId, Integer userId, String requestType) {
        if (!requestRepository.claim(requestId, workspaceId, userId, requestType)) {
            throw new InvalidAgentRequestException("request_id_duplicate");
        }
    }

    public static final class InvalidAgentRequestException extends RuntimeException {
        private final String code;

        public InvalidAgentRequestException(String code) {
            super(code);
            this.code = code;
        }

        public String getCode() {
            return code;
        }
    }
}
