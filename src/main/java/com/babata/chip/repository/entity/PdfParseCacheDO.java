package com.babata.chip.repository.entity;

import java.util.Date;

public class PdfParseCacheDO {
    private Long id;
    private String fileMd5;
    private String fileName;
    private String chipPartNumber;
    private String mineruTaskId;
    private String markdownWithAnchors;
    private String contentListJson;
    private Byte status;
    private Date createTime;
    private Date modifyTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFileMd5() {
        return fileMd5;
    }

    public void setFileMd5(String fileMd5) {
        this.fileMd5 = fileMd5;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getChipPartNumber() {
        return chipPartNumber;
    }

    public void setChipPartNumber(String chipPartNumber) {
        this.chipPartNumber = chipPartNumber;
    }

    public String getMineruTaskId() {
        return mineruTaskId;
    }

    public void setMineruTaskId(String mineruTaskId) {
        this.mineruTaskId = mineruTaskId;
    }

    public String getMarkdownWithAnchors() {
        return markdownWithAnchors;
    }

    public void setMarkdownWithAnchors(String markdownWithAnchors) {
        this.markdownWithAnchors = markdownWithAnchors;
    }

    public String getContentListJson() {
        return contentListJson;
    }

    public void setContentListJson(String contentListJson) {
        this.contentListJson = contentListJson;
    }

    public Byte getStatus() {
        return status;
    }

    public void setStatus(Byte status) {
        this.status = status;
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
