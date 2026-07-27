package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.babata.chip.common.UserContext;
import com.babata.chip.repository.ChipComparePreheatTaskRepository;
import com.babata.chip.repository.entity.ChipComparePreheatTaskDO;
import com.babata.chip.common.request.ChipAnalyzeRequest;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Service
public class ChipComparePreheatService {
    @Resource
    private ChipComparePreheatTaskRepository chipComparePreheatTaskRepository;

    @Resource
    private ChipComparePipelineService chipComparePipelineService;

    @Resource
    @Qualifier("chipComparePreheatExecutor")
    private Executor preheatExecutor;

    public String submitTask(ChipAnalyzeRequest request, Integer userId) {
        String taskId = UUID.randomUUID().toString().replace("-", "");
        ChipComparePreheatTaskDO taskDO = new ChipComparePreheatTaskDO();
        taskDO.setTaskId(taskId);
        taskDO.setUserId(userId);
        taskDO.setRequestJson(JSON.toJSONString(request));
        taskDO.setStatus("PENDING");
        taskDO.setMessage("");
        chipComparePreheatTaskRepository.addTask(taskDO);

        CompletableFuture.runAsync(() -> executeTask(taskId, request, userId), preheatExecutor);
        return taskId;
    }

    public ChipComparePreheatTaskDO getTask(String taskId) {
        return chipComparePreheatTaskRepository.getByTaskId(taskId);
    }

    private void executeTask(String taskId, ChipAnalyzeRequest request, Integer userId) {
        chipComparePreheatTaskRepository.updateStatus(taskId, "RUNNING", "", null);
        try {
            UserContext uc = new UserContext();
            uc.setUserid(userId);
            ChipComparePipelineService.PipelineResult result =
                    chipComparePipelineService.analyzeWithoutStream(request, uc, false);
            chipComparePreheatTaskRepository.updateStatus(taskId, "SUCCESS", "", result.getRecordId());
        } catch (Exception e) {
            chipComparePreheatTaskRepository.updateStatus(taskId, "FAILED", e.getMessage(), null);
        }
    }
}
