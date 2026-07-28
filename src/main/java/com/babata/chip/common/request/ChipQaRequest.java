package com.babata.chip.common.request;

import java.util.List;

public class ChipQaRequest {
    private String question;
    private Long sessionId;
    private List<String> fileList;
    private List<String> chipPartNumberList;
    private List<String> parseRevisionIdList;
    private String language;
    private String modelName;

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public Long getSessionId() {
        return sessionId;
    }

    public void setSessionId(Long sessionId) {
        this.sessionId = sessionId;
    }

    public List<String> getFileList() {
        return fileList;
    }

    public void setFileList(List<String> fileList) {
        this.fileList = fileList;
    }

    public List<String> getChipPartNumberList() {
        return chipPartNumberList;
    }

    public void setChipPartNumberList(List<String> chipPartNumberList) {
        this.chipPartNumberList = chipPartNumberList;
    }

    public List<String> getParseRevisionIdList() {
        return parseRevisionIdList;
    }

    public void setParseRevisionIdList(List<String> parseRevisionIdList) {
        this.parseRevisionIdList = parseRevisionIdList;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }
}
