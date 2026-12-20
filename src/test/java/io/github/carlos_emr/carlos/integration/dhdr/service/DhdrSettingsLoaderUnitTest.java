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

import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConfigDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The settings row read into the values the search uses, with the defaults that stand in for
 * blank or unusable values.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrSettingsLoaderUnitTest {

    private static DhdrConfig config() {
        DhdrConfig config = new DhdrConfig();
        config.setEnabled(true);
        config.setServiceLabel(" FAKE label ");
        config.setQueryProfile("DOCUMENT_BUNDLE_2023");
        config.setEndpointValue(" dhdr/Bundle ");
        config.setConsentTarget("https://a.example.test, https://b.example.test,,https://a.example.test");
        config.setDefaultSearchMode("DATE_RANGE");
        config.setDefaultRangeFromDaysAgo(30);
        config.setDefaultRangeToDaysAgo(0);
        config.setAllEventsFromDate(LocalDate.of(2001, 1, 1));
        config.setPageSize(25);
        config.setMaxEvents(500);
        config.setSearchDeadlineSeconds(90);
        config.setMinTokenSecondsForOverride(240);
        config.setVersion(3L);
        return config;
    }

    @Test
    @DisplayName("should read every value of the row")
    void shouldReadRow_intoSettings() {
        DhdrConfigDao dao = mock(DhdrConfigDao.class);
        when(dao.findSingleton()).thenReturn(Optional.of(config()));

        DhdrSettings settings = new DhdrSettingsLoader(dao).load().orElseThrow();

        assertThat(settings.enabled()).isTrue();
        assertThat(settings.serviceLabel()).isEqualTo("FAKE label");
        assertThat(settings.queryProfile()).isEqualTo(DhdrQueryProfile.DOCUMENT_BUNDLE_2023);
        assertThat(settings.endpointValue()).isEqualTo("dhdr/Bundle");
        assertThat(settings.consentTargets()).containsExactly("https://a.example.test", "https://b.example.test");
        assertThat(settings.defaultPeriod()).isEqualTo(new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE,
                config().getDefaultSearchDays(), 30, 0));
        assertThat(settings.allEventsFromDate()).isEqualTo(LocalDate.of(2001, 1, 1));
        assertThat(settings.pageSize()).isEqualTo(25);
        assertThat(settings.maxEvents()).isEqualTo(500);
        assertThat(settings.searchDeadlineSeconds()).isEqualTo(90);
        assertThat(settings.minTokenSecondsForOverride()).isEqualTo(240);
        assertThat(settings.version()).isEqualTo(3L);
    }

    @Test
    @DisplayName("should fall back to the defaults for blank, unknown or unusable values")
    void shouldUseDefaults_forBlankOrUnusableValues() {
        DhdrConfig config = config();
        config.setServiceLabel(" ");
        config.setQueryProfile("NOT_A_PROFILE");
        config.setEndpointValue(" ");
        config.setFhirIssuerToolbarKey(null);
        config.setPcoiToolbarKey("");
        config.setCmsToolbarKey(null);
        config.setConsentTarget(null);
        config.setDefaultRangeFromDaysAgo(null);
        config.setAllEventsFromDate(null);

        DhdrSettings settings = DhdrSettingsLoader.toSettings(config);

        assertThat(settings.serviceLabel()).isEqualTo(DhdrConfig.DEFAULT_SERVICE_LABEL);
        assertThat(settings.queryProfile()).isNull();
        assertThat(settings.endpointValue()).isNull();
        assertThat(settings.hasEndpointValue()).isFalse();
        assertThat(settings.fhirIssuerToolbarKey()).isEqualTo(DhdrConfig.DEFAULT_FHIR_ISSUER_TOOLBAR_KEY);
        assertThat(settings.pcoiToolbarKey()).isEqualTo(DhdrConfig.DEFAULT_PCOI_TOOLBAR_KEY);
        assertThat(settings.cmsToolbarKey()).isEqualTo(DhdrConfig.DEFAULT_CMS_TOOLBAR_KEY);
        assertThat(settings.consentTargets()).isEmpty();
        assertThat(settings.defaultPeriod()).isEqualTo(DhdrSearchDefault.STANDARD);
        assertThat(settings.allEventsFromDate()).isEqualTo(DhdrConfig.DEFAULT_ALL_EVENTS_FROM_DATE);
    }

    @Test
    @DisplayName("should answer empty when the row is missing")
    void shouldReturnEmpty_whenRowMissing() {
        DhdrConfigDao dao = mock(DhdrConfigDao.class);
        when(dao.findSingleton()).thenReturn(Optional.empty());

        assertThat(new DhdrSettingsLoader(dao).load()).isEmpty();
    }
}
