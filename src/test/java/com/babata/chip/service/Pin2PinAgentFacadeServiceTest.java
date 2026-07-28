package com.babata.chip.service;

import com.babata.chip.common.UserContext;
import com.babata.chip.common.request.ChipQaRequest;
import com.babata.chip.common.request.Pin2PinCompareRequest;
import com.babata.chip.common.request.Pin2PinQuestionRequest;
import com.babata.chip.repository.entity.SessionDO;
import com.babata.chip.repository.Pin2PinAgentRequestRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Pin2PinAgentFacadeServiceTest {

    private final Pin2PinWorkspaceService workspaceService = mock(Pin2PinWorkspaceService.class);
    private final Pin2PinSourceService sourceService = mock(Pin2PinSourceService.class);
    private final ChipQaService qaService = mock(ChipQaService.class);
    private final ChipComparePipelineService compareService = mock(ChipComparePipelineService.class);
    private final Pin2PinAgentRequestRepository requestRepository = mock(Pin2PinAgentRequestRepository.class);
    private final Pin2PinAgentFacadeService service = new Pin2PinAgentFacadeService(
            workspaceService,
            sourceService,
            qaService,
            compareService,
            requestRepository
    );

    @Test
    void supportsGeneralAgentQuestionsWithoutUploadedSources() throws Exception {
        SessionDO workspace = new SessionDO();
        workspace.setId(42L);
        when(workspaceService.requireAuthorizedSession("ws_1", 7)).thenReturn(workspace);
        when(sourceService.resolveUsableSources("ws_1", 7, List.of())).thenReturn(List.of());
        when(requestRepository.claim("req_1", "ws_1", 7, "question")).thenReturn(true);
        SseEmitter emitter = new SseEmitter();

        service.ask(
                "ws_1",
                new Pin2PinQuestionRequest("req_1", "解释 Pin2Pin", List.of(), "zh", "deepseek-v4-flash"),
                userContext(7),
                emitter
        );

        ArgumentCaptor<ChipQaRequest> request = ArgumentCaptor.forClass(ChipQaRequest.class);
        verify(qaService).askWithStream(org.mockito.ArgumentMatchers.eq(emitter), request.capture(),
                org.mockito.ArgumentMatchers.any(UserContext.class));
        assertThat(request.getValue().getQuestion()).isEqualTo("解释 Pin2Pin");
        assertThat(request.getValue().getSessionId()).isEqualTo(42L);
        assertThat(request.getValue().getFileList()).isEmpty();
        verify(requestRepository).complete("req_1", 7);
    }

    @Test
    void requiresTwoAuthorizedSourcesForAComparison() {
        when(sourceService.resolveUsableSources("ws_1", 7, List.of())).thenReturn(List.of());

        assertThatThrownBy(() -> service.compare(
                "ws_1",
                new Pin2PinCompareRequest("req_1", "对比", List.of(), "zh", "deepseek-v4-flash"),
                userContext(7),
                new SseEmitter()
        ))
                .isInstanceOf(Pin2PinAgentFacadeService.InvalidAgentRequestException.class)
                .hasMessage("comparison_requires_two_sources");
    }

    @Test
    void rejectsADuplicateRequestBeforeBillingOrAgentExecution() {
        SessionDO workspace = new SessionDO();
        workspace.setId(42L);
        when(workspaceService.requireAuthorizedSession("ws_1", 7)).thenReturn(workspace);
        when(sourceService.resolveUsableSources("ws_1", 7, List.of())).thenReturn(List.of());
        when(requestRepository.claim("req_duplicate", "ws_1", 7, "question")).thenReturn(false);

        assertThatThrownBy(() -> service.ask(
                "ws_1",
                new Pin2PinQuestionRequest("req_duplicate", "问题", List.of(), "zh", "deepseek-v4-flash"),
                userContext(7),
                new SseEmitter()
        ))
                .isInstanceOf(Pin2PinAgentFacadeService.InvalidAgentRequestException.class)
                .hasMessage("request_id_duplicate");
    }

    private UserContext userContext(int userId) {
        UserContext context = new UserContext();
        context.setUserid(userId);
        context.setAuthority((byte) 3);
        context.setLoginFlag(true);
        return context;
    }
}
