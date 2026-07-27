package com.babata.chip.repository.entity;

import java.util.Date;

public class SubmoltSubscriptionDO {
    private Long id;
    private Long agentId;
    private Long submoltId;
    private Date createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getAgentId() { return agentId; }
    public void setAgentId(Long agentId) { this.agentId = agentId; }
    public Long getSubmoltId() { return submoltId; }
    public void setSubmoltId(Long submoltId) { this.submoltId = submoltId; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
}
