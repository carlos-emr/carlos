/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.i18n;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A message that Java code reads is a value for a page, a script or a printout, and these show it as it is written. A tag in
 * it, such as the {@code <li>} that the validation messages once had, would be shown as {@code <li>}. A page that wants a
 * list item or a line break has it in its own markup.
 *
 * <p>The test knows a message of the Java code by its key, if the key stands there as one string.</p>
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("i18n")
@DisplayName("Markup in the messages")
class MessageMarkupUnitTest {

    /** Any tag except the {@code <u>} of a menu entry's access key, which {@code ScheduleMessages} takes out. */
    private static final Pattern TAG = Pattern.compile("<\\s*+(?:/\\s*+)?+(?!u\\s*+>)[a-zA-Z]");

    private static final Set<String> READ_BY_JAVA = new TreeSet<>();

    @BeforeAll
    static void readTheKeys() throws IOException {
        for (Path java : MessageApostropheUnitTest.files("src/main/java", ".java")) {
            MessageApostropheUnitTest.STRING_LITERAL.matcher(Files.readString(java, StandardCharsets.UTF_8)).results()
                    .forEach(literal -> READ_BY_JAVA.add(literal.group(1)));
        }
        assertThat(READ_BY_JAVA.containsAll(List.of("errors.invalid", "errors.codeNotFound",
                "error.encounter.addNewMeasurementGroup.duplicateGroupName",
                "oscar.billing.CA.BC.billingBC.error.invalidsvccode",
                "oscar.billing.CA.BC.billingBC.wcb.error.enterfee"))).as("known keys are found").isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt_BR"})
    @DisplayName("a message that Java code reads has no tag")
    void shouldHaveNoTag_whenReadByJavaCode(String language) throws IOException {
        Properties messages = MessageApostropheUnitTest.messages(language);
        Map<String, String> tagged = new TreeMap<>();
        for (String key : READ_BY_JAVA) {
            String text = messages.getProperty(key);
            if (text != null && TAG.matcher(text).find()) {
                tagged.put(key, text);
            }
        }
        assertThat(tagged).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "<li>{0} is invalid</li> | true",
            "<li Musisz co\u015b wybra\u0107 | true",
            "{0} jest nieprawid\u0142owy</ li> | true",
            "Service code: {0} doesn''t exist in database<br/> | true",
            "{0} must be < 5 | false",
            "<u>V</u>er todos | false"})
    @DisplayName("a tag is recognised as the messages had it")
    void shouldRecogniseATag_inAMessage(String text, boolean tagged) {
        assertThat(TAG.matcher(text).find()).isEqualTo(tagged);
    }
}
