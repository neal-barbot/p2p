package com.babata.chip.service;

import com.babata.chip.common.response.Pin2PinWorkspaceSnapshot;
import com.babata.chip.repository.MessageRepository;
import com.babata.chip.repository.SessionRepository;
import com.babata.chip.repository.entity.MessageDO;
import com.babata.chip.repository.entity.SessionDO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Service
public class Pin2PinWorkspaceService {
    public static final String CONTRACT_VERSION = "2026-07-27";

    private final SessionRepository sessionRepository;
    private final MessageRepository messageRepository;

    public Pin2PinWorkspaceService(SessionRepository sessionRepository, MessageRepository messageRepository) {
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
    }

    public Pin2PinWorkspaceSnapshot loadAuthorizedSnapshot(String workspaceId, Integer userId) {
        SessionDO session = sessionRepository.getSessionByUuid(workspaceId);
        if (session == null) {
            throw new WorkspaceNotFoundException();
        }
        if (!Objects.equals(session.getUserId(), Long.valueOf(userId))) {
            throw new WorkspaceForbiddenException();
        }

        List<Pin2PinWorkspaceSnapshot.Message> messages = messageRepository.getSessionMessages(session.getId()).stream()
                .map(this::toMessage)
                .toList();
        Pin2PinWorkspaceSnapshot.Workspace workspace = new Pin2PinWorkspaceSnapshot.Workspace(
                session.getUuid(),
                session.getTitle(),
                List.of(),
                null
        );
        return new Pin2PinWorkspaceSnapshot(
                CONTRACT_VERSION,
                workspace,
                List.of(),
                messages,
                List.of()
        );
    }

    private Pin2PinWorkspaceSnapshot.Message toMessage(MessageDO message) {
        return new Pin2PinWorkspaceSnapshot.Message(
                "msg_" + message.getId(),
                message.getRole(),
                message.getContent()
        );
    }

    public static final class WorkspaceNotFoundException extends RuntimeException {
    }

    public static final class WorkspaceForbiddenException extends RuntimeException {
    }
}
