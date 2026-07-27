package com.babata.chip.repository;

import com.babata.chip.repository.entity.ChipComparePreheatTaskDO;
import com.babata.chip.repository.mapper.ChipComparePreheatTaskMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

@Repository
public class ChipComparePreheatTaskRepository {
    @Resource
    private ChipComparePreheatTaskMapper chipComparePreheatTaskMapper;

    public void addTask(ChipComparePreheatTaskDO taskDO) {
        chipComparePreheatTaskMapper.insert(taskDO);
    }

    public ChipComparePreheatTaskDO getByTaskId(String taskId) {
        return chipComparePreheatTaskMapper.getByTaskId(taskId);
    }

    public void updateStatus(String taskId, String status, String message, Integer recordId) {
        chipComparePreheatTaskMapper.updateStatus(taskId, status, message, recordId);
    }
}
