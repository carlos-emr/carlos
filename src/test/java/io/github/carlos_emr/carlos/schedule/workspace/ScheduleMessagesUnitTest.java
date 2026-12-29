/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The Schedule Workspace's server-built labels (#7452): the trimmed {@code oscarResources} message
 * of the request locale, and the caller's fallback for a missing or blank key, never an exception.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleMessages")
class ScheduleMessagesUnitTest {

    private static final String ROSTER = "provider.appointmentProviderAdminDay.rosterMsg";

    @Test
    @DisplayName("should read the trimmed message of the request locale")
    void shouldReadTrimmedMessage_forRequestLocale() {
        assertThat(ScheduleMessages.of(Locale.ENGLISH).get(ROSTER, "fallback")).isEqualTo("Roster Status:");
        assertThat(ScheduleMessages.of(Locale.FRENCH).get(ROSTER, "fallback")).isEqualTo("\u00c9tat de la liste :");
    }

    @Test
    @DisplayName("should give the fallback for a key the bundle does not have")
    void shouldGiveFallback_forMissingKey() {
        assertThat(ScheduleMessages.of(Locale.ENGLISH).get("schedule.workspace.FAKE.missing", "FAKE fallback"))
                .isEqualTo("FAKE fallback");
    }

    @Test
    @DisplayName("should give the fallback for a key whose message is blank")
    void shouldGiveFallback_forBlankMessage() {
        assertThat(ScheduleMessages.of(Locale.ENGLISH).get("loginApplication.gplLink2", "FAKE fallback"))
                .isEqualTo("FAKE fallback");
    }

    @Test
    @DisplayName("should read the default locale's messages when the request has no locale")
    void shouldReadDefaultLocale_whenLocaleMissing() {
        assertThat(ScheduleMessages.of(null).get(ROSTER, "fallback"))
                .isEqualTo(ScheduleMessages.of(Locale.getDefault()).get(ROSTER, "fallback"));
    }

    @Test
    @DisplayName("should decode the character references some translations spell letters with")
    void shouldDecodeReferences_forPolishMessage() {
        ScheduleMessages polish = ScheduleMessages.of(Locale.of("pl"));

        // Both are hover texts of an appointment, which the page sets as they are.
        assertThat(polish.get(ROSTER, "fallback")).isEqualTo("Dy\u017curuj\u0105cy Stan:");
        assertThat(polish.get("global.billingtag", "fallback")).isEqualTo("op\u0142ata");
    }

    @ParameterizedTest(name = "{0} reads as {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "<u>V</u>oir l'horaire|Voir l'horaire",
            "Tydzi&#X119;|Tydzi\u0119",
            "podmiot&#x0f3;w|podmiot\u00f3w",
            "caf&#233;|caf\u00e9",
            "Tom &amp; Jerry|Tom & Jerry",
            "&lt;none&gt;|<none>",
            "l&apos;heure|l'heure",
            "a&nbsp;b|a\u00a0b",
            "&#0;|&#0;",
            "&#xD800;|&#xD800;",
            "&#x110000;|&#x110000;",
            "&bogus;|&bogus;",
            "&#X0f3|&#X0f3",
            "plain|plain"})
    @DisplayName("plainText strips markup and decodes only valid character references")
    void shouldDecodeOnlyValidReferences_whenReadingPlainText(String raw, String expected) {
        assertThat(ScheduleMessages.plainText(raw)).isEqualTo(expected);
    }

    @Test
    @DisplayName("plainText keeps a blank or missing message blank")
    void shouldReturnBlank_forBlankMessage() {
        assertThat(ScheduleMessages.plainText(null)).isEmpty();
        assertThat(ScheduleMessages.plainText("")).isEmpty();
    }
}
