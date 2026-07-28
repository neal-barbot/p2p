package com.babata.chip.service;

import com.babata.chip.common.dto.PdfParsedContentDTO;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChipComparePipelineServiceTest {

    @Test
    void fallsBackToPdfBoxWhenDoclingParseRevisionFails() throws Exception {
        PdfParseCacheService parseRevisionService = mock(PdfParseCacheService.class);
        PdfTextCacheService pdfBoxTextService = mock(PdfTextCacheService.class);
        when(parseRevisionService.getOrParse("broken.pdf", "NS800"))
                .thenThrow(new IllegalStateException("invalid Docling output"));
        when(pdfBoxTextService.getOrParse("broken.pdf"))
                .thenReturn("plain PDFBox text");

        ChipComparePipelineService pipeline = new ChipComparePipelineService();
        ReflectionTestUtils.setField(pipeline, "pdfParseCacheService", parseRevisionService);
        ReflectionTestUtils.setField(pipeline, "pdfTextCacheService", pdfBoxTextService);

        PdfParsedContentDTO parsed = ReflectionTestUtils.invokeMethod(
                pipeline, "parseOne", "broken.pdf", "NS800");

        assertThat(parsed).isNotNull();
        assertThat(parsed.getMarkdownWithAnchors()).isEqualTo("plain PDFBox text");
        assertThat(parsed.getContentListJson()).isNull();
    }

    @Test
    void consumesTheSelectedPdfBoxRevisionWithoutReparsingWithDocling() throws Exception {
        PdfParseCacheService parseRevisionService = mock(PdfParseCacheService.class);
        PdfTextCacheService pdfBoxTextService = mock(PdfTextCacheService.class);
        when(pdfBoxTextService.getOrParse("selected.pdf")).thenReturn("selected revision text");

        ChipComparePipelineService pipeline = new ChipComparePipelineService();
        ReflectionTestUtils.setField(pipeline, "pdfParseCacheService", parseRevisionService);
        ReflectionTestUtils.setField(pipeline, "pdfTextCacheService", pdfBoxTextService);

        PdfParsedContentDTO parsed = ReflectionTestUtils.invokeMethod(
                pipeline,
                "parseOne",
                "selected.pdf",
                "NS800",
                "pdfbox:abc"
        );

        assertThat(parsed).isNotNull();
        assertThat(parsed.getMarkdownWithAnchors()).isEqualTo("selected revision text");
        verify(parseRevisionService, never()).getOrParse("selected.pdf", "NS800");
    }
}
