/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Whether DHDR is offered, and what an administrator still has to finish when it is enabled but
 * cannot be searched.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrAvailabilityResolverUnitTest {

    private final DhdrSettingsLoader settingsLoader = mock(DhdrSettingsLoader.class);
    private final OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);

    private DhdrAvailabilityResolver resolver(String region) {
        return new DhdrAvailabilityResolver(new OneIdFeatureAvailability(() -> region), settingsLoader, profileLoader);
    }

    private static DhdrSettings settings(boolean enabled, String endpointValue, DhdrQueryProfile profile) {
        return new DhdrSettings(enabled, "DHDR", profile, endpointValue, "FHIR_iss", "PCOI_url", "hub.url",
                List.of(), DhdrSearchDefault.STANDARD, LocalDate.of(1900, 1, 1), 50, 1000, 120, 300,
                null, null, null, 1L);
    }

    private void oneIdProfile(boolean gateway, boolean stepUp) {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setGatewayEnabled(gateway);
        config.setStepUpEnabled(stepUp);
        when(profileLoader.loadActiveProfile()).thenReturn(
                Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, null)));
    }

    @Test
    @DisplayName("should not offer DHDR outside Ontario and not read its settings")
    void shouldReturnNotOntario_forOtherRegion() {
        DhdrAvailability availability = resolver("BC").resolve();

        assertThat(availability.state()).isEqualTo(DhdrAvailability.State.NOT_ONTARIO);
        verify(settingsLoader, never()).load();
    }

    @Test
    @DisplayName("should treat unreadable settings as not ready and log it once")
    void shouldReturnSchemaNotReady_andLogOnce() {
        when(settingsLoader.load()).thenThrow(new DataAccessResourceFailureException("FAKE missing table"));
        DhdrAvailabilityResolver resolver = resolver("ON");

        try (LogCapture capture = LogCapture.forLogger(DhdrAvailabilityResolver.class)) {
            assertThat(resolver.resolve().state()).isEqualTo(DhdrAvailability.State.SCHEMA_NOT_READY);
            assertThat(resolver.resolve().state()).isEqualTo(DhdrAvailability.State.SCHEMA_NOT_READY);

            assertThat(capture.messages()).hasSize(1);
            assertThat(capture.messages().get(0)).contains(DhdrAvailabilityResolver.MIGRATION)
                    .doesNotContain("FAKE missing table");
        }
    }

    @Test
    @DisplayName("should treat a missing settings row as not ready")
    void shouldReturnSchemaNotReady_whenRowMissing() {
        when(settingsLoader.load()).thenReturn(Optional.empty());

        assertThat(resolver("ON").resolve().state()).isEqualTo(DhdrAvailability.State.SCHEMA_NOT_READY);
    }

    @Test
    @DisplayName("should report DHDR switched off")
    void shouldReturnDisabled_whenSwitchedOff() {
        when(settingsLoader.load()).thenReturn(Optional.of(settings(false, "dhdr/Bundle",
                DhdrQueryProfile.DOCUMENT_BUNDLE_2025)));

        DhdrAvailability availability = resolver("ON").resolve();

        assertThat(availability.state()).isEqualTo(DhdrAvailability.State.DISABLED);
        assertThat(availability.isEnabled()).isFalse();
    }

    @Test
    @DisplayName("should name everything that is missing")
    void shouldListMissing_whenSetupIncomplete() {
        when(settingsLoader.load()).thenReturn(Optional.of(settings(true, null, null)));
        oneIdProfile(false, false);

        DhdrAvailability availability = resolver("ON").resolve();

        assertThat(availability.state()).isEqualTo(DhdrAvailability.State.NOT_SET_UP);
        assertThat(availability.isEnabled()).isTrue();
        assertThat(availability.missing()).containsExactly(DhdrAvailability.Missing.ENDPOINT_VALUE,
                DhdrAvailability.Missing.QUERY_PROFILE, DhdrAvailability.Missing.ONE_ID_GATEWAY,
                DhdrAvailability.Missing.ONE_ID_STEP_UP);
    }

    @Test
    @DisplayName("should count an unreadable ONE ID profile as missing")
    void shouldListOneIdProfile_whenUnreadable() {
        when(settingsLoader.load()).thenReturn(Optional.of(settings(true, "dhdr/Bundle",
                DhdrQueryProfile.DOCUMENT_BUNDLE_2025)));
        when(profileLoader.loadActiveProfile()).thenThrow(new IllegalStateException("FAKE"));

        DhdrAvailability availability = resolver("ON").resolve();

        assertThat(availability.missing()).containsExactly(DhdrAvailability.Missing.ONE_ID_PROFILE);
    }

    @Test
    @DisplayName("should be available when everything is set up")
    void shouldReturnAvailable_whenComplete() {
        when(settingsLoader.load()).thenReturn(Optional.of(settings(true, "dhdr/Bundle",
                DhdrQueryProfile.DOCUMENT_BUNDLE_2025)));
        oneIdProfile(true, true);

        DhdrAvailability availability = resolver("ON").resolve();

        assertThat(availability.isAvailable()).isTrue();
        assertThat(availability.missing()).isEmpty();
        assertThat(availability.settings().endpointValue()).isEqualTo("dhdr/Bundle");
    }
}
