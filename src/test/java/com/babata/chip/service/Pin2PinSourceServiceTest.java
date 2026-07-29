package com.babata.chip.service;

import com.babata.chip.common.dto.PdfParsedContentDTO;
import com.babata.chip.common.request.Pin2PinSourceRef;
import com.babata.chip.common.response.Pin2PinWorkspaceSnapshot;
import com.babata.chip.repository.Pin2PinSourceRepository;
import com.babata.chip.repository.model.Pin2PinSourceRecord;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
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

    @Test
    void retryPublishesPyMuPdf4LlmRevisionWhenParsingSucceeds() throws Exception {
        Pin2PinSourceRecord source = readySource("src_retry", "pdfbox:old");
        source.setStatus("degraded");
        source.setFileMd5("abc123");
        when(repository.getAuthorized("src_retry", "ws_1", 7)).thenReturn(source);
        when(serviceParseCache().getOrParse(source.getStorageKey(), "NS800RT"))
                .thenReturn(revision("pymupdf4llm"));

        Pin2PinWorkspaceSnapshot.Source snapshot = service.retry("ws_1", 7, "src_retry");

        org.assertj.core.api.Assertions.assertThat(snapshot.status()).isEqualTo("ready");
        org.assertj.core.api.Assertions.assertThat(snapshot.parseRevisionId())
                .isEqualTo("pymupdf4llm:abc123");
        org.assertj.core.api.Assertions.assertThat(snapshot.evidenceUsable()).isTrue();
    }

    @Test
    void retryPreservesLegacyDoclingRevisionEngineWhenCacheIsReused() throws Exception {
        Pin2PinSourceRecord source = readySource("src_legacy", "pdfbox:old");
        source.setStatus("degraded");
        source.setFileMd5("legacy123");
        when(repository.getAuthorized("src_legacy", "ws_1", 7)).thenReturn(source);
        when(serviceParseCache().getOrParse(source.getStorageKey(), "NS800RT"))
                .thenReturn(revision("docling"));

        Pin2PinWorkspaceSnapshot.Source snapshot = service.retry("ws_1", 7, "src_legacy");

        org.assertj.core.api.Assertions.assertThat(snapshot.parseRevisionId())
                .isEqualTo("docling:legacy123");
    }

    @Test
    void deleteRemovesAuthorizedSourceRowAndRequiresWorkspaceAccess() {
        Pin2PinSourceRecord source = readySource("src_delete", "docling:abc");
        when(repository.getAuthorized("src_delete", "ws_1", 7)).thenReturn(source);
        when(repository.deleteAuthorized("src_delete", "ws_1", 7)).thenReturn(true);

        service.delete("ws_1", 7, "src_delete");

        verify(workspaceService).requireAuthorizedSession("ws_1", 7);
        verify(repository).deleteAuthorized(eq("src_delete"), eq("ws_1"), eq(7));
    }

    @Test
    void deleteRejectsSourceOutsideTheAuthorizedWorkspace() {
        when(repository.getAuthorized("src_private", "ws_1", 7)).thenReturn(null);

        assertThatThrownBy(() -> service.delete("ws_1", 7, "src_private"))
                .isInstanceOf(Pin2PinSourceService.SourceForbiddenException.class);
    }

    private PdfParseCacheService serviceParseCache() {
        return (PdfParseCacheService) org.springframework.test.util.ReflectionTestUtils.getField(
                service, "pdfParseCacheService");
    }

    private PdfParsedContentDTO revision(String engine) {
        PdfParsedContentDTO revision = new PdfParsedContentDTO();
        revision.setContentListJson("""
                [{"type":"metadata","engine":"%s","version":1,"ocr_used":false},
                 {"type":"text","block_id":0,"page":1,"bbox":[1,2,3,4],"self_ref":"#/blocks/0","text":"VDD 3.3 V"}]
                """.formatted(engine));
        return revision;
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
