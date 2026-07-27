package com.babata.chip.repository;

import com.babata.chip.repository.entity.CommentDO;
import com.babata.chip.repository.mapper.CommentMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public class CommentRepository {

    @Resource
    private CommentMapper commentMapper;

    public void addComment(CommentDO commentDO) {
        commentMapper.insert(commentDO);
    }

    public CommentDO getById(Long id) {
        return commentMapper.selectById(id);
    }

    public int updateVoteStats(Long id, Integer upDelta, Integer downDelta, Integer scoreDelta, Date now) {
        return commentMapper.updateVoteStats(id, upDelta, downDelta, scoreDelta, now);
    }

    public List<CommentDO> listBySort(Long postId, String sort) {
        return switch (sort) {
            case "new" -> commentMapper.listNew(postId);
            case "controversial" -> commentMapper.listControversial(postId);
            default -> commentMapper.listTop(postId);
        };
    }

    public List<CommentDO> searchByKeyword(String q, Integer limit) {
        return commentMapper.searchByKeyword(q, limit);
    }
}
