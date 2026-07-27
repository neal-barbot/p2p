package com.babata.chip.repository.entity;

import java.math.BigDecimal;
import java.util.Date;

public class ChipCompareTraceDO {
    private Long id;
    private Integer recordId;
    private String paramName;
    private String paramCategory;
    private String chipsTrace;
    private String diffLevel;
    private String diffNote;
    private Byte verifyStatus;
    private BigDecimal confidence;
    private Date createTime;
    private Date modifyTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Integer getRecordId() {
        return recordId;
    }

    public void setRecordId(Integer recordId) {
        this.recordId = recordId;
    }

    public String getParamName() {
        return paramName;
    }

    public void setParamName(String paramName) {
        this.paramName = paramName;
    }

    public String getParamCategory() {
        return paramCategory;
    }

    public void setParamCategory(String paramCategory) {
        this.paramCategory = paramCategory;
    }

    public String getChipsTrace() {
        return chipsTrace;
    }

    public void setChipsTrace(String chipsTrace) {
        this.chipsTrace = chipsTrace;
    }

    public String getDiffLevel() {
        return diffLevel;
    }

    public void setDiffLevel(String diffLevel) {
        this.diffLevel = diffLevel;
    }

    public String getDiffNote() {
        return diffNote;
    }

    public void setDiffNote(String diffNote) {
        this.diffNote = diffNote;
    }

    public Byte getVerifyStatus() {
        return verifyStatus;
    }

    public void setVerifyStatus(Byte verifyStatus) {
        this.verifyStatus = verifyStatus;
    }

    public BigDecimal getConfidence() {
        return confidence;
    }

    public void setConfidence(BigDecimal confidence) {
        this.confidence = confidence;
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
