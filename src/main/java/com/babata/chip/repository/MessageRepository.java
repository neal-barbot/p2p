package com.babata.chip.repository;


import com.babata.chip.repository.entity.MessageDO;
import com.babata.chip.repository.entity.MessageDOExample;
import com.babata.chip.repository.entity.SessionDO;
import com.babata.chip.repository.mapper.MessageMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;

@Repository
public class MessageRepository {
    @Resource
    MessageMapper messageMapper;

    @Resource
    SessionRepository sessionRepository;

    public List<MessageDO> getSessionMessages(Long sessionId) {
        if (sessionId == null) {
            return new ArrayList<>();
        }
        MessageDOExample example = new MessageDOExample();
        example.createCriteria().andSessionIdEqualTo(sessionId);
        example.setOrderByClause("id asc");
        List<MessageDO> res = messageMapper.selectByExample(example);
        if (CollectionUtils.isEmpty(res)) {
            return new ArrayList<>();
        }
        return res;
    }

    public Long addMessage(Long sessionId, Long senderId, String role, String content, String model, Byte status) {
        if (sessionId == null || role == null || model == null || status == null) {
            return null;
        }
        MessageDO messageDO = new MessageDO();
        messageDO.setSessionId(sessionId);
        messageDO.setSenderId(senderId);
        messageDO.setRole(role);
        messageDO.setContent(content);
        messageDO.setModel(model);
        messageDO.setStatus(status);
        messageMapper.insertSelective(messageDO);
        return messageDO.getId();
    }

    /**
     * 设置消息反馈（赞/踩），仅当消息所属 session 属于该用户时才生效。
     *
     * @param messageId 消息 id
     * @param userId    当前登录用户 id
     * @param feedback  1=赞 -1=踩 0=取消
     * @return 是否设置成功
     */
    public boolean setFeedbackIfOwner(Long messageId, Long userId, Integer feedback) {
        if (messageId == null || userId == null) {
            return false;
        }
        MessageDO messageDO = messageMapper.selectByPrimaryKey(messageId);
        if (messageDO == null) {
            return false;
        }
        SessionDO session = sessionRepository.getSessionById(messageDO.getSessionId());
        if (session == null || !userId.equals(session.getUserId())) {
            return false;
        }
        messageDO.setFeedback(feedback);
        messageMapper.updateByPrimaryKeySelective(messageDO);
        return true;
    }
}
