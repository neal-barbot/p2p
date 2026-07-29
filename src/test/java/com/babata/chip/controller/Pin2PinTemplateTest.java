package com.babata.chip.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class Pin2PinTemplateTest {
    @Test
    void workspaceAssetsUseConfiguredSpringStaticPath() throws IOException {
        ClassPathResource template = new ClassPathResource("templates/pin2pin_v2.html");
        String html = template.getContentAsString(StandardCharsets.UTF_8);

        assertThat(html)
                .containsPattern("href=\"/static/pin2pin-v2/assets/pin2pin-ui(?:\\.[A-Za-z0-9_-]+)?\\.css\"")
                .containsPattern("src=\"/static/pin2pin-v2/assets/pin2pin-ui(?:\\.[A-Za-z0-9_-]+)?\\.js\"")
                .doesNotContain("href=\"/pin2pin-v2/assets/")
                .doesNotContain("src=\"/pin2pin-v2/assets/");
    }
}
