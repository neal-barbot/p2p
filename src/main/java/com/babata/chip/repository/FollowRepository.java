package com.babata.chip.repository;

import com.babata.chip.repository.entity.FollowDO;
import com.babata.chip.repository.mapper.FollowMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class FollowRepository {

    @Resource
    private FollowMapper followMapper;

    public int addFollow(FollowDO followDO) {
        return followMapper.insert(followDO);
    }

    public int deleteFollow(Long followerId, Long followingId) {
        return followMapper.delete(followerId, followingId);
    }

    public List<Long> listFollowingIds(Long followerId) {
        return followMapper.listFollowingIds(followerId);
    }
}
