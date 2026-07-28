package com.babata.chip.service;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfParseRevisionValidatorTest {

    @Test
    void acceptsCurrentAndLegacyEngines() {
        String current = revision("pymupdf4llm", "0", "[1,2,3,4]");
        String legacy = revision("docling", "0", "[1,2,3,4]");

        PdfParseRevisionValidator.validate(current, PdfParseRevisionValidator.SUPPORTED_ENGINES);
        PdfParseRevisionValidator.validate(legacy, PdfParseRevisionValidator.SUPPORTED_ENGINES);

        assertThat(PdfParseRevisionValidator.engineOf(current)).isEqualTo("pymupdf4llm");
        assertThat(PdfParseRevisionValidator.engineOf(legacy)).isEqualTo("docling");
        assertThat(PdfParseRevisionValidator.isSupportedRevisionId("pymupdf4llm:abc")).isTrue();
        assertThat(PdfParseRevisionValidator.isSupportedRevisionId("docling:abc")).isTrue();
        assertThat(PdfParseRevisionValidator.isSupportedRevisionId("pdfbox:abc")).isFalse();
    }

    @Test
    void rejectsMalformedMetadataAndUnsupportedEngine() {
        assertThatThrownBy(() -> PdfParseRevisionValidator.validate(
                "not-json", PdfParseRevisionValidator.SUPPORTED_ENGINES))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> PdfParseRevisionValidator.validate(
                revision("pdfbox", "0", "[1,2,3,4]"),
                PdfParseRevisionValidator.SUPPORTED_ENGINES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("metadata");
        assertThatThrownBy(() -> PdfParseRevisionValidator.engineOf(
                revision("pdfbox", "0", "[1,2,3,4]")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unsupported");
    }

    @Test
    void rejectsNonSequentialIdsAndInvalidCoordinates() {
        assertThatThrownBy(() -> PdfParseRevisionValidator.validate(
                revision("pymupdf4llm", "3", "[1,2,3,4]"),
                Set.of("pymupdf4llm")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("index 1");
        assertThatThrownBy(() -> PdfParseRevisionValidator.validate(
                revision("pymupdf4llm", "0", "[1,2,3]"),
                Set.of("pymupdf4llm")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("index 1");
    }

    private String revision(String engine, String blockId, String bbox) {
        return """
                [{"type":"metadata","engine":"%s","version":1,"ocr_used":false},
                 {"type":"text","block_id":%s,"page":1,"bbox":%s,
                  "self_ref":"#/pages/1/blocks/0","text":"VDD 3.3 V"}]
                """.formatted(engine, blockId, bbox);
    }
}
