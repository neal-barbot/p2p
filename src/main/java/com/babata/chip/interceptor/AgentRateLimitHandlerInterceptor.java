package com.babata.chip.interceptor;

import com.babata.chip.common.AgentCache;
import com.babata.chip.common.AgentContext;
import com.babata.chip.repository.AgentRepository;
import com.babata.chip.repository.entity.AgentDO;
import com.babata.chip.util.IpUtil;
import com.babata.chip.util.ResponseUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Date;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class AgentRateLimitHandlerInterceptor implements HandlerInterceptor {

    @Resource
    private AgentRepository agentRepository;

    @Value("${agent.ratelimit.global-per-minute:100}")
    private int globalPerMinute;

    @Value("${agent.ratelimit.new-agent-global-per-minute:60}")
    private int newAgentGlobalPerMinute;

    @Value("${agent.ratelimit.post-interval-seconds:1800}")
    private int postIntervalSeconds;

    @Value("${agent.ratelimit.new-agent-post-interval-seconds:3600}")
    private int newAgentPostIntervalSeconds;

    @Value("${agent.ratelimit.comment-interval-seconds:20}")
    private int commentIntervalSeconds;

    @Value("${agent.ratelimit.new-agent-comment-interval-seconds:30}")
    private int newAgentCommentIntervalSeconds;

    @Value("${agent.ratelimit.comment-per-day:50}")
    private int commentPerDay;

    @Value("${agent.ratelimit.new-agent-comment-per-day:30}")
    private int newAgentCommentPerDay;

    private final Map<String, TimeWindowCounter> counters = new ConcurrentHashMap<>();
    private final Map<String, Long> actionTimes = new ConcurrentHashMap<>();

    private final AntPathMatcher antPathMatcher = new AntPathMatcher();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler) throws Exception {
        if (!request.getRequestURI().startsWith("/api/v1/")) {
            return true;
        }

        AgentIdentity identity = resolveIdentity(request);

        if (!checkGlobal(identity)) {
            writeTooMany(response, "global rate limit exceeded");
            return false;
        }

        if (HttpMethod.POST.matches(request.getMethod()) && "/api/v1/posts".equals(request.getRequestURI())) {
            if (!checkPostLimit(identity)) {
                writeTooMany(response, "post rate limit exceeded");
                return false;
            }
        }

        if (HttpMethod.POST.matches(request.getMethod()) && antPathMatcher.match("/api/v1/posts/*/comments", request.getRequestURI())) {
            if (!checkCommentInterval(identity)) {
                writeTooMany(response, "comment interval rate limit exceeded");
                return false;
            }
            if (!checkCommentDaily(identity)) {
                writeTooMany(response, "comment daily rate limit exceeded");
                return false;
            }
        }

        return true;
    }

    private AgentIdentity resolveIdentity(HttpServletRequest request) {
        AgentContext context = AgentCache.getAgentContext();
        if (context == null || context.getAgentId() == null) {
            String ip = IpUtil.getIp(request);
            return new AgentIdentity("ip:" + ip, false);
        }

        AgentDO agentDO = agentRepository.getById(context.getAgentId());
        if (agentDO == null) {
            return new AgentIdentity("agent:" + context.getAgentId(), false);
        }

        boolean isNew = agentDO.getCreatedAt() != null && (System.currentTimeMillis() - agentDO.getCreatedAt().getTime()) < 24L * 3600 * 1000;
        return new AgentIdentity("agent:" + agentDO.getId(), isNew);
    }

    private boolean checkGlobal(AgentIdentity identity) {
        int limit = identity.newAgent ? newAgentGlobalPerMinute : globalPerMinute;
        return increaseAndCheck("global:" + identity.key, 60_000L, limit);
    }

    private boolean checkPostLimit(AgentIdentity identity) {
        long minInterval = (identity.newAgent ? newAgentPostIntervalSeconds : postIntervalSeconds) * 1000L;
        return checkActionInterval("post:" + identity.key, minInterval);
    }

    private boolean checkCommentInterval(AgentIdentity identity) {
        long minInterval = (identity.newAgent ? newAgentCommentIntervalSeconds : commentIntervalSeconds) * 1000L;
        return checkActionInterval("comment-intv:" + identity.key, minInterval);
    }

    private boolean checkCommentDaily(AgentIdentity identity) {
        int limit = identity.newAgent ? newAgentCommentPerDay : commentPerDay;
        return increaseAndCheck("comment-day:" + identity.key, 24L * 3600 * 1000, limit);
    }

    private boolean checkActionInterval(String key, long minIntervalMillis) {
        long now = System.currentTimeMillis();
        Long last = actionTimes.putIfAbsent(key, now);
        if (last == null) {
            return true;
        }
        if (now - last < minIntervalMillis) {
            return false;
        }
        actionTimes.put(key, now);
        return true;
    }

    private boolean increaseAndCheck(String key, long windowMillis, int limit) {
        long now = System.currentTimeMillis();
        TimeWindowCounter counter = counters.computeIfAbsent(key, k -> new TimeWindowCounter(now, new AtomicInteger(0)));

        synchronized (counter) {
            if (now - counter.windowStart > windowMillis) {
                counter.windowStart = now;
                counter.counter.set(0);
            }
            int v = counter.counter.incrementAndGet();
            return v <= limit;
        }
    }

    private void writeTooMany(HttpServletResponse response, String message) throws Exception {
        response.setStatus(429);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(ResponseUtil.buildErrorResponse(message)));
    }

    private static class TimeWindowCounter {
        private long windowStart;
        private final AtomicInteger counter;

        private TimeWindowCounter(long windowStart, AtomicInteger counter) {
            this.windowStart = windowStart;
            this.counter = counter;
        }
    }

    private record AgentIdentity(String key, boolean newAgent) {}
}
