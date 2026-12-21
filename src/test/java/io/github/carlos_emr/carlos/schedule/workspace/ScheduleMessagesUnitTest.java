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
}
