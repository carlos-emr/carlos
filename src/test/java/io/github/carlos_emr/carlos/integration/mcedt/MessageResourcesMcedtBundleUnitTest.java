/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins the MCEDT update-page messages in {@code MessageResources_mcedt.properties}, added with the
 * update-page refusals and the partial-send outcome (#6326, release 2026.08; part of #6336 gap tests).
 * {@code UpdateControllerUploadUnitTest} stubs {@code getText}, so it never proves the bundle carries the
 * keys; a missing or misspelled entry would show its raw key on the update page.
 */
@Tag("unit")
@Tag("mcedt")
@DisplayName("MessageResources_mcedt bundle: MCEDT update messages")
class MessageResourcesMcedtBundleUnitTest {

    private static final Path BUNDLE = Path.of("src/main/resources/MessageResources_mcedt.properties");
    private static final Path CONTROLLER =
            Path.of("src/main/java/io/github/carlos_emr/carlos/integration/mcedt/UpdateController.java");

    private static Properties bundle() throws IOException {
        Properties properties = new Properties();
        try (var reader = Files.newBufferedReader(BUNDLE, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return properties;
    }

    @Test
    @DisplayName("should carry non-blank text for every update message the controller asks for")
    void shouldCarryNonBlankText_forEveryUpdateMessage() throws IOException {
        Properties bundle = bundle();
        for (String key : List.of(
                "updateAction.addUpdateRequest.missingFile",
                "updateAction.addUpdateRequest.unknownResource",
                "updateAction.sendUpdateRequest.inProgress",
                "updateAction.sendUpdateRequest.partial",
                "updateAction.sendUpdateRequest.emptyUpdates",
                "updateAction.sendUpdateRequest.failure",
                "updateAction.sendUpdateRequest.success")) {
            assertThat(bundle.getProperty(key)).as(key).isNotBlank();
        }
    }

    @Test
    @DisplayName("should fill all three arguments of the partial-send message")
    void shouldFillAllThreeArguments_ofPartialSendMessage() throws IOException {
        String pattern = bundle().getProperty("updateAction.sendUpdateRequest.partial");
        String text = MessageFormat.format(pattern, "1", "2", "detail-FAKE");
        assertThat(text).contains("1", "2", "detail-FAKE");
        assertThat(text).doesNotContain("{").doesNotContain("}");
    }

    @Test
    void shouldPreserveSeparatePlainTextLines_whenFormattingMcedtBatchMessages() throws IOException {
        String result = McedtMessageCreator.stringListToString(List.of("Claim A <accepted>", "Claim B & retry"));
        assertThat(result).isEqualTo("Claim A <accepted>\nClaim B & retry");
        Properties messages = bundle();
        for (String key : List.of("uploadAction.submit.success", "uploadAction.upload.failure",
                "uploadAction.submit.failure")) {
            assertThat(MessageFormat.format(messages.getProperty(key), result)).contains(result);
        }
    }

    @Test
    void shouldJoinResourceAndDownloadResults_withPlainNewlines() {
        ca.ontario.health.edt.ResourceResult resources = new ca.ontario.health.edt.ResourceResult();
        resources.getResponse().add(responseFor(41));
        resources.getResponse().add(responseFor(42));
        ca.ontario.health.edt.DownloadResult downloads = new ca.ontario.health.edt.DownloadResult();
        downloads.getData().add(downloadFor(41));
        downloads.getData().add(downloadFor(42));

        // messages.jsp escapes each message and keeps its line breaks (white-space: pre-line),
        // so an HTML separator would be shown to the user as the literal text "<br/>".
        for (String joined : List.of(McedtMessageCreator.resourceResultToString(resources),
                McedtMessageCreator.downloadResultToString(downloads))) {
            assertThat(joined).doesNotContain("<br").contains("\n");
            assertThat(joined.split("\n")).hasSize(2);
            assertThat(joined.split("\n")[0]).startsWith("41");
            assertThat(joined.split("\n")[1]).startsWith("42");
        }
    }

    private static ca.ontario.health.edt.ResponseResult responseFor(long resourceId) {
        ca.ontario.health.edt.ResponseResult response = new ca.ontario.health.edt.ResponseResult();
        response.setResourceID(java.math.BigInteger.valueOf(resourceId));
        return response;
    }

    private static ca.ontario.health.edt.DownloadData downloadFor(long resourceId) {
        ca.ontario.health.edt.DownloadData data = new ca.ontario.health.edt.DownloadData();
        data.setResourceID(java.math.BigInteger.valueOf(resourceId));
        return data;
    }

    @Test
    @DisplayName("should keep the refusal messages free of placeholders")
    void shouldKeepRefusalMessagesPlain_withoutPlaceholders() throws IOException {
        Properties bundle = bundle();
        for (String key : List.of(
                "updateAction.sendUpdateRequest.inProgress",
                "updateAction.addUpdateRequest.missingFile",
                "updateAction.addUpdateRequest.unknownResource")) {
            assertThat(bundle.getProperty(key)).as(key).doesNotContain("{");
        }
    }

    @Test
    @DisplayName("should resolve every getText literal in UpdateController from the bundle")
    void shouldResolveEveryGetTextLiteral_inUpdateController() throws IOException {
        Properties bundle = bundle();
        String source = Files.readString(CONTROLLER, StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile("getText\\(\\s*\"([^\"]+)\"").matcher(source);
        List<String> found = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        while (matcher.find()) {
            found.add(matcher.group(1));
            if (bundle.getProperty(matcher.group(1)) == null) {
                unresolved.add(matcher.group(1));
            }
        }
        assertThat(found).as("getText literals found in UpdateController").isNotEmpty();
        assertThat(unresolved).as("keys missing from MessageResources_mcedt.properties").isEmpty();
    }
}
