package com.babata.chip.interceptor;

import com.babata.chip.repository.VisitorRepository;
import net.dreamlu.mica.ip2region.core.Ip2regionSearcher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalHandlerInterceptorTest {
    @AfterEach
    void tearDown() {
        com.babata.chip.common.UserCache.setUserContext(null);
    }

    @Test
    void anonymousConsumerHandoffDoesNotCreateSessionBeforeCodeValidation() throws Exception {
        GlobalHandlerInterceptor interceptor = new GlobalHandlerInterceptor();
        Ip2regionSearcher searcher = mock(Ip2regionSearcher.class);
        when(searcher.getAddress(org.mockito.ArgumentMatchers.anyString())).thenReturn("local");
        ReflectionTestUtils.setField(interceptor, "ip2regionSearcher", searcher);
        ReflectionTestUtils.setField(interceptor, "visitorRepository", mock(VisitorRepository.class));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/auth/pin2pin/handoff");

        assertThat(interceptor.preHandle(request, new MockHttpServletResponse(), new Object())).isTrue();

        assertThat(request.getSession(false)).isNull();
    }
}
