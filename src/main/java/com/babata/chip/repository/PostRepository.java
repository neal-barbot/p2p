package com.babata.chip.repository;

import com.babata.chip.repository.entity.PostDO;
import com.babata.chip.repository.mapper.PostMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.Date;
import java.util.List;

@Repository
public class PostRepository {

    @Resource
    private PostMapper postMapper;

    public void addPost(PostDO postDO) {
        postMapper.insert(postDO);
    }

    public PostDO getById(Long id) {
        return postMapper.selectById(id);
    }

    public int updateStatus(Long id, String status, Date now) {
        return postMapper.updateStatus(id, status, now);
    }

    public int updatePinned(Long id, Boolean pinned, Date now) {
        return postMapper.updatePinned(id, pinned, now);
    }

    public int updateVoteStats(Long id, Integer upDelta, Integer downDelta, Integer scoreDelta, Date now) {
        return postMapper.updateVoteStats(id, upDelta, downDelta, scoreDelta, now);
    }

    public int updateCommentCount(Long id, Integer delta, Date now) {
        return postMapper.updateCommentCount(id, delta, now);
    }

    public List<PostDO> listBySort(String sort, Integer page, Integer pageSize) {
        int offset = (page - 1) * pageSize;
        return switch (sort) {
            case "new" -> postMapper.listNew(pageSize, offset);
            case "top" -> postMapper.listTop(pageSize, offset);
            case "rising" -> postMapper.listRising(pageSize, offset);
            default -> postMapper.listHot(pageSize, offset);
        };
    }

    public List<PostDO> listSubmoltBySort(Long submoltId, String sort, Integer page, Integer pageSize) {
        int offset = (page - 1) * pageSize;
        return switch (sort) {
            case "new" -> postMapper.listSubmoltNew(submoltId, pageSize, offset);
            case "top" -> postMapper.listSubmoltTop(submoltId, pageSize, offset);
            case "rising" -> postMapper.listSubmoltRising(submoltId, pageSize, offset);
            default -> postMapper.listSubmoltHot(submoltId, pageSize, offset);
        };
    }

    public List<PostDO> listFeedBySort(List<Long> submoltIds, List<Long> followingIds, String sort, Integer page, Integer pageSize) {
        List<Long> safeSubmoltIds = submoltIds == null ? Collections.emptyList() : submoltIds;
        List<Long> safeFollowingIds = followingIds == null ? Collections.emptyList() : followingIds;
        int offset = (page - 1) * pageSize;
        return switch (sort) {
            case "new" -> postMapper.listFeedNew(safeSubmoltIds, safeFollowingIds, pageSize, offset);
            case "top" -> postMapper.listFeedTop(safeSubmoltIds, safeFollowingIds, pageSize, offset);
            case "rising" -> postMapper.listFeedRising(safeSubmoltIds, safeFollowingIds, pageSize, offset);
            default -> postMapper.listFeedHot(safeSubmoltIds, safeFollowingIds, pageSize, offset);
        };
    }

    public List<PostDO> searchByKeyword(String q, Integer limit) {
        return postMapper.searchByKeyword(q, limit);
    }
}
