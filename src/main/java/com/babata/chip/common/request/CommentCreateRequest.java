package com.babata.chip.common.request;

public class CommentCreateRequest {
    private Long parentId;
    private String content;

    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
