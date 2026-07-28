package com.babata.chip.controller;

import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import com.babata.chip.interceptor.LoginHandlerInterceptor;
import com.babata.chip.repository.AdminRepository;
import com.babata.chip.repository.entity.AdminDO;
import com.babata.chip.repository.entity.Pin2PinHandoffDO;
import com.babata.chip.service.Pin2PinHandoffService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class Pin2PinHandoffControllerTest {
    private Pin2PinHandoffService handoffService;
    private AdminRepository adminRepository;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        handoffService = mock(Pin2PinHandoffService.class);
        adminRepository = mock(AdminRepository.class);
        mvc = MockMvcBuilders.standaloneSetup(new Pin2PinHandoffController(handoffService, adminRepository)).build();
    }

    @AfterEach
    void tearDown() {
        UserCache.setUserContext(null);
    }

    @Test
    void loggedInIssuerRedirectsToConfiguredAgentWithIssuedCode() throws Exception {
        loginAs(7);
        when(handoffService.issue(7, "ws_nssine")).thenReturn("a".repeat(64));
        when(handoffService.agentHandoffUrl("a".repeat(64)))
                .thenReturn("https://agent.example/auth/pin2pin/handoff?code=" + "a".repeat(64));

        mvc.perform(get("/chip/compare-v2/launch").param("workspaceId", "ws_nssine"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("https://agent.example/auth/pin2pin/handoff?code=" + "a".repeat(64)));

        verify(handoffService).issue(7, "ws_nssine");
    }

    @Test
    void consumerCreatesMainSiteSessionAndRedirectsToRecordedWorkspace() throws Exception {
        Pin2PinHandoffDO handoff = handoff(7, "ws_nssine");
        AdminDO admin = admin(7, "neal", "Neal", "M", (byte) 3);
        when(handoffService.consume("a".repeat(64))).thenReturn(Optional.of(handoff));
        when(adminRepository.getAdminById(7)).thenReturn(admin);

        MvcResult result = mvc.perform(get("/auth/pin2pin/handoff").param("code", "a".repeat(64)))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/chip/compare-v2?workspaceId=ws_nssine"))
                .andReturn();

        HttpSession session = result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        assertThat(session.getAttribute("userid")).isEqualTo(7);
        assertThat(session.getAttribute("username")).isEqualTo("neal");
        assertThat(session.getAttribute("nickname")).isEqualTo("Neal");
        assertThat(session.getAttribute("sex")).isEqualTo("M");
        assertThat(session.getAttribute("authority")).isEqualTo((byte) 3);
        assertThat(session.getMaxInactiveInterval()).isEqualTo(86_400);
    }

    @Test
    void invalidOrReusedCodeReturnsUnauthorizedWithoutCreatingSession() throws Exception {
        when(handoffService.consume("a".repeat(64))).thenReturn(Optional.empty());

        MvcResult result = mvc.perform(get("/auth/pin2pin/handoff").param("code", "a".repeat(64)))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("无效");
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void invalidWorkspaceIsRejectedBeforeIssuingCode() throws Exception {
        loginAs(7);

        mvc.perform(get("/chip/compare-v2/launch").param("workspaceId", "https://evil.example"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingLoginUsesTheExistingChipProtectedRouteRedirect() throws Exception {
        UserContext anonymous = new UserContext();
        anonymous.setLoginFlag(false);
        UserCache.setUserContext(anonymous);
        MockMvc protectedMvc = MockMvcBuilders.standaloneSetup(new Pin2PinHandoffController(handoffService, adminRepository))
                .addInterceptors(new LoginHandlerInterceptor())
                .build();

        protectedMvc.perform(get("/chip/compare-v2/launch?workspaceId=ws_nssine"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/login?redirect_url=%2Fchip%2Fcompare-v2%2Flaunch%3FworkspaceId%3Dws_nssine"));
    }

    @Test
    void missingAdminReturnsUnauthorizedWithoutCreatingSession() throws Exception {
        when(handoffService.consume("a".repeat(64))).thenReturn(Optional.of(handoff(7, "ws_nssine")));
        when(adminRepository.getAdminById(7)).thenReturn(null);

        MvcResult result = mvc.perform(get("/auth/pin2pin/handoff").param("code", "a".repeat(64)))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void consumerNeverUsesAnExternalDestinationFromHandoffData() throws Exception {
        when(handoffService.consume("a".repeat(64))).thenReturn(Optional.of(handoff(7, "https://evil.example")));
        when(adminRepository.getAdminById(7)).thenReturn(admin(7, "neal", "Neal", "M", (byte) 3));

        mvc.perform(get("/auth/pin2pin/handoff").param("code", "a".repeat(64)).param("returnUrl", "https://evil.example"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/chip/compare-v2"));
    }

    @Test
    void disabledHandoffRoleReturnsServiceUnavailable() throws Exception {
        loginAs(7);
        when(handoffService.issue(7, null)).thenThrow(new IllegalStateException("Pin2Pin handoff role must be issuer"));

        mvc.perform(get("/chip/compare-v2/launch"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void malformedOrDisabledConsumerHandoffReturnsUnauthorizedOrUnavailableWithoutSession() throws Exception {
        when(handoffService.consume("bad")).thenThrow(new IllegalArgumentException("invalid code"));
        MvcResult malformed = mvc.perform(get("/auth/pin2pin/handoff").param("code", "bad"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertThat(malformed.getRequest().getSession(false)).isNull();

        when(handoffService.consume("b".repeat(64))).thenThrow(new IllegalStateException("consumer disabled"));
        MvcResult disabled = mvc.perform(get("/auth/pin2pin/handoff").param("code", "b".repeat(64)))
                .andExpect(status().isServiceUnavailable())
                .andReturn();
        assertThat(disabled.getRequest().getSession(false)).isNull();
    }

    private static void loginAs(int userId) {
        UserContext context = new UserContext();
        context.setLoginFlag(true);
        context.setUserid(userId);
        UserCache.setUserContext(context);
    }

    private static Pin2PinHandoffDO handoff(int userId, String workspaceUuid) {
        Pin2PinHandoffDO handoff = new Pin2PinHandoffDO();
        handoff.setUserId(userId);
        handoff.setWorkspaceUuid(workspaceUuid);
        return handoff;
    }

    private static AdminDO admin(int id, String username, String nickname, String sex, byte authority) {
        AdminDO admin = new AdminDO();
        admin.setId(id);
        admin.setUsername(username);
        admin.setNickname(nickname);
        admin.setSex(sex);
        admin.setAuthority(authority);
        return admin;
    }
}
