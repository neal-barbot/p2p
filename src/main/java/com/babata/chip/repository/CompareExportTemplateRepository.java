package com.babata.chip.repository;

import com.babata.chip.repository.entity.CompareExportTemplateDO;
import com.babata.chip.repository.mapper.CompareExportTemplateMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class CompareExportTemplateRepository {
    @Resource
    private CompareExportTemplateMapper compareExportTemplateMapper;

    public CompareExportTemplateDO getById(Integer id) {
        return compareExportTemplateMapper.getById(id);
    }

    public List<CompareExportTemplateDO> listForUser(Integer userId) {
        return compareExportTemplateMapper.listForUser(userId);
    }
}
