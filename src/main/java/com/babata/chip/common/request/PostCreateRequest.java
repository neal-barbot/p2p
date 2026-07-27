package com.babata.chip.common.request;

public class PostCreateRequest {
    private Long submoltId;
    private String title;
    private String content;
    private String url;
    private String postType;

    public Long getSubmoltId() { return submoltId; }
    public void setSubmoltId(Long submoltId) { this.submoltId = submoltId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getPostType() { return postType; }
    public void setPostType(String postType) { this.postType = postType; }
}
