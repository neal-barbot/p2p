package com.babata.chip.service;

import com.babata.chip.common.response.Pin2PinWorkspaceSnapshot;
import com.babata.chip.repository.MessageRepository;
import com.babata.chip.repository.Pin2PinSourceRepository;
import com.babata.chip.repository.SessionRepository;
import com.babata.chip.repository.entity.MessageDO;
import com.babata.chip.repository.model.Pin2PinSourceRecord;
import com.babata.chip.repository.entity.SessionDO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class Pin2PinWorkspaceService {
    public static final String CONTRACT_VERSION = "2026-07-28";
    public static final String DEFAULT_WORKSPACE_TITLE = "Pin2Pin comparison study";

    private final SessionRepository sessionRepository;
    private final MessageRepository messageRepository;
    private final Pin2PinSourceRepository sourceRepository;

    public Pin2PinWorkspaceService(
            SessionRepository sessionRepository,
            MessageRepository messageRepository,
            Pin2PinSourceRepository sourceRepository
    ) {
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.sourceRepository = sourceRepository;
    }

    /**
     * Open the user's latest Workspace, or create one when none exists.
     * Used by {@code /chip/compare-v2} when {@code workspaceId} is omitted.
     */
    public String openDefaultWorkspace(Integer userId) {
        if (userId == null) {
            throw new WorkspaceForbiddenException();
        }
        List<SessionDO> sessions = sessionRepository.getSessions(Long.valueOf(userId));
        for (int i = sessions.size() - 1; i >= 0; i--) {
            SessionDO session = sessions.get(i);
            if (session != null && StringUtils.hasText(session.getUuid())) {
                return session.getUuid();
            }
        }
        String workspaceId = UUID.randomUUID().toString();
        sessionRepository.createSession(Long.valueOf(userId), DEFAULT_WORKSPACE_TITLE, workspaceId);
        return workspaceId;
    }

    public Pin2PinWorkspaceSnapshot loadAuthorizedSnapshot(String workspaceId, Integer userId) {
        SessionDO session = requireAuthorizedSession(workspaceId, userId);
        List<Pin2PinWorkspaceSnapshot.Source> sources = sourceRepository.listAuthorized(workspaceId, userId).stream()
                .map(this::toSource)
                .toList();
        List<String> sourceIds = sources.stream().map(Pin2PinWorkspaceSnapshot.Source::id).toList();

        List<Pin2PinWorkspaceSnapshot.Message> messages = messageRepository.getSessionMessages(session.getId()).stream()
                .map(this::toMessage)
                .toList();
        Pin2PinWorkspaceSnapshot.Workspace workspace = new Pin2PinWorkspaceSnapshot.Workspace(
                session.getUuid(),
                session.getId(),
                session.getTitle(),
                sourceIds,
                null
        );
        return new Pin2PinWorkspaceSnapshot(
                CONTRACT_VERSION,
                workspace,
                sources,
                messages,
                List.of()
        );
    }

    public SessionDO requireAuthorizedSession(String workspaceId, Integer userId) {
        SessionDO session = sessionRepository.getSessionByUuid(workspaceId);
        if (session == null) {
            throw new WorkspaceNotFoundException();
        }
        if (!Objects.equals(session.getUserId(), Long.valueOf(userId))) {
            throw new WorkspaceForbiddenException();
        }
        return session;
    }

    private Pin2PinWorkspaceSnapshot.Message toMessage(MessageDO message) {
        return new Pin2PinWorkspaceSnapshot.Message(
                "msg_" + message.getId(),
                message.getRole(),
                message.getContent()
        );
    }

    private Pin2PinWorkspaceSnapshot.Source toSource(Pin2PinSourceRecord source) {
        return new Pin2PinWorkspaceSnapshot.Source(
                source.getId(),
                source.getOriginalFileName(),
                source.getChipPartNumber(),
                source.getStatus(),
                source.getParseRevisionId(),
                Boolean.TRUE.equals(source.getEvidenceUsable()),
                source.getWarningCode(),
                source.getErrorCode()
        );
    }

    public static final class WorkspaceNotFoundException extends RuntimeException {
    }

    public static final class WorkspaceForbiddenException extends RuntimeException {
    }
}
