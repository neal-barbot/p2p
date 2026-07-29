package com.babata.chip.controller.rest;

import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import com.babata.chip.repository.MessageRepository;
import com.babata.chip.repository.Pin2PinSourceRepository;
import com.babata.chip.repository.SessionRepository;
import com.babata.chip.repository.entity.MessageDO;
import com.babata.chip.repository.entity.SessionDO;
import com.babata.chip.service.Pin2PinWorkspaceService;
import com.babata.chip.service.Pin2PinAgentFacadeService;
import com.babata.chip.service.Pin2PinSourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class Pin2PinWorkspaceRestControllerTest {
    private SessionRepository sessionRepository;
    private MessageRepository messageRepository;
    private Pin2PinSourceRepository sourceRepository;
    private Pin2PinSourceService sourceService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        sessionRepository = mock(SessionRepository.class);
        messageRepository = mock(MessageRepository.class);
        sourceRepository = mock(Pin2PinSourceRepository.class);
        Pin2PinWorkspaceService service = new Pin2PinWorkspaceService(
                sessionRepository,
                messageRepository,
                sourceRepository
        );
        when(sourceRepository.listAuthorized("ws_nssine", 7)).thenReturn(List.of());
        sourceService = mock(Pin2PinSourceService.class);
        Pin2PinAgentFacadeService agentService = mock(Pin2PinAgentFacadeService.class);
        mvc = MockMvcBuilders.standaloneSetup(
                        new Pin2PinWorkspaceRestController(service, sourceService, agentService, Runnable::run)
                )
                .setControllerAdvice(new Pin2PinWorkspaceRestExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        UserCache.setUserContext(null);
    }

    @Test
    void ownerLoadsWorkspaceSnapshotByStableId() throws Exception {
        SessionDO workspace = workspace(41L, 7L, "ws_nssine", "NS800RT replacement study");
        MessageDO message = message(91L, 41L, "assistant", "已锁定两个 Parse Revision。");
        when(sessionRepository.getSessionByUuid("ws_nssine")).thenReturn(workspace);
        when(messageRepository.getSessionMessages(41L)).thenReturn(List.of(message));

        authenticate(7);

        mvc.perform(get("/api/pin2pin/v2/workspaces/ws_nssine"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contractVersion").value("2026-07-28"))
                .andExpect(jsonPath("$.workspace.id").value("ws_nssine"))
                .andExpect(jsonPath("$.workspace.sessionId").value(41))
                .andExpect(jsonPath("$.workspace.title").value("NS800RT replacement study"))
                .andExpect(jsonPath("$.workspace.sourceIds").isArray())
                .andExpect(jsonPath("$.sources").isArray())
                .andExpect(jsonPath("$.messages[0].id").value("msg_91"))
                .andExpect(jsonPath("$.messages[0].role").value("assistant"))
                .andExpect(jsonPath("$.reportArtifacts").isArray());
    }

    @Test
    void nonOwnerCannotLoadWorkspaceSnapshot() throws Exception {
        when(sessionRepository.getSessionByUuid("ws_nssine"))
                .thenReturn(workspace(41L, 7L, "ws_nssine", "Private study"));

        authenticate(8);

        mvc.perform(get("/api/pin2pin/v2/workspaces/ws_nssine"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("workspace_forbidden"));
    }

    @Test
    void anonymousRequestReceivesUnauthorizedJson() throws Exception {
        mvc.perform(get("/api/pin2pin/v2/workspaces/ws_nssine"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("authentication_required"));
    }

    @Test
    void ownerCanDeleteAuthorizedSource() throws Exception {
        authenticate(7);
        doNothing().when(sourceService).delete("ws_nssine", 7, "src_17");

        mvc.perform(delete("/api/pin2pin/v2/workspaces/ws_nssine/sources/src_17"))
                .andExpect(status().isNoContent());

        verify(sourceService).delete("ws_nssine", 7, "src_17");
    }

    @Test
    void deleteReturnsForbiddenWhenSourceIsMissing() throws Exception {
        authenticate(7);
        doThrow(new Pin2PinSourceService.SourceForbiddenException())
                .when(sourceService).delete("ws_nssine", 7, "src_missing");

        mvc.perform(delete("/api/pin2pin/v2/workspaces/ws_nssine/sources/src_missing"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("source_forbidden"));
    }

    private static SessionDO workspace(Long id, Long userId, String uuid, String title) {
        SessionDO workspace = new SessionDO();
        workspace.setId(id);
        workspace.setUserId(userId);
        workspace.setUuid(uuid);
        workspace.setTitle(title);
        return workspace;
    }

    private static MessageDO message(Long id, Long sessionId, String role, String content) {
        MessageDO message = new MessageDO();
        message.setId(id);
        message.setSessionId(sessionId);
        message.setRole(role);
        message.setContent(content);
        return message;
    }

    private static void authenticate(int userId) {
        UserContext context = new UserContext();
        context.setUserid(userId);
        context.setAuthority((byte) 3);
        context.setLoginFlag(true);
        UserCache.setUserContext(context);
    }
}
