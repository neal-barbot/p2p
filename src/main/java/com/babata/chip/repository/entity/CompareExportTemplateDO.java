package com.babata.chip.repository.entity;

import java.util.Date;

public class CompareExportTemplateDO {
    private Integer id;
    private String templateName;
    private Integer userId;
    private String columnsConfig;
    private Byte includeTrace;
    private Byte includeNotes;
    private Date createTime;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getTemplateName() {
        return templateName;
    }

    public void setTemplateName(String templateName) {
        this.templateName = templateName;
    }

    public Integer getUserId() {
        return userId;
    }

    public void setUserId(Integer userId) {
        this.userId = userId;
    }

    public String getColumnsConfig() {
        return columnsConfig;
    }

    public void setColumnsConfig(String columnsConfig) {
        this.columnsConfig = columnsConfig;
    }

    public Byte getIncludeTrace() {
        return includeTrace;
    }

    public void setIncludeTrace(Byte includeTrace) {
        this.includeTrace = includeTrace;
    }

    public Byte getIncludeNotes() {
        return includeNotes;
    }

    public void setIncludeNotes(Byte includeNotes) {
        this.includeNotes = includeNotes;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }
}
