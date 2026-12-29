/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * In a multisite clinic the Schedule Workspace draws, counts and labels by site exactly as the
 * legacy day sheet and month cell do (#7452); without multisite scheduling nothing is filtered.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleSiteScope")
class ScheduleSiteScopeUnitTest {

    private static final String CLINIC = "FAKE Clinic";
    private static final String ANNEX = "FAKE Annex";

    private static ScheduleSiteScope scope(String selected) {
        return new ScheduleSiteScope(true, List.of(CLINIC, ANNEX), selected, Map.of(CLINIC, "#00ff00"),
                Map.of(CLINIC, "FC"), List.of(), List.of());
    }

    @Test
    @DisplayName("a single-site clinic draws and counts every appointment and shows no shift site")
    void shouldFilterNothing_forSingleSite() {
        ScheduleSiteScope single = ScheduleSiteScope.SINGLE_SITE;

        assertThat(single.multisites()).isFalse();
        assertThat(single.shows(null)).isTrue();
        assertThat(single.shows("FAKE Elsewhere")).isTrue();
        assertThat(single.counts("FAKE Elsewhere")).isTrue();
        assertThat(single.shiftSite(CLINIC)).isNull();
        assertThat(single.offered()).isEmpty();
        assertThat(single.selected()).isNull();
    }

    @Test
    @DisplayName("with no site selected, only appointments at an offered site are drawn")
    void shouldShowOfferedSitesOnly_whenNoSiteSelected() {
        ScheduleSiteScope all = scope(null);

        assertThat(all.shows(CLINIC)).isTrue();
        assertThat(all.shows(" " + ANNEX + " ")).isTrue();
        assertThat(all.shows("FAKE Elsewhere")).isFalse();
        assertThat(all.shows(null)).isFalse();
        assertThat(all.shows("")).isFalse();
    }

    @Test
    @DisplayName("with a site selected, only that site's appointments are drawn")
    void shouldShowSelectedSiteOnly_whenSiteSelected() {
        ScheduleSiteScope clinic = scope(CLINIC);

        assertThat(clinic.shows(CLINIC)).isTrue();
        assertThat(clinic.shows(ANNEX)).isFalse();
        assertThat(clinic.shows(null)).isFalse();
    }

    @Test
    @DisplayName("the header counts exactly the appointments drawn, never one at a site the login is not offered")
    void shouldCountDrawnOnly_forHeaderCount() {
        assertThat(scope(null).counts(CLINIC)).isTrue();
        assertThat(scope(null).counts(" " + ANNEX)).isTrue();
        assertThat(scope(null).counts("FAKE Elsewhere")).isFalse();
        assertThat(scope(null).counts(null)).isFalse();
        assertThat(scope(CLINIC).counts(CLINIC + " ")).isTrue();
        assertThat(scope(CLINIC).counts(ANNEX)).isFalse();
        assertThat(scope(CLINIC).counts(null)).isFalse();
    }

    @Test
    @DisplayName("a working day's site is shown only when offered and, with a site selected, that site")
    void shouldShowShiftSite_onlyWhenOfferedAndSelected() {
        assertThat(scope(null).shiftSite(ANNEX)).isEqualTo(ANNEX);
        assertThat(scope(null).shiftSite(ANNEX + " ")).isEqualTo(ANNEX);
        assertThat(scope(CLINIC).shiftSite(CLINIC)).isEqualTo(CLINIC);
        assertThat(scope(CLINIC).shiftSite(ANNEX)).isNull();
        assertThat(scope(null).shiftSite("NONE")).isNull();
        assertThat(scope(null).shiftSite("FAKE Elsewhere")).isNull();
        assertThat(scope(null).shiftSite(null)).isNull();
    }

    @Test
    @DisplayName("a column's day names its site whichever site is selected, and only one this login is offered")
    void shouldNameTheDaySite_whicheverSiteIsSelected() {
        assertThat(scope(null).daySite(ANNEX + " ")).isEqualTo(ANNEX);
        // The appointments of the other site are hidden then, so only the heading can say where the provider is.
        assertThat(scope(CLINIC).daySite(ANNEX)).isEqualTo(ANNEX);
        assertThat(scope(null).daySite("NONE")).isNull();
        assertThat(scope(null).daySite("FAKE Elsewhere")).isNull();
        assertThat(scope(null).daySite(null)).isNull();
        assertThat(ScheduleSiteScope.SINGLE_SITE.daySite(CLINIC)).isNull();
    }
}
