package com.babata.chip.repository;

import com.babata.chip.repository.entity.QaDailyQuotaDO;
import com.babata.chip.repository.mapper.QaDailyQuotaMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.Date;

@Repository
public class QaDailyQuotaRepository {
    @Resource
    private QaDailyQuotaMapper qaDailyQuotaMapper;

    public QaDailyQuotaDO getByUserAndDate(Integer userId, Date quotaDate) {
        return qaDailyQuotaMapper.selectByUserAndDate(userId, quotaDate);
    }

    public void insert(QaDailyQuotaDO quotaDO) {
        qaDailyQuotaMapper.insert(quotaDO);
    }

    public void updateUsedCount(QaDailyQuotaDO quotaDO) {
        qaDailyQuotaMapper.updateUsedCount(quotaDO);
    }
}
