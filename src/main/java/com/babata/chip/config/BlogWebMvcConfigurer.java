package com.babata.chip.config;

import com.babata.chip.interceptor.AgentAuthHandlerInterceptor;
import com.babata.chip.interceptor.AgentRateLimitHandlerInterceptor;
import com.babata.chip.interceptor.GlobalHandlerInterceptor;
import com.babata.chip.interceptor.LoginHandlerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// @EnableWebMvc 万恶之源！
@Configuration
public class BlogWebMvcConfigurer implements WebMvcConfigurer {
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Vite build uses absolute /pin2pin-v2/assets/*; map it onto classpath static files.
        registry.addResourceHandler("/pin2pin-v2/**")
                .addResourceLocations("classpath:/static/pin2pin-v2/");
    }

    @Bean
    GlobalHandlerInterceptor getGlobalInterceptor() {
        return new GlobalHandlerInterceptor();
    }

    @Bean
    LoginHandlerInterceptor getLoginInterceptor() {
        return new LoginHandlerInterceptor();
    }

    @Bean
    AgentAuthHandlerInterceptor getAgentAuthInterceptor() {
        return new AgentAuthHandlerInterceptor();
    }

    @Bean
    AgentRateLimitHandlerInterceptor getAgentRateLimitInterceptor() {
        return new AgentRateLimitHandlerInterceptor();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 全局拦截器
        registry.addInterceptor(getGlobalInterceptor()).addPathPatterns("/**").excludePathPatterns("/static/**");
        // 登录拦截器
        registry.addInterceptor(getLoginInterceptor()).addPathPatterns("/manage", "/dashboard", "/album", "/video", "api/**", "/api/**/**",
                        "/api/**/**/**", "/files/private/**", "/article/add", "/article/*/*/edit", "/admin/**", "/admin/add",
                        "/admin/*/edit", "/chip/compare", "/api/chip/**", "/chat", "/ai/chat", "/study", "/chip/**")
                .excludePathPatterns("/api/admin/authentication", "/api/article/retrieval", "/api/files/public", "/api/comment",
                        "/api/video", "/api/article/**", "/api/payment/alipay/notify", "/api/register/send-verification-code",
                        "/api/register/verify-code", "/api/register", "/chip/compare/landing",
                        "/auth/pin2pin/handoff",
                        // Agent API 使用 Bearer API Key，不走人类 session 登录
                        "/api/v1/**");

        // Agent 鉴权拦截器：保护 /api/v1 下除公开端点外的所有接口
        registry.addInterceptor(getAgentAuthInterceptor())
                .addPathPatterns("/api/v1/**")
                .excludePathPatterns(
                        "/api/v1/agents/register",
                        "/api/v1/agents/verify-identity",
                        "/api/v1/owners/claim/send-code",
                        "/api/v1/owners/claim/confirm",
                        "/skill.md"
                );

        registry.addInterceptor(getAgentRateLimitInterceptor())
                .addPathPatterns("/api/v1/**");
    }
}
