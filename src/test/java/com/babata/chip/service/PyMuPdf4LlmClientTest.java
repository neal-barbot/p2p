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

class PyMuPdf4LlmClientTest {

    @TempDir
    Path tempDir;

    @Test
    void readsPyMuPdf4LlmParseRevisionFromAdapter() throws Exception {
        Path pdf = Files.writeString(tempDir.resolve("sample.pdf"), "%PDF-1.4");
        Path script = tempDir.resolve("fake-pymupdf4llm.sh");
        Files.writeString(script, """
                while [ "$#" -gt 0 ]; do
                  case "$1" in
                    --output) output="$2"; shift 2 ;;
                    --parse-revision-output) content="$2"; shift 2 ;;
                    *) shift ;;
                  esac
                done
                printf '# Parsed datasheet\\n' > "$output"
                printf '[{"type":"metadata","engine":"pymupdf4llm","version":1,"ocr_used":false},{"type":"text","block_id":0,"page":1,"bbox":[1,2,3,4],"self_ref":"#/pages/1/blocks/0","text":"VDD 3.3 V"}]' > "$content"
                """);

        PyMuPdf4LlmClient client = new PyMuPdf4LlmClient();
        ReflectionTestUtils.setField(client, "pythonCommand", "/bin/sh");
        ReflectionTestUtils.setField(client, "scriptPath", script.toString());
        ReflectionTestUtils.setField(client, "timeoutSeconds", 5L);

        PdfParsedContentDTO parsed = client.parseByLocalFile(pdf);

        assertThat(parsed.getMarkdownWithAnchors()).contains("Parsed datasheet");
        JSONArray blocks = JSON.parseArray(parsed.getContentListJson());
        assertThat(blocks).hasSize(2);
        assertThat(blocks.getJSONObject(0).getString("engine")).isEqualTo("pymupdf4llm");
        assertThat(blocks.getJSONObject(1).getInteger("page")).isEqualTo(1);
    }

    @Test
    void reportsBoundedSubprocessFailureDetail() throws Exception {
        Path pdf = Files.writeString(tempDir.resolve("sample.pdf"), "%PDF-1.4");
        Path script = tempDir.resolve("failing-pymupdf4llm.sh");
        Files.writeString(script, """
                i=0
                while [ "$i" -lt 2000 ]; do
                  printf 'very-long-parser-log-line-%s\\n' "$i"
                  i=$((i + 1))
                done
                printf 'FINAL_FAILURE_MARKER\\n'
                exit 17
                """);

        PyMuPdf4LlmClient client = configuredClient(script, 5L);

        assertThatThrownBy(() -> client.parseByLocalFile(pdf))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exit=17")
                .hasMessageContaining("FINAL_FAILURE_MARKER")
                .satisfies(error -> assertThat(error.getMessage()).hasSizeLessThan(700));
    }

    @Test
    void terminatesTimedOutProcess() throws Exception {
        Path pdf = Files.writeString(tempDir.resolve("sample.pdf"), "%PDF-1.4");
        Path script = tempDir.resolve("slow-pymupdf4llm.sh");
        Files.writeString(script, "sleep 30\n");

        PyMuPdf4LlmClient client = configuredClient(script, 1L);

        assertThatThrownBy(() -> client.parseByLocalFile(pdf))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("timed out");
    }

    private PyMuPdf4LlmClient configuredClient(Path script, long timeoutSeconds) {
        PyMuPdf4LlmClient client = new PyMuPdf4LlmClient();
        ReflectionTestUtils.setField(client, "pythonCommand", "/bin/sh");
        ReflectionTestUtils.setField(client, "scriptPath", script.toString());
        ReflectionTestUtils.setField(client, "timeoutSeconds", timeoutSeconds);
        return client;
    }
}
