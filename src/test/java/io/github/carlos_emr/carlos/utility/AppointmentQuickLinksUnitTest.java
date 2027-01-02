/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.model.QuickLink;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class AppointmentQuickLinksUnitTest {
    @Test
    void shouldRefuseALink_longerThanItsColumns() {
        String address = "https://example.org/";
        String longest = address + "a".repeat(255 - address.length());
        // A column counts characters; an emoji is one character and two UTF-16 units.
        String name = "\uD83D\uDE00".repeat(64);

        assertThat(AppointmentQuickLinks.valid(List.of(new QuickLink(name, longest)))).isTrue();
        assertThat(AppointmentQuickLinks.valid(List.of(new QuickLink(name + "x", longest)))).isFalse();
        assertThat(AppointmentQuickLinks.valid(List.of(new QuickLink("Clinic", longest + "a")))).isFalse();
    }

    @Test
    void shouldFollowALink_whosePatientDetailsMakeItLonger() {
        // The limit is on what is stored. The address opened from the schedule is never stored.
        assertThat(AppointmentQuickLinks.allowed("https://example.org/?id=" + "1".repeat(300))).isTrue();
    }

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

    @ParameterizedTest
    @ValueSource(strings = {"https://example.invalid/test?x=2", "http://localhost:8080/", "/provider/new", "../forms",
            "${contextPath}/patient?id=${demographicId}"})
    void shouldAllowALink_toAWebOrLocalDestination(String url) {
        assertThat(AppointmentQuickLinks.allowed(url)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "//example.invalid", "\\\\server", "file:/tmp/report", "data:text/plain,x",
            "javascript:void(0)", "https://user@example.invalid", "http:/missing", "http://example.invalid/\n",
            "https://example.invalid:70000"})
    void shouldRefuseALink_toAnythingElse(String url) {
        assertThat(AppointmentQuickLinks.allowed(url)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"example.org", "localhost.example.org", "192.168.1.20.example.org", "172.32.0.1",
            "169.255.0.1", "[2001:db8::1]", "[2001:db8::1%25FAKE]", "2130706433", "0x08080808", "010.0.0.1"})
    void shouldRequireHttps_forExternalHealthNumberAndVersionLinks(String host) {
        String address = "hTtP://" + host + "/?hin=${demographicHin}";
        assertThat(AppointmentQuickLinks.validate(address)).isEqualTo(AppointmentQuickLinks.Validation.HTTPS_REQUIRED);
        assertThat(AppointmentQuickLinks.allowed("http://" + host + "/${demographicVer}")).isFalse();
        assertThat(AppointmentQuickLinks.allowed("HTTPS://" + host + "/?hin=${demographicHin}")).isTrue();
        assertThat(AppointmentQuickLinks.allowed("http://" + host + "/?id=${demographicId}")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/page", "page", "${contextPath}/page", "http://localhost:8080", "http://clinic-1",
            "http://127.0.0.2", "http://192.168.1.20", "http://10.0.0.1", "http://172.16.0.1", "http://172.31.255.255",
            "http://169.254.1.2", "http://[::1]:8080", "http://[fe80::1]",
            "http://[fe80::1%25FAKE]", "http://[fd00::1]", "http://[fc00::1]"})
    void shouldAllowLocalDestinations_withHealthDetails(String address) {
        assertThat(AppointmentQuickLinks.allowed(address + "?hin=${demographicHin}&ver=${demographicVer}")).isTrue();
    }

    @Test
    void shouldRecheckTheHost_whenPlaceholdersHaveBeenExpanded() {
        assertThat(AppointmentQuickLinks.validate("http://example.org/?ver=FAKE", true))
                .isEqualTo(AppointmentQuickLinks.Validation.HTTPS_REQUIRED);
        assertThat(AppointmentQuickLinks.validate("//example.org/?ver=FAKE", true))
                .isEqualTo(AppointmentQuickLinks.Validation.INVALID);
    }

    @Test
    void shouldAllowOnlyExistingCopies_whenReplacingTheList() {
        String url = "http://example.org/?hin=${demographicHin}";
        var stored = List.of(new ProviderPreference.QuickLink("FAKE", url));
        var link = new QuickLink("FAKE", url);
        assertThat(AppointmentQuickLinks.valid(List.of(link))).isFalse();
        assertThat(AppointmentQuickLinks.requiresHttps(List.of(link), stored)).isFalse();
        assertThat(AppointmentQuickLinks.requiresHttps(List.of(link, link), stored)).isTrue();
        assertThat(AppointmentQuickLinks.requiresHttps(List.of(new QuickLink("FAKE", url + "&new")), stored)).isTrue();
        assertThat(AppointmentQuickLinks.requiresHttps(List.of(), stored)).isFalse();
    }
}
