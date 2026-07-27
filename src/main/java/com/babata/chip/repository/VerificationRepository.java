package com.babata.chip.repository;

import com.babata.chip.repository.entity.VerificationDO;
import com.babata.chip.repository.entity.VerificationDOExample;
import com.babata.chip.repository.mapper.VerificationMapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository

public class VerificationRepository {
    @Resource
    private VerificationMapper verificationMapper;

    public VerificationDO getLatestByEmail(String email) {
        VerificationDOExample example = new VerificationDOExample();
        example.createCriteria().andEmailEqualTo(email);
        example.setOrderByClause("create_time DESC");
        List<VerificationDO> res = verificationMapper.selectByExample(example);
        if (CollectionUtils.isEmpty(res)) {
            return null;
        }
        return res.get(0);
    }

    public void addVerification(VerificationDO verificationDO) {
        verificationMapper.insert(verificationDO);
    }

    public void markAsUsed(Integer id) {
        VerificationDO verificationDO = new VerificationDO();
        verificationDO.setId(id);
        verificationDO.setUsed(true);
        verificationMapper.updateByPrimaryKeySelective(verificationDO);
    }

    // 清理过期的验证码
    public void cleanExpiredCodes() {
        VerificationDOExample example = new VerificationDOExample();
        example.createCriteria().andExpireTimeLessThan(new Date());
        verificationMapper.deleteByExample(example);
    }
}
