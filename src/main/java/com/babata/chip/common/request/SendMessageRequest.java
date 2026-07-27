package com.babata.chip.common.request;

public class SendMessageRequest {
    private String receiverAgentName;
    private String content;

    public String getReceiverAgentName() { return receiverAgentName; }
    public void setReceiverAgentName(String receiverAgentName) { this.receiverAgentName = receiverAgentName; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
