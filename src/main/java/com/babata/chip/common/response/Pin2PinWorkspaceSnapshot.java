package com.babata.chip.common.response;

import java.util.List;

public record Pin2PinWorkspaceSnapshot(
        String contractVersion,
        Workspace workspace,
        List<Source> sources,
        List<Message> messages,
        List<ReportArtifact> reportArtifacts
) {
    public record Workspace(
            String id,
            Long sessionId,
            String title,
            List<String> sourceIds,
            String activeReportArtifactId
    ) {
    }

    public record Source(
            String id,
            String fileName,
            String chipPartNumber,
            String status,
            String parseRevisionId,
            boolean evidenceUsable,
            String warningCode,
            String errorCode
    ) {
    }

    public record Message(
            String id,
            String role,
            String content
    ) {
    }

    public record ReportArtifact(
            String id,
            String title,
            String status
    ) {
    }
}
