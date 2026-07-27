package com.babata.chip.repository;

import com.babata.chip.repository.entity.ChipCompareTraceDO;
import com.babata.chip.repository.mapper.ChipCompareTraceMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

@Repository
public class ChipCompareTraceRepository {
    @Resource
    private ChipCompareTraceMapper chipCompareTraceMapper;

    @Transactional(rollbackFor = Exception.class)
    public void replaceByRecordId(Integer recordId, List<ChipCompareTraceDO> traces) {
        chipCompareTraceMapper.deleteByRecordId(recordId);
        if (traces == null) {
            return;
        }
        for (ChipCompareTraceDO trace : traces) {
            trace.setRecordId(recordId);
            chipCompareTraceMapper.insert(trace);
        }
    }

    public List<ChipCompareTraceDO> listByRecordId(Integer recordId) {
        if (recordId == null) {
            return Collections.emptyList();
        }
        return chipCompareTraceMapper.listByRecordId(recordId);
    }

    public ChipCompareTraceDO getById(Long id) {
        if (id == null) {
            return null;
        }
        return chipCompareTraceMapper.getById(id);
    }

    public int updateDiffNote(Long traceId, String note) {
        return chipCompareTraceMapper.updateDiffNote(traceId, note);
    }
}
