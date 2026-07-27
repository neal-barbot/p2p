package com.babata.chip.converter;

import com.babata.chip.common.dto.PaymentOrderDTO;
import com.babata.chip.repository.entity.PaymentOrderDO;
import com.babata.chip.util.DateUtil;
import org.apache.commons.collections.CollectionUtils;

import java.util.ArrayList;
import java.util.List;

public class PaymentOrderConverter {

    public static List<PaymentOrderDTO> convert2PaymentOrderDTOList(List<PaymentOrderDO> orderDOList) {
        if (CollectionUtils.isEmpty(orderDOList)) {
            return new ArrayList<>();
        }
        List<PaymentOrderDTO> res = new ArrayList<>();
        for (PaymentOrderDO orderDO : orderDOList) {
            PaymentOrderDTO paymentOrderDTO = new PaymentOrderDTO();
            paymentOrderDTO.setOrderId(orderDO.getOrderId());
            paymentOrderDTO.setProductName(orderDO.getProductName());
            paymentOrderDTO.setStatus(orderDO.getStatus());
            paymentOrderDTO.setAmount(orderDO.getAmount());
            paymentOrderDTO.setCreateTime(DateUtil.getDateString(orderDO.getCreateTime()));
            res.add(paymentOrderDTO);
        }
        return res;
    }

}
