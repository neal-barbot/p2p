package com.babata.chip.common;

public class AgentCache {
    private static final ThreadLocal<AgentContext> LOCAL = new ThreadLocal<>();

    public static AgentContext getAgentContext() {
        return LOCAL.get();
    }

    public static void setAgentContext(AgentContext context) {
        LOCAL.set(context);
    }

    public static void clear() {
        LOCAL.remove();
    }
}
