package com.babata.chip.repository.model;

import java.util.Date;

public class Pin2PinSourceRecord {
    private String id;
    private String workspaceId;
    private Long userId;
    private String originalFileName;
    private String storageKey;
    private String fileMd5;
    private String chipPartNumber;
    private Long sizeBytes;
    private String status;
    private String parseRevisionId;
    private Boolean evidenceUsable;
    private String warningCode;
    private String errorCode;
    private Date createTime;
    private Date modifyTime;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getWorkspaceId() {
        return workspaceId;
    }

    public void setWorkspaceId(String workspaceId) {
        this.workspaceId = workspaceId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getOriginalFileName() {
        return originalFileName;
    }

    public void setOriginalFileName(String originalFileName) {
        this.originalFileName = originalFileName;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getFileMd5() {
        return fileMd5;
    }

    public void setFileMd5(String fileMd5) {
        this.fileMd5 = fileMd5;
    }

    public String getChipPartNumber() {
        return chipPartNumber;
    }

    public void setChipPartNumber(String chipPartNumber) {
        this.chipPartNumber = chipPartNumber;
    }

    public Long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(Long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getParseRevisionId() {
        return parseRevisionId;
    }

    public void setParseRevisionId(String parseRevisionId) {
        this.parseRevisionId = parseRevisionId;
    }

    public Boolean getEvidenceUsable() {
        return evidenceUsable;
    }

    public void setEvidenceUsable(Boolean evidenceUsable) {
        this.evidenceUsable = evidenceUsable;
    }

    public String getWarningCode() {
        return warningCode;
    }

    public void setWarningCode(String warningCode) {
        this.warningCode = warningCode;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public Date getModifyTime() {
        return modifyTime;
    }

    public void setModifyTime(Date modifyTime) {
        this.modifyTime = modifyTime;
    }
}
