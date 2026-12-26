/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Guards the documented startup smoke-test defaults in {@code carlos.properties}.
 *
 * @since 2026-05-20
 */
@DisplayName("CARLOS runtime property defaults")
@Tag("unit")
@Tag("read")
class CarlosPropertiesRuntimeDefaultsTest extends CarlosUnitTestBase {

    /**
     * Classpath resource name for the runtime defaults properties.
     * Loaded via the test's ClassLoader rather than a filesystem path to
     * keep this test independent of the working directory and build layout.
     */
    private static final String CARLOS_PROPERTIES_RESOURCE = "carlos.properties";

    private static final List<String> SMOKE_TEST_DEFAULT_KEYS = List.of(
            "FAX_INCOMING_DIR",
            "PREVENTION_FILE",
            "WAF_TRUSTED_PROXY_IPS",
            "WAF_TRUSTED_PROXY_CIDRS",
            "INACTIVITY_LIMIT_MINS",
            "sec.token.manager",
            "APPT_SHOW_FULL_NAME",
            "display_timeline",
            "WORKFLOW",
            "view.appointmentdaysheetbutton");

    private static final List<String> STARTUP_DERIVED_DOCUMENT_PATH_KEYS = List.of(
            "DOCUMENT_CACHE_DIR",
            "TMP_DIR",
            "OMD_hrm",
            "OMD_downloads");

    @Test
    @DisplayName("should declare smoke-test runtime defaults in carlos properties")
    void shouldDeclareSmokeTestRuntimeDefaults_inCarlosProperties() throws IOException {
        String content = readCarlosPropertiesContent();
        Properties properties = loadCarlosProperties();

        assertThat(content).contains("# Smoke-test runtime defaults");
        assertThat(properties.stringPropertyNames()).containsAll(SMOKE_TEST_DEFAULT_KEYS);
        assertThat(properties.stringPropertyNames())
                .doesNotContainAnyElementsOf(STARTUP_DERIVED_DOCUMENT_PATH_KEYS);
        assertThat(properties.getProperty("FAX_INCOMING_DIR")).isEmpty();
        assertThat(properties.getProperty("PREVENTION_FILE")).isEmpty();
        assertThat(properties.getProperty("WAF_TRUSTED_PROXY_IPS")).isEmpty();
        assertThat(properties.getProperty("WAF_TRUSTED_PROXY_CIDRS")).isEmpty();
        assertThat(properties.getProperty("INACTIVITY_LIMIT_MINS")).isEqualTo("60");
        assertThat(properties.getProperty("sec.token.manager")).isEmpty();
        assertThat(properties.getProperty("APPT_SHOW_FULL_NAME")).isEqualTo("false");
        assertThat(properties.getProperty("display_timeline")).isEqualTo("true");
        assertThat(properties.getProperty("WORKFLOW")).isEqualTo("no");
        assertThat(properties.getProperty("view.appointmentdaysheetbutton")).isEqualTo("off");
    }

    /**
     * The status pull-down on add/edit appointment and the admin "Appointment Status
     * Setting" link are both gated on this key; without it new appointments silently
     * default to status {@code t} and the status codes cannot be edited.
     */
    @Test
    @DisplayName("should enable appointment status editing by default in carlos properties")
    void shouldEnableAppointmentStatusEditing_byDefault() throws IOException {
        assertThat(loadCarlosProperties().getProperty("ENABLE_EDIT_APPT_STATUS")).isEqualTo("yes");
    }

    /**
     * Clinic features the OSCAR installer switched on for every install. The stock file
     * carried the pre-installer template values (off), which alpha testers coming from OSCAR
     * reported as missing features; the packaged upgrade migrates the old stock lines once
     * (debian/carlos-emr.postinst, OSCAR_DEFAULTS).
     */
    @Test
    @DisplayName("should ship the OSCAR installer feature defaults in carlos properties")
    void shouldShipOscarInstallerFeatureDefaults_inCarlosProperties() throws IOException {
        Properties properties = loadCarlosProperties();

        for (String key : List.of(
                "new_flowsheet_enabled",
                "workflow_enhance",
                "rx_fax_enabled",
                "eform_signature_enabled",
                "eform_generator_indivica_signature_enabled",
                "eform_generator_indivica_print_enabled",
                "eform_generator_indivica_fax_enabled",
                "tickler_edit_enabled",
                "consultation_dynamic_labelling_enabled",
                "lab_req_include_chartno",
                "use_lab_clientreference",
                "ALLOW_UPDATE_DOCUMENT_CONTENT",
                "displayNotesOnScheduleScreen",
                "displayAlertsOnScheduleScreen",
                "privateConsentEnabled",
                "DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM")) {
            assertThat(properties.getProperty(key)).as(key).isNotNull();
            assertThat(properties.getProperty(key).trim()).as(key).isEqualTo("true");
        }
        assertThat(properties.getProperty("onare_labreqver")).isEqualTo("10");
        assertThat(properties.getProperty("invoice_due_date")).isEqualTo("30");
    }

    /** An operator who sets up eConsult reads this file first; the switch itself is on a page. */
    @Test
    @DisplayName("should point eConsult set-up at the settings page in carlos properties")
    void shouldPointToTheSettingsPage_forEconsultSetUp() throws IOException {
        Properties labels = new Properties();
        try (InputStream inputStream = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("oscarResources_en.properties")) {
            labels.load(inputStream);
        }

        assertThat(commentThatStartsWith("eConsult is set up on a page"))
                .contains("Administration > " + labels.getProperty("ereferral.admin.nav.title")
                        + " > " + labels.getProperty("ereferral.admin.nav.settings"))
                .contains(labels.getProperty("ereferral.admin.flag.contextualLaunchEnabled"))
                .contains("frontendEconsultUrl");
        assertThat(commentAbove("#carlosBaseUrl="))
                .contains("Rich Text Letter")
                .doesNotContainIgnoringCase("eConsult");
    }

    /** The comment lines directly above a setting, as one line of text. */
    private String commentAbove(String setting) throws IOException {
        List<String> comment = new ArrayList<>();
        for (String line : readCarlosPropertiesContent().lines().toList()) {
            if (line.startsWith(setting)) {
                return String.join(" ", comment);
            }
            if (line.startsWith("#")) {
                comment.add(line.substring(1).trim());
            } else {
                comment.clear();
            }
        }
        throw new IllegalStateException("Not in carlos.properties: " + setting);
    }

    /** A comment that belongs to no setting, as one line of text. */
    private String commentThatStartsWith(String text) throws IOException {
        String comment = readCarlosPropertiesContent().lines()
                .map(line -> line.startsWith("#") ? line.substring(1).trim() : "")
                .dropWhile(line -> !line.startsWith(text))
                .takeWhile(line -> !line.isEmpty())
                .collect(Collectors.joining(" "));
        assertThat(comment).as("comment that starts with: " + text).isNotEmpty();
        return comment;
    }

    private String readCarlosPropertiesContent() throws IOException {
        try (InputStream inputStream = openCarlosProperties()) {
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private Properties loadCarlosProperties() throws IOException {
        Properties properties = new Properties();
        try (Reader reader = new InputStreamReader(openCarlosProperties(), StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return properties;
    }

    private InputStream openCarlosProperties() {
        InputStream inputStream = Thread.currentThread()
                .getContextClassLoader()
                .getResourceAsStream(CARLOS_PROPERTIES_RESOURCE);
        if (inputStream == null) {
            throw new IllegalStateException("Missing classpath resource: " + CARLOS_PROPERTIES_RESOURCE);
        }
        return inputStream;
    }
}
