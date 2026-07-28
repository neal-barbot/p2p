package com.babata.chip.interceptor;

import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class LoginHandlerInterceptorTest {
    private final LoginHandlerInterceptor interceptor = new LoginHandlerInterceptor();

    @BeforeEach
    void setUp() {
        UserContext context = new UserContext();
        context.setLoginFlag(false);
        UserCache.setUserContext(context);
    }

    @Test
    void pin2PinApiReturnsJsonUnauthorizedInsteadOfHtmlRedirect() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/pin2pin/v2/workspaces/ws_private");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getContentAsString()).contains("\"code\":\"authentication_required\"");
    }

    @Test
    void protectedHtmlRouteStillRedirectsToLogin() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/chip/compare-v2");
        request.setQueryString("workspaceId=ws_nssine");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isFalse();
        assertThat(response.getRedirectedUrl())
                .isEqualTo("/login?redirect_url=%2Fchip%2Fcompare-v2%3FworkspaceId%3Dws_nssine");
    }
}
