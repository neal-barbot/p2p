package com.babata.chip.interceptor;


import com.babata.chip.common.UserCache;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;

@Component
public class LoginHandlerInterceptor implements HandlerInterceptor {
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!UserCache.getUserContext().getLoginFlag() || UserCache.getUserContext().getUserid() == null) {
            if (request.getRequestURI().startsWith("/api/pin2pin/v2/")) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.setContentType("application/json");
                response.getWriter().write("""
                        {"code":"authentication_required","message":"请先登录后再打开 Workspace。"}
                        """.trim());
                return false;
            }
            String redirectTarget = request.getRequestURI();
            if (request.getQueryString() != null) {
                redirectTarget += "?" + request.getQueryString();
            }
            response.sendRedirect("/login?redirect_url="
                    + URLEncoder.encode(redirectTarget, StandardCharsets.UTF_8));
            return false;
        }
        return HandlerInterceptor.super.preHandle(request, response, handler);
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler, ModelAndView modelAndView) throws Exception {
        HandlerInterceptor.super.postHandle(request, response, handler, modelAndView);
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        HandlerInterceptor.super.afterCompletion(request, response, handler, ex);
    }
}
