package com.babata.chip.repository.entity;

import java.util.Date;

public class Pin2PinHandoffDO {
    private Long id;
    private String codeHash;
    private Integer userId;
    private String workspaceUuid;
    private Date expiresAt;
    private Date consumedAt;
    private Date createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCodeHash() { return codeHash; }
    public void setCodeHash(String codeHash) { this.codeHash = codeHash; }
    public Integer getUserId() { return userId; }
    public void setUserId(Integer userId) { this.userId = userId; }
    public String getWorkspaceUuid() { return workspaceUuid; }
    public void setWorkspaceUuid(String workspaceUuid) { this.workspaceUuid = workspaceUuid; }
    public Date getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Date expiresAt) { this.expiresAt = expiresAt; }
    public Date getConsumedAt() { return consumedAt; }
    public void setConsumedAt(Date consumedAt) { this.consumedAt = consumedAt; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
}
