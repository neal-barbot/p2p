package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.babata.chip.common.dto.PdfParsedContentDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DoclingClientTest {

    @TempDir
    Path tempDir;

    @Test
    void readsParseRevisionFromAdapter() throws Exception {
        Path pdf = Files.writeString(tempDir.resolve("sample.pdf"), "%PDF-1.4");
        Path script = tempDir.resolve("fake-docling.sh");
        Files.writeString(script, """
                while [ "$#" -gt 0 ]; do
                  case "$1" in
                    --output) output="$2"; shift 2 ;;
                    --parse-revision-output) content="$2"; shift 2 ;;
                    *) shift ;;
                  esac
                done
                printf '# Parsed datasheet\\n' > "$output"
                printf '[{"type":"metadata","engine":"docling","version":1,"ocr_used":false},{"type":"text","block_id":0,"page":1,"bbox":[1,2,3,4],"self_ref":"#/texts/0","text":"VDD 3.3 V"}]' > "$content"
                """);

        DoclingClient client = new DoclingClient();
        ReflectionTestUtils.setField(client, "pythonCommand", "/bin/sh");
        ReflectionTestUtils.setField(client, "scriptPath", script.toString());
        ReflectionTestUtils.setField(client, "timeoutSeconds", 5L);

        PdfParsedContentDTO parsed = client.parseByLocalFile(pdf);

        assertThat(parsed.getMarkdownWithAnchors()).contains("Parsed datasheet");
        JSONArray blocks = JSON.parseArray(parsed.getContentListJson());
        assertThat(blocks).hasSize(2);
        assertThat(blocks.getJSONObject(0).getString("engine")).isEqualTo("docling");
        assertThat(blocks.getJSONObject(1).getInteger("page")).isEqualTo(1);
        assertThat(blocks.getJSONObject(1).getInteger("block_id")).isZero();
    }

    @Test
    void rejectsMalformedParseRevisionBlocks() {
        String missingProvenance = """
                [{"type":"metadata","engine":"docling","version":1,"ocr_used":false},
                 {"type":"text","block_id":0,"page":0,"text":"VDD 3.3 V"}]
                """;

        assertThatThrownBy(() -> DoclingClient.validateParseRevision(missingProvenance))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("invalid evidence block");

        String invalidMetadata = """
                [{"type":"metadata","engine":"docling","version":1,"ocr_used":"false"},
                 {"type":"text","block_id":0,"page":1,"bbox":[1,2,3,4],"self_ref":"#/texts/0","text":"VDD 3.3 V"}]
                """;
        assertThatThrownBy(() -> DoclingClient.validateParseRevision(invalidMetadata))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("metadata");

        String invalidBoundingBox = """
                [{"type":"metadata","engine":"docling","version":1,"ocr_used":false},
                 {"type":"text","block_id":0,"page":1,"bbox":[1,null,3,4],"self_ref":"#/texts/0","text":"VDD 3.3 V"}]
                """;
        assertThatThrownBy(() -> DoclingClient.validateParseRevision(invalidBoundingBox))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("invalid evidence block");
    }
}
