package com.babata.chip.service;

import com.babata.chip.repository.entity.PdfParseCacheDO;
import com.babata.chip.repository.PdfParseCacheRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doReturn;

class PdfParseCacheServiceTest {

    @Test
    void acceptsPyMuPdf4LlmAndLegacyDoclingRevisions() {
        PdfParseCacheDO cached = new PdfParseCacheDO();
        cached.setStatus(PdfParseCacheService.STATUS_READY);
        cached.setMarkdownWithAnchors("<!-- [Page 1, Block 0] -->\nVDD 3.3 V");

        cached.setContentListJson("""
                [{"type":"metadata","engine":"pymupdf4llm","version":1,"ocr_used":false},
                 {"type":"text","block_id":0,"page":1,"bbox":[1,2,3,4],"self_ref":"#/pages/1/blocks/0","text":"VDD 3.3 V"}]
                """);
        assertThat(PdfParseCacheService.isParseRevisionReady(cached)).isTrue();

        cached.setContentListJson("""
                [{"type":"metadata","engine":"docling","version":1,"ocr_used":false},
                 {"type":"text","block_id":0,"page":1,"bbox":[1,2,3,4],"self_ref":"#/texts/0","text":"VDD 3.3 V"}]
                """);
        assertThat(PdfParseCacheService.isParseRevisionReady(cached)).isTrue();

        cached.setContentListJson("{\"engine\":\"pdfplumber\",\"version\":1}");
        assertThat(PdfParseCacheService.isParseRevisionReady(cached)).isFalse();
    }

    @Test
    void reportsLegacyEngineFromReadyCache() throws Exception {
        PdfParseCacheDO cached = new PdfParseCacheDO();
        cached.setStatus(PdfParseCacheService.STATUS_READY);
        cached.setMarkdownWithAnchors("VDD 3.3 V");
        cached.setContentListJson("""
                [{"type":"metadata","engine":"docling","version":1,"ocr_used":false},
                 {"type":"text","block_id":0,"page":1,"bbox":[1,2,3,4],
                  "self_ref":"#/texts/0","text":"VDD 3.3 V"}]
                """);
        PdfParseCacheRepository repository = mock(PdfParseCacheRepository.class);
        when(repository.getByFileMd5("legacy-md5")).thenReturn(cached);
        PdfParseCacheService service = spy(new PdfParseCacheService());
        ReflectionTestUtils.setField(service, "pdfParseCacheRepository", repository);
        doReturn("legacy-md5").when(service).getFileMd5("legacy.pdf");

        assertThat(service.getStatus("legacy.pdf"))
                .containsEntry("parseStatus", "ready")
                .containsEntry("engine", "docling");
    }
}
