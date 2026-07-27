package com.babata.chip.common.dto;

public class PdfParsedContentDTO {
    private String markdownWithAnchors;
    private String contentListJson;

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
}
