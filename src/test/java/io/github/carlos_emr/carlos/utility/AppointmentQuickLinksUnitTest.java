/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.managers.model.QuickLink;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class AppointmentQuickLinksUnitTest {
    @Test
    void shouldAcceptMixedCaseAsciiWebSchemesAndOrdinaryLocalLinks() {
        assertThat(AppointmentQuickLinks.valid(List.of(
                new QuickLink("Clinic", "HtTpS://example.org/"),
                new QuickLink("Local", "/home"),
                new QuickLink("Portal", "HTTP://example.org/")))).isTrue();
        assertThat(AppointmentQuickLinks.allowed("httpſ://example.org/")).isFalse();
        assertThat(AppointmentQuickLinks.allowed("ftp://example.org/")).isFalse();
        assertThat(AppointmentQuickLinks.allowed("http://example.org:65536/")).isFalse();
        assertThat(AppointmentQuickLinks.allowed("https://example.org/a b")).isFalse();
        assertThat(AppointmentQuickLinks.valid(null)).isFalse();
        assertThat(AppointmentQuickLinks.valid(Collections.singletonList(null))).isFalse();
        assertThat(AppointmentQuickLinks.valid(List.of(new QuickLink("Empty", null)))).isFalse();
    }
}
