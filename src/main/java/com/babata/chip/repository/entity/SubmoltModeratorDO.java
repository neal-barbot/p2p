package com.babata.chip.repository.entity;

import java.util.Date;

public class SubmoltModeratorDO {
    private Long id;
    private Long submoltId;
    private Long agentId;
    private String role;
    private Date createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getSubmoltId() { return submoltId; }
    public void setSubmoltId(Long submoltId) { this.submoltId = submoltId; }
    public Long getAgentId() { return agentId; }
    public void setAgentId(Long agentId) { this.agentId = agentId; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
}
