package com.babata.chip.service;

import com.babata.chip.repository.entity.PdfParseCacheDO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PdfParseCacheServiceTest {

    @Test
    void acceptsDoclingV1ParseRevisionAndRejectsLegacyPdfplumberMarker() {
        PdfParseCacheDO cached = new PdfParseCacheDO();
        cached.setStatus(PdfParseCacheService.STATUS_READY);
        cached.setMarkdownWithAnchors("<!-- [Page 1, Block 0] -->\nVDD 3.3 V");

        cached.setContentListJson("""
                [{"type":"metadata","engine":"docling","version":1,"ocr_used":false},
                 {"type":"text","block_id":0,"page":1,"bbox":[1,2,3,4],"self_ref":"#/texts/0","text":"VDD 3.3 V"}]
                """);
        assertThat(PdfParseCacheService.isDoclingParseRevisionReady(cached)).isTrue();

        cached.setContentListJson("{\"engine\":\"pdfplumber\",\"version\":1}");
        assertThat(PdfParseCacheService.isDoclingParseRevisionReady(cached)).isFalse();
    }
}
