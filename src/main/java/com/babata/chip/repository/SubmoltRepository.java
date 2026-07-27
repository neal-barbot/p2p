package com.babata.chip.repository;

import com.babata.chip.repository.entity.SubmoltDO;
import com.babata.chip.repository.mapper.SubmoltMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public class SubmoltRepository {

    @Resource
    private SubmoltMapper submoltMapper;

    public void addSubmolt(SubmoltDO submoltDO) {
        submoltMapper.insert(submoltDO);
    }

    public SubmoltDO getById(Long id) {
        return submoltMapper.selectById(id);
    }

    public SubmoltDO getByName(String name) {
        return submoltMapper.selectByName(name);
    }

    public List<SubmoltDO> listAll() {
        return submoltMapper.listAll();
    }

    public int updateSubscriberCount(Long id, Integer delta, Date now) {
        return submoltMapper.updateSubscriberCount(id, delta, now);
    }

    public int updatePostCount(Long id, Integer delta, Date now) {
        return submoltMapper.updatePostCount(id, delta, now);
    }
}
