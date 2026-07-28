package com.babata.chip.service;

import com.babata.chip.common.dto.PdfParsedContentDTO;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChipQaServiceTest {

    @Test
    void loadsSelectedPyMuPdf4LlmRevisionForFollowUpQuestion() throws Exception {
        PdfParseCacheService parseRevisionService = mock(PdfParseCacheService.class);
        PdfTextCacheService pdfBoxTextService = mock(PdfTextCacheService.class);
        PdfParsedContentDTO revision = new PdfParsedContentDTO();
        revision.setMarkdownWithAnchors("PyMuPDF4LLM evidence");
        when(parseRevisionService.getReadyRevision("selected.pdf")).thenReturn(revision);

        ChipQaService service = new ChipQaService();
        ReflectionTestUtils.setField(service, "pdfParseCacheService", parseRevisionService);
        ReflectionTestUtils.setField(service, "pdfTextCacheService", pdfBoxTextService);

        Map<String, String> result = ReflectionTestUtils.invokeMethod(
                service,
                "loadChipTexts",
                List.of("selected.pdf"),
                List.of("NS800"),
                List.of("pymupdf4llm:abc")
        );

        assertThat(result).containsValue("PyMuPDF4LLM evidence");
        verify(pdfBoxTextService, never()).getOrParse("selected.pdf");
    }
}
