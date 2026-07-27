package com.babata.chip.common.dto;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class PaymentOrderDTO {
    private String orderId;
    private BigDecimal amount;
    private String productName;
    private byte status;
    private String createTime;
}
