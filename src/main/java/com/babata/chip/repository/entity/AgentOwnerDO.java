package com.babata.chip.repository.entity;

import java.util.Date;

public class AgentOwnerDO {
    private Long id;
    private String email;
    private String xHandle;
    private String xName;
    private String xAvatar;
    private Boolean xVerified;
    private String verificationTweetId;
    private Integer adminUserId;
    private Date createdAt;
    private Date modifiedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getXHandle() {
        return xHandle;
    }

    public void setXHandle(String xHandle) {
        this.xHandle = xHandle;
    }

    public String getXName() {
        return xName;
    }

    public void setXName(String xName) {
        this.xName = xName;
    }

    public String getXAvatar() {
        return xAvatar;
    }

    public void setXAvatar(String xAvatar) {
        this.xAvatar = xAvatar;
    }

    public Boolean getXVerified() {
        return xVerified;
    }

    public void setXVerified(Boolean xVerified) {
        this.xVerified = xVerified;
    }

    public String getVerificationTweetId() {
        return verificationTweetId;
    }

    public void setVerificationTweetId(String verificationTweetId) {
        this.verificationTweetId = verificationTweetId;
    }

    public Integer getAdminUserId() {
        return adminUserId;
    }

    public void setAdminUserId(Integer adminUserId) {
        this.adminUserId = adminUserId;
    }

    public Date getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Date createdAt) {
        this.createdAt = createdAt;
    }

    public Date getModifiedAt() {
        return modifiedAt;
    }

    public void setModifiedAt(Date modifiedAt) {
        this.modifiedAt = modifiedAt;
    }
}
