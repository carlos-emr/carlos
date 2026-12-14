/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The per-clinic on-switch: the mode setting and which public bases each mode accepts. FAKE names only. */
@Tag("unit")
class PortalMyCarlosModeUnitTest {
    private static PortalMyCarlosMode.Mode mode(String value) {
        return PortalMyCarlosMode.mode(key -> PortalMyCarlosMode.KEY.equals(key) ? value : null);
    }

    @Test
    void shouldBeOff_whenModeIsAbsentOrBlank() {
        assertThat(PortalMyCarlosMode.mode(key -> null)).isEqualTo(PortalMyCarlosMode.Mode.OFF);
        assertThat(mode("")).isEqualTo(PortalMyCarlosMode.Mode.OFF);
        assertThat(mode("   ")).isEqualTo(PortalMyCarlosMode.Mode.OFF);
        assertThat(PortalMyCarlosMode.mode(Map.<String, String>of()::get)).isEqualTo(PortalMyCarlosMode.Mode.OFF);
    }

    @Test
    void shouldParseEachMode_whenWrittenExactly() {
        assertThat(mode("off")).isEqualTo(PortalMyCarlosMode.Mode.OFF);
        assertThat(mode("demo")).isEqualTo(PortalMyCarlosMode.Mode.DEMO);
        assertThat(mode("clinic")).isEqualTo(PortalMyCarlosMode.Mode.CLINIC);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Clinic", "DEMO", " clinic", "clinic ", "on", "true", "production", "demo,clinic", "0"})
    void shouldRefuseAnyOtherWord_asAConfigurationError(String value) {
        assertThatThrownBy(() -> mode(value)).isInstanceOf(PatientPortalConfigurationException.class)
                .hasMessage(PortalMyCarlosMode.KEY + " must be off, demo or clinic");
    }

    @Test
    void shouldAcceptNoBase_whenModeIsOff() {
        assertThatThrownBy(() -> PortalMyCarlosMode.canonicalPublicBase(PortalMyCarlosMode.Mode.OFF, "https://localhost"))
                .isInstanceOf(PatientPortalConfigurationException.class);
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.OFF, "https://portal.clinic.example.ca")).isFalse();
    }

    @Test
    void shouldKeepDemoToLocalhostOnly_whenModeIsDemo() {
        assertThat(PortalMyCarlosMode.canonicalPublicBase(PortalMyCarlosMode.Mode.DEMO, "https://localhost:8455/patient"))
                .isEqualTo("https://localhost:8455/patient");
        for (String real : new String[] {"https://portal.clinic.example.ca", "https://portal.clinic.example.ca/patient",
                "https://192.0.2.10", "https://portal.lan"}) {
            assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.DEMO, real)).as(real).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://portal.clinic.example.ca", "https://portal.clinic.example.ca/patient",
            "https://portal.clinic.example.ca:8443", "https://portal.clinic.example.ca:8443/a_b-9/Z",
            "https://clinic-portal.example.ca/p", "https://xn--portal-9ua.example.ca", "https://a.bc", "https://a1.b2.c3.example.ca/x/y/z"})
    void shouldAcceptCanonicalPublicName_whenModeIsClinic(String base) {
        assertThat(PortalMyCarlosMode.canonicalPublicBase(PortalMyCarlosMode.Mode.CLINIC, base)).isEqualTo(base);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // not a public DNS name: localhost, loopback, IP literals in every spelling, a single label
            "https://localhost", "https://localhost:8455/patient", "https://foo.localhost", "https://127.0.0.1", "https://10.0.0.5",
            "https://192.168.1.20/patient", "https://169.254.1.1", "https://[::1]", "https://[fe80::1]", "https://2130706433",
            "https://0x7f.0.0.1", "https://0177.0.0.1", "https://127.1", "https://portal", "https://portalhost",
            // the private-network and reserved conventions, refused outright
            "https://portal.local", "https://portal.lan", "https://portal.home", "https://portal.internal", "https://portal.intranet",
            "https://portal.corp", "https://portal.localdomain", "https://portal.home.arpa", "https://portal.test",
            "https://portal.example", "https://portal.invalid", "https://portal.onion", "https://portal.private",
            // wildcard-DNS names that resolve to an embedded (here private or loopback) address
            "https://192.168.1.10.nip.io", "https://app.10.0.0.5.nip.io", "https://10-0-0-5.sslip.io", "https://app-10-0-0-5.nip.io",
            "https://0a000005.nip.io", "https://lvh.me", "https://portal.lvh.me", "https://portal.localtest.me",
            "https://portal.10.0.0.5.example.ca", "https://portal-192-168-1-10.example.ca"})
    void shouldRefusePrivateAndLoopbackNames_whenModeIsClinic(String base) {
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, base)).as(base).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://portal.clinic.example.ca", "portal.clinic.example.ca", "", "https://", "https:///patient",
            "https://portal.clinic.example.ca?x=1", "https://portal.clinic.example.ca/patient?x=1",
            "https://portal.clinic.example.ca#frag", "https://portal.clinic.example.ca/patient#frag",
            "https://user@portal.clinic.example.ca", "https://user:pw@portal.clinic.example.ca",
            "https://portal.clinic.example.ca:443", "https://portal.clinic.example.ca:443/patient", "https://portal.clinic.example.ca:0",
            "https://portal.clinic.example.ca:0443", "https://portal.clinic.example.ca:65536", "https://portal.clinic.example.ca:",
            "https://portal.clinic.example.ca/a/../patient", "https://portal.clinic.example.ca/patient/",
            "https://portal.clinic.example.ca//patient", "https://portal.clinic.example.ca/%70atient",
            "https://portal.clinic.example.ca/é", "https://Portal.Clinic.Example.CA", "https://PORTAL.clinic.example.ca/patient",
            "https://portal.clinic.example.ca.", "https://-portal.clinic.example.ca", "https://portal-.clinic.example.ca",
            "https://portal..clinic.example.ca", "https://portal_x.clinic.example.ca", "https://portal.clinic.example.c0m",
            "https://portal.clinic.example.ca/pat ient", "https://portal.clinic.example.ca\\patient"})
    void shouldRefuseNoncanonicalForms_whenModeIsClinic(String base) {
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, base)).as(base).isFalse();
    }

    @Test
    void shouldRefuseNullAndOverlongBases_whenModeIsClinic() {
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, null)).isFalse();
        String host = "https://portal.clinic.example.ca";
        String longest = host + "/" + "x".repeat(1024 - host.length() - 1);
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, longest)).isTrue();
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, longest + "x")).isFalse();
        String longName = "https://" + ("a".repeat(60) + ".").repeat(5) + "ca";
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, longName)).isFalse();
    }

    @Test
    void shouldCheckEveryLabel_whenANameHasAsManyLabelsAsFit() {
        // 125 one-letter labels and "ca" is a 252-character name, the most labels a name may have; one more is too long.
        String most = "https://" + "a.".repeat(125) + "ca";
        assertThat(PortalMyCarlosMode.canonicalPublicBase(PortalMyCarlosMode.Mode.CLINIC, most)).isEqualTo(most);
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, "https://" + "a.".repeat(126) + "ca")).isFalse();
        // The same labels in a 1024-byte value, the longest read, are refused without exhausting the stack.
        String widest = "https://" + "a.".repeat(507) + "ca";
        assertThat(widest.length()).isEqualTo(1024);
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, widest)).isFalse();
        assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, "https://" + "a.".repeat(125) + "c")).isFalse();
    }

    @Test
    void shouldNameNoValue_whenARefusalIsReported() {
        assertThatThrownBy(() -> PortalMyCarlosMode.canonicalClinicPublicBase("https://FAKE-secret-host.local/patient"))
                .isInstanceOf(PatientPortalConfigurationException.class)
                .hasMessageNotContaining("FAKE-secret-host");
    }

    @Test
    void shouldNotLoosenEitherMode_whenTheOtherModesBasesAreTried() {
        for (String demo : new String[] {"https://localhost", "https://localhost:8455/patient"}) {
            assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.DEMO, demo)).isTrue();
            assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, demo)).isFalse();
        }
        for (String clinic : new String[] {"https://portal.clinic.example.ca", "https://portal.clinic.example.ca:8443/patient"}) {
            assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.CLINIC, clinic)).isTrue();
            assertThat(PortalMyCarlosMode.acceptable(PortalMyCarlosMode.Mode.DEMO, clinic)).isFalse();
        }
    }
}
