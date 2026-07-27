package com.babata.chip.converter;

import com.babata.chip.common.dto.ChipCompareTraceDTO;
import com.babata.chip.repository.entity.ChipCompareTraceDO;
import org.springframework.beans.BeanUtils;

import java.util.ArrayList;
import java.util.List;

public class ChipCompareTraceConverter {
    public static List<ChipCompareTraceDTO> toDtoList(List<ChipCompareTraceDO> traces) {
        List<ChipCompareTraceDTO> list = new ArrayList<>();
        if (traces == null) {
            return list;
        }
        for (ChipCompareTraceDO trace : traces) {
            ChipCompareTraceDTO dto = new ChipCompareTraceDTO();
            BeanUtils.copyProperties(trace, dto);
            list.add(dto);
        }
        return list;
    }
}
