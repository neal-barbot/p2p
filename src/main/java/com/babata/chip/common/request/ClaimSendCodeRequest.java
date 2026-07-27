package com.babata.chip.common.request;

public class ClaimSendCodeRequest {
    private String claimCode;
    private String email;

    public String getClaimCode() {
        return claimCode;
    }

    public void setClaimCode(String claimCode) {
        this.claimCode = claimCode;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }
}
