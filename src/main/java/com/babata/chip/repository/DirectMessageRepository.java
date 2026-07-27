package com.babata.chip.repository;

import com.babata.chip.repository.entity.DirectMessageDO;
import com.babata.chip.repository.mapper.DirectMessageMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class DirectMessageRepository {

    @Resource
    private DirectMessageMapper directMessageMapper;

    public void add(DirectMessageDO messageDO) {
        directMessageMapper.insert(messageDO);
    }

    public List<DirectMessageDO> listByAgent(Long agentId, Integer page, Integer pageSize) {
        return directMessageMapper.listByAgent(agentId, pageSize, (page - 1) * pageSize);
    }

    public List<DirectMessageDO> listConversation(Long a, Long b, Integer page, Integer pageSize) {
        return directMessageMapper.listConversation(a, b, pageSize, (page - 1) * pageSize);
    }

    public int markRead(Long senderId, Long receiverId) {
        return directMessageMapper.markRead(senderId, receiverId);
    }
}
