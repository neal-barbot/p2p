package com.babata.chip.repository;

import com.babata.chip.repository.entity.DeveloperAppDO;
import com.babata.chip.repository.mapper.DeveloperAppMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class DeveloperAppRepository {

    @Resource
    private DeveloperAppMapper appMapper;

    public void add(DeveloperAppDO appDO) {
        appMapper.insert(appDO);
    }

    public DeveloperAppDO getById(Long id) {
        return appMapper.selectById(id);
    }

    public DeveloperAppDO getByAppKey(String appKey) {
        return appMapper.selectByAppKey(appKey);
    }

    public List<DeveloperAppDO> listByOwner(Long ownerId) {
        return appMapper.listByOwner(ownerId);
    }
}
