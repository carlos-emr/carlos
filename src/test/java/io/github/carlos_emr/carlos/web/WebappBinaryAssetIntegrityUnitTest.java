/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fails when an image or font under the webapp has been rewritten as if it were text.
 *
 * <p>A bulk JSP edit (#1787) also read six images and fonts as UTF-8 and wrote them back without
 * the bytes that are not valid UTF-8. The files still existed under the right names, so nothing
 * failed until a form showed an empty space where a chart belonged. A rewritten file is always
 * valid UTF-8. An intact one is not, because these formats contain bytes that UTF-8 does not
 * allow.
 */
@DisplayName("Webapp binary asset integrity Tests")
@Tag("unit")
class WebappBinaryAssetIntegrityUnitTest {

    private static final Path WEBAPP = Path.of("src/main/webapp");
    private static final Pattern BINARY_ASSET =
            Pattern.compile("(?i).+\\.(png|jpe?g|gif|ico|bmp|webp|ttf|otf|eot|woff2?)");

    private static boolean readsAsText(byte[] content) {
        try {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    @Test
    @DisplayName("should find no image or font that reads as plain text")
    void shouldFindNoRewrittenAsset_underWebapp() throws IOException {
        List<Path> assets;
        try (Stream<Path> files = Files.walk(WEBAPP)) {
            assets = files.filter(Files::isRegularFile)
                    .filter(file -> BINARY_ASSET.matcher(file.getFileName().toString()).matches())
                    .toList();
        }
        // An empty walk would pass without checking anything.
        assertThat(assets).as("images and fonts under %s", WEBAPP).isNotEmpty();

        List<Path> rewritten = new ArrayList<>();
        for (Path asset : assets) {
            byte[] content = Files.readAllBytes(asset);
            if (content.length > 0 && readsAsText(content)) {
                rewritten.add(asset);
            }
        }
        assertThat(rewritten)
                .as("images and fonts rewritten as text; restore them from git history")
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "form/graphics/BCAR2020_ref_pg1_top.png",
            "form/graphics/boyHeadCirc36m.jpg",
            "form/graphics/girlHeadCirc36m.jpg",
            "css/font/Roboto/Roboto-Regular.woff"
    })
    @DisplayName("should recognize a file whose invalid UTF-8 bytes were dropped")
    void shouldRecognizeDamage_whenInvalidBytesAreDropped(String asset) throws IOException {
        byte[] intact = Files.readAllBytes(WEBAPP.resolve(asset));
        byte[] rewritten = new String(intact, StandardCharsets.UTF_8)
                .replace("\uFFFD", "")
                .getBytes(StandardCharsets.UTF_8);

        assertThat(readsAsText(intact)).isFalse();
        assertThat(readsAsText(rewritten)).isTrue();
    }
}
