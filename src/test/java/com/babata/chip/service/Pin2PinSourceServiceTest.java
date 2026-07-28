package com.babata.chip.service;

import com.babata.chip.common.request.Pin2PinSourceRef;
import com.babata.chip.repository.Pin2PinSourceRepository;
import com.babata.chip.repository.model.Pin2PinSourceRecord;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Pin2PinSourceServiceTest {

    private final Pin2PinSourceRepository repository = mock(Pin2PinSourceRepository.class);
    private final Pin2PinWorkspaceService workspaceService = mock(Pin2PinWorkspaceService.class);
    private final Pin2PinSourceService service = new Pin2PinSourceService(
            repository,
            workspaceService,
            mock(PdfParseCacheService.class),
            mock(PdfTextCacheService.class),
            Runnable::run
    );

    @Test
    void rejectsAStaleParseRevisionBeforeAgentExecution() {
        Pin2PinSourceRecord source = readySource("src_17", "docling:current");
        when(repository.getAuthorized("src_17", "ws_1", 7)).thenReturn(source);

        assertThatThrownBy(() -> service.resolveUsableSources(
                "ws_1",
                7,
                List.of(new Pin2PinSourceRef("src_17", "docling:stale"))
        ))
                .isInstanceOf(Pin2PinSourceService.SourceStateException.class)
                .hasMessage("parse_revision_conflict");

        verify(workspaceService).requireAuthorizedSession("ws_1", 7);
    }

    @Test
    void rejectsASourceOutsideTheAuthorizedWorkspace() {
        when(repository.getAuthorized("src_private", "ws_1", 7)).thenReturn(null);

        assertThatThrownBy(() -> service.resolveUsableSources(
                "ws_1",
                7,
                List.of(new Pin2PinSourceRef("src_private", "docling:abc"))
        )).isInstanceOf(Pin2PinSourceService.SourceForbiddenException.class);
    }

    private Pin2PinSourceRecord readySource(String id, String revision) {
        Pin2PinSourceRecord source = new Pin2PinSourceRecord();
        source.setId(id);
        source.setWorkspaceId("ws_1");
        source.setUserId(7L);
        source.setOriginalFileName("datasheet.pdf");
        source.setStorageKey("7/" + id + ".pdf");
        source.setChipPartNumber("NS800RT");
        source.setStatus("ready");
        source.setParseRevisionId(revision);
        source.setEvidenceUsable(true);
        return source;
    }
}
