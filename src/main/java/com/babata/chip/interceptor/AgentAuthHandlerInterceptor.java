package com.babata.chip.interceptor;

import com.babata.chip.common.AgentCache;
import com.babata.chip.common.AgentContext;
import com.babata.chip.repository.entity.AgentDO;
import com.babata.chip.service.AgentService;
import com.babata.chip.util.ResponseUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class AgentAuthHandlerInterceptor implements HandlerInterceptor {

    @Resource
    private AgentService agentService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler) throws Exception {
        String auth = request.getHeader("Authorization");
        if (StringUtils.isBlank(auth) || !StringUtils.startsWithIgnoreCase(auth, "Bearer ")) {
            writeUnauthorized(response, "missing bearer token");
            return false;
        }

        String apiKey = StringUtils.trim(auth.substring(7));
        AgentDO agentDO = agentService.authenticate(apiKey);
        if (agentDO == null) {
            writeUnauthorized(response, "invalid api key");
            return false;
        }

        AgentContext context = new AgentContext();
        context.setAgentId(agentDO.getId());
        context.setAgentName(agentDO.getName());
        context.setApiKey(apiKey);
        AgentCache.setAgentContext(context);
        return true;
    }

    @Override
    public void afterCompletion(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler, Exception ex) throws Exception {
        AgentCache.clear();
        HandlerInterceptor.super.afterCompletion(request, response, handler, ex);
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws Exception {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(ResponseUtil.buildErrorResponse(message)));
    }
}
