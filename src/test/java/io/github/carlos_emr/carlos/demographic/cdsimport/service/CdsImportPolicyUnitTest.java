/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;

import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

@Tag("unit")
class CdsImportPolicyUnitTest {
    private final CdsImportCommand command =
            new CdsImportCommand(
                    Path.of("/source/patient.xml"),
                    "request",
                    "T099",
                    null,
                    null,
                    "source",
                    "omd-5.2",
                    false,
                    false,
                    false,
                    0,
                    null,
                    false);

    @Test
    void shouldRejectMixedNormalizationPolicy_whenZoneOrNativeRepresentationChanges() {
        Properties first = new Properties();
        first.setProperty("cds.import.clinicalZone", "America/Toronto");
        String accepted = config(first).normalizationPolicyDigest(command);
        Properties zone = new Properties();
        zone.putAll(first);
        zone.setProperty("cds.import.clinicalZone", "UTC");
        Properties mapping = new Properties();
        mapping.putAll(first);
        mapping.setProperty("cds.import.mapping.restoreArchivedAllergies", "true");
        assertThat(config(zone).normalizationPolicyDigest(command)).isNotEqualTo(accepted);
        assertThat(config(mapping).normalizationPolicyDigest(command)).isNotEqualTo(accepted);
    }

    @Test
    void shouldKeepPolicyStable_whenTheRetiredNoteSizeIsStillSet() {
        // The note size is no longer a policy: a deployment that still sets it gets the same
        // digest as one that does not.
        Properties first = new Properties();
        first.setProperty("cds.import.clinicalZone", "America/Toronto");
        String accepted = config(first).normalizationPolicyDigest(command);
        Properties retired = new Properties();
        retired.putAll(first);
        retired.setProperty("cds.import.native.maxNoteBytes", "131072");
        assertThat(config(retired).normalizationPolicyDigest(command)).isEqualTo(accepted);
    }

    @Test
    void shouldKeepPolicyStable_whenOnlyResourcesOrLiveDelegationChange() {
        String accepted = config(new Properties()).normalizationPolicyDigest(command);
        Properties later = new Properties();
        later.setProperty("cds.import.maxSourceBytes", "999999");
        later.setProperty("cds.import.enabled", "false");
        later.setProperty("cds.import.cliHeapMiB", "1024");
        later.setProperty("cds.import.operator.operator.providers", "T099,T002");
        assertThat(config(later).normalizationPolicyDigest(command)).isEqualTo(accepted);
    }

    @Test
    void shouldBindMappingOverridesForThisSource_whenOtherSourceRegistrationChanges() {
        String accepted = config(new Properties()).normalizationPolicyDigest(command);
        Properties other = new Properties();
        other.setProperty("cds.import.source.another.mapping.status", "custom");
        assertThat(config(other).normalizationPolicyDigest(command)).isEqualTo(accepted);
        other.setProperty("cds.import.source.source.mapping.status", "custom");
        assertThat(config(other).normalizationPolicyDigest(command)).isNotEqualTo(accepted);
    }

    @Test
    void shouldRefuseMismatchedNativeCalendar_withoutChangingSharedJvmDefaults() {
        var previous = java.time.ZoneId.systemDefault();
        Properties properties = new Properties();
        properties.setProperty("cds.import.enabled", "true");
        String different =
                previous.getRules().equals(java.time.ZoneId.of("UTC").getRules())
                        ? "America/Toronto"
                        : "UTC";
        properties.setProperty("cds.import.clinicalZone", different);
        assertThatThrownBy(() -> config(properties).requireEnabled())
                .isInstanceOf(CdsImportException.class)
                .hasMessageContaining("IMPORT_RUNTIME_ZONE_MISMATCH");
        assertThat(java.time.ZoneId.systemDefault()).isEqualTo(previous);
        properties.setProperty("cds.import.clinicalZone", previous.getId());
        assertThatCode(() -> config(properties).requireEnabled()).doesNotThrowAnyException();
        properties.setProperty("cds.import.clinicalZone", "Invalid/ConfiguredZone");
        assertThatThrownBy(() -> config(properties).requireEnabled())
                .isInstanceOf(CdsImportException.class)
                .hasMessageContaining("IMPORT_CLINICAL_ZONE_INVALID");
    }

    @Test
    void shouldRefuseAnImportAttempt_whenTheNativeBaselineKeyIsNotConfigured() {
        // IMP-1: a unit must never commit an unsealed field witness.
        for (String[] settings :
                new String[][] {
                    {},
                    {"cds.nativeBaseline.activeKey", "k2026a"},
                    {"cds.nativeBaseline.keyRoot", "relative/keys", "cds.nativeBaseline.activeKey", "k"},
                    {"cds.nativeBaseline.keyRoot", "/nonexistent/cds-keys", "cds.nativeBaseline.activeKey", "k"},
                    {"cds.nativeBaseline.keyRoot", "/nonexistent/cds-keys", "cds.nativeBaseline.activeKey", "../k"}
                }) {
            Properties properties = new Properties();
            for (int i = 0; i < settings.length; i += 2)
                properties.setProperty(settings[i], settings[i + 1]);
            assertThatThrownBy(() -> config(properties).requireNativeBaselineKey())
                    .isInstanceOf(CdsImportException.class)
                    .hasMessage("NATIVE_BASELINE_KEY_UNAVAILABLE");
        }
    }

    @Test
    void shouldRequireExplicitClinicalZone_whenImportAdmissionIsEnabled() {
        Properties properties = new Properties();
        properties.setProperty("cds.import.enabled", "true");
        for (String zone : new String[] {"", "   "}) {
            properties.setProperty("cds.import.clinicalZone", zone);
            assertThatThrownBy(() -> config(properties).requireEnabled())
                    .isInstanceOf(CdsImportException.class)
                    .hasMessage("IMPORT_CLINICAL_ZONE_REQUIRED");
        }
    }

    private static CdsImportConfigurationService config(Properties properties) {
        return new CdsImportConfigurationService(properties);
    }
}
