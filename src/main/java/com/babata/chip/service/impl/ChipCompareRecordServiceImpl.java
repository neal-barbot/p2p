package com.babata.chip.service.impl;

import com.babata.chip.repository.ChipCompareRecordRepository;
import com.babata.chip.service.ChipCompareRecordService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

@Service
public class ChipCompareRecordServiceImpl implements ChipCompareRecordService {

    @Resource
    private ChipCompareRecordRepository chipCompareRecordRepository;

    @Override
    public long getValidRecordCountByUserId(Integer userId) {
        return chipCompareRecordRepository.getValidRecordCountByUserId(userId);
    }
}
