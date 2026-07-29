package com.babata.chip.controller.rest;

import com.alibaba.fastjson.JSON;
import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import com.babata.chip.common.request.Pin2PinCompareRequest;
import com.babata.chip.common.request.Pin2PinQuestionRequest;
import com.babata.chip.common.response.LlmStreamResponse;
import com.babata.chip.common.response.Pin2PinWorkspaceSnapshot;
import com.babata.chip.service.Pin2PinAgentFacadeService;
import com.babata.chip.service.Pin2PinSourceService;
import com.babata.chip.service.Pin2PinWorkspaceService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@RestController
@RequestMapping("/api/pin2pin/v2")
public class Pin2PinWorkspaceRestController {
    private final Pin2PinWorkspaceService workspaceService;
    private final Pin2PinSourceService sourceService;
    private final Pin2PinAgentFacadeService agentFacadeService;
    private final Executor sseTaskExecutor;

    public Pin2PinWorkspaceRestController(
            Pin2PinWorkspaceService workspaceService,
            Pin2PinSourceService sourceService,
            Pin2PinAgentFacadeService agentFacadeService,
            @Qualifier("sseTaskExecutor") Executor sseTaskExecutor
    ) {
        this.workspaceService = workspaceService;
        this.sourceService = sourceService;
        this.agentFacadeService = agentFacadeService;
        this.sseTaskExecutor = sseTaskExecutor;
    }

    @GetMapping("/workspaces/{workspaceId}")
    public Pin2PinWorkspaceSnapshot loadWorkspace(@PathVariable("workspaceId") String workspaceId) {
        return workspaceService.loadAuthorizedSnapshot(workspaceId, requireUserContext().getUserid());
    }

    @PostMapping(
            value = "/workspaces/{workspaceId}/sources",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public Pin2PinWorkspaceSnapshot.Source uploadSource(
            @PathVariable("workspaceId") String workspaceId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "chipPartNumber", required = false) String chipPartNumber
    ) throws IOException {
        return sourceService.upload(workspaceId, requireUserContext().getUserid(), file, chipPartNumber);
    }

    @PostMapping("/workspaces/{workspaceId}/sources/{sourceId}/retry")
    public Pin2PinWorkspaceSnapshot.Source retrySource(
            @PathVariable("workspaceId") String workspaceId,
            @PathVariable("sourceId") String sourceId
    ) {
        return sourceService.retry(workspaceId, requireUserContext().getUserid(), sourceId);
    }

    @DeleteMapping("/workspaces/{workspaceId}/sources/{sourceId}")
    public ResponseEntity<Void> deleteSource(
            @PathVariable("workspaceId") String workspaceId,
            @PathVariable("sourceId") String sourceId
    ) {
        sourceService.delete(workspaceId, requireUserContext().getUserid(), sourceId);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @PostMapping(
            value = "/workspaces/{workspaceId}/questions/stream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public SseEmitter streamQuestion(
            @PathVariable("workspaceId") String workspaceId,
            @RequestBody Pin2PinQuestionRequest body
    ) {
        UserContext userContext = requireUserContext();
        SseEmitter emitter = new SseEmitter(600_000L);
        CompletableFuture.runAsync(
                () -> runStream(emitter, () -> agentFacadeService.ask(workspaceId, body, userContext, emitter)),
                sseTaskExecutor
        );
        return emitter;
    }

    @PostMapping(
            value = "/workspaces/{workspaceId}/comparisons/stream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public SseEmitter streamComparison(
            @PathVariable("workspaceId") String workspaceId,
            @RequestBody Pin2PinCompareRequest body
    ) {
        UserContext userContext = requireUserContext();
        SseEmitter emitter = new SseEmitter(600_000L);
        CompletableFuture.runAsync(
                () -> runStream(emitter, () -> agentFacadeService.compare(workspaceId, body, userContext, emitter)),
                sseTaskExecutor
        );
        return emitter;
    }

    private void runStream(SseEmitter emitter, StreamWork work) {
        try {
            work.run();
            emitter.complete();
        } catch (Exception error) {
            try {
                emitter.send(JSON.toJSONString(new LlmStreamResponse(
                        "error",
                        error.getMessage() == null ? "agent_request_failed" : error.getMessage(),
                        true
                )));
            } catch (Exception ignored) {
            }
            emitter.complete();
        }
    }

    private UserContext requireUserContext() {
        UserContext current = UserCache.getUserContext();
        if (current == null || !Boolean.TRUE.equals(current.getLoginFlag()) || current.getUserid() == null) {
            throw new AuthenticationRequiredException();
        }
        UserContext detached = new UserContext();
        detached.setUserid(current.getUserid());
        detached.setUsername(current.getUsername());
        detached.setNickname(current.getNickname());
        detached.setAuthority(current.getAuthority());
        detached.setLoginFlag(true);
        detached.setIp(current.getIp());
        detached.setLocation(current.getLocation());
        detached.setPlatform(current.getPlatform());
        detached.setBrowser(current.getBrowser());
        detached.setVersion(current.getVersion());
        detached.setCurrentTimeMillis(current.getCurrentTimeMillis());
        return detached;
    }

    @FunctionalInterface
    private interface StreamWork {
        void run() throws Exception;
    }

    public static final class AuthenticationRequiredException extends RuntimeException {
    }
}
