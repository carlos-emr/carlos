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

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSettingsUpdateCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConfigDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettingsSaveOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * How a checked DHDR settings form is applied to the settings row (plan section 13): refused
 * when the row is missing or has moved on since the form was rendered, left alone when nothing
 * differs, and otherwise written with the administrator, the time and one audit entry naming each
 * changed field's old and new value. Covers how the default period's mode decides which of its
 * numbers are written. The DAO is a mock, the row a real entity, the clock fixed, and
 * {@link LogAction} a static mock; every value is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrSettingsPersister")
class DhdrSettingsPersisterUnitTest {

    private static final Instant EARLIER = Instant.parse("2026-12-01T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final String PROVIDER = "999998";
    private static final String EARLIER_WRITER = "999997";
    private static final long STORED_VERSION = 4L;
    private static final String TARGET_1 = "http://fake.example/fhir/StructureDefinition/fake-dispense";
    private static final String TARGET_2 = "https://fake.example/fhir/StructureDefinition/fake-other";
    private static final String DISCLAIMER = "https://fake.example/disclaimer";
    private static final String FORMULARY = "https://fake.example/formulary";
    private static final String EAP = "https://fake.example/eap";
    private static final String SUMMARY_START = "DHDR settings changed: ";

    private final DhdrConfigDao dao = mock(DhdrConfigDao.class);
    private final LoggedInInfo loggedIn = mock(LoggedInInfo.class);
    private final DhdrSettingsPersister persister = new DhdrSettingsPersister(dao, Clock.fixed(NOW, ZoneOffset.UTC));

    private MockedStatic<LogAction> log;

    @BeforeEach
    void setUp() {
        log = mockStatic(LogAction.class);
        when(loggedIn.getLoggedInProviderNo()).thenReturn(PROVIDER);
    }

    @AfterEach
    void tearDown() {
        log.close();
    }

    /** The stored row, as the DAO reads it back at {@link #STORED_VERSION}. */
    private DhdrConfig stored() {
        DhdrConfig config = new DhdrConfig();
        config.setEnabled(false);
        config.setServiceLabel("FAKE DHDR Service");
        config.setQueryProfile("DOCUMENT_BUNDLE_2025");
        config.setEndpointValue("fake/dhdr-bundle");
        config.setFhirIssuerToolbarKey("FHIR_iss");
        config.setPcoiToolbarKey("PCOI_url");
        config.setCmsToolbarKey("hub.url");
        config.setConsentTarget(TARGET_1 + "," + TARGET_2);
        config.setDefaultSearchMode("DAYS_BACK");
        config.setDefaultSearchDays(120);
        config.setDefaultRangeFromDaysAgo(null);
        config.setDefaultRangeToDaysAgo(null);
        config.setAllEventsFromDate(LocalDate.of(1900, 1, 1));
        config.setPageSize(50);
        config.setMaxEvents(1000);
        config.setSearchDeadlineSeconds(120);
        config.setMinTokenSecondsForOverride(300);
        config.setDisclaimerInfoUrl(DISCLAIMER);
        config.setOdbFormularyUrl(FORMULARY);
        config.setEapUrl(EAP);
        config.setLastUpdateUser(EARLIER_WRITER);
        config.setLastUpdateDate(EARLIER);
        config.setVersion(STORED_VERSION);
        when(dao.findSingleton()).thenReturn(Optional.of(config));
        return config;
    }

    /** A checked form that starts out matching {@link #stored()}; a test changes what it is about. */
    private static final class Form {
        private long version = STORED_VERSION;
        private boolean enabled;
        private String serviceLabel = "FAKE DHDR Service";
        private DhdrQueryProfile queryProfile = DhdrQueryProfile.DOCUMENT_BUNDLE_2025;
        private String endpointValue = "fake/dhdr-bundle";
        private String fhirKey = "FHIR_iss";
        private String pcoiKey = "PCOI_url";
        private String cmsKey = "hub.url";
        private List<String> targets = List.of(TARGET_1, TARGET_2);
        private DhdrSearchDefault period = new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 120, null, null);
        private LocalDate allEventsFrom = LocalDate.of(1900, 1, 1);
        private int pageSize = 50;
        private int maxEvents = 1000;
        private int deadline = 120;
        private int minToken = 300;
        private String disclaimerUrl = DISCLAIMER;
        private String formularyUrl = FORMULARY;
        private String eapUrl = EAP;

        private DhdrSettingsUpdateCommand command() {
            return new DhdrSettingsUpdateCommand(version, enabled, serviceLabel, queryProfile, endpointValue, fhirKey,
                    pcoiKey, cmsKey, targets, period, allEventsFrom, pageSize, maxEvents, deadline, minToken,
                    disclaimerUrl, formularyUrl, eapUrl);
        }
    }

    private DhdrSettingsSaveOutcome save(Form form) {
        return persister.save(loggedIn, form.command());
    }

    /** The audit entry's text, after checking it was written once with the settings' content and id. */
    private String auditText() {
        ArgumentCaptor<String> data = ArgumentCaptor.forClass(String.class);
        log.verify(() -> LogAction.addLogStrict(eq(loggedIn), eq(LogConst.UPDATE), eq(LogConst.CON_DHDR),
                eq(DhdrSettingsPersister.AUDIT_CONTENT_ID), isNull(), data.capture()));
        return data.getValue();
    }

    private static String summary(String... changes) {
        return SUMMARY_START + String.join("; ", changes);
    }

    private void assertNotWritten(DhdrConfig config) {
        assertThat(config.getLastUpdateUser()).isEqualTo(EARLIER_WRITER);
        assertThat(config.getLastUpdateDate()).isEqualTo(EARLIER);
        verify(dao, never()).merge(any());
        log.verifyNoInteractions();
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("should answer NOT_FOUND, and write nothing, when the settings row does not exist")
        void shouldReturnNotFound_whenRowMissing() {
            when(dao.findSingleton()).thenReturn(Optional.empty());
            Form form = new Form();
            form.serviceLabel = "FAKE Renamed Service";

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.NOT_FOUND);

            verify(dao, never()).merge(any());
            log.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(longs = {STORED_VERSION - 1, STORED_VERSION + 1})
        @DisplayName("should answer CONFLICT, and change nothing, for a form rendered from another version")
        void shouldReturnConflict_whenVersionDiffers(long formVersion) {
            DhdrConfig config = stored();
            Form form = new Form();
            form.version = formVersion;
            form.serviceLabel = "FAKE Renamed Service";
            form.pageSize = 25;

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.CONFLICT);

            assertThat(config.getServiceLabel()).isEqualTo("FAKE DHDR Service");
            assertThat(config.getPageSize()).isEqualTo(50);
            assertNotWritten(config);
        }

        @Test
        @DisplayName("should read a row without a version as version 0")
        void shouldReadMissingVersion_asZero() {
            DhdrConfig config = stored();
            config.setVersion(null);
            Form current = new Form();
            current.version = 0L;
            current.pageSize = 25;
            Form stale = new Form();
            stale.version = 1L;

            assertThat(save(stale)).isEqualTo(DhdrSettingsSaveOutcome.CONFLICT);
            assertThat(save(current)).isEqualTo(DhdrSettingsSaveOutcome.SAVED);
            assertThat(config.getPageSize()).isEqualTo(25);
        }

        @Test
        @DisplayName("should require the administrator and the command")
        void shouldRequireArguments_forSave() {
            assertThatThrownBy(() -> persister.save(null, new Form().command()))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> persister.save(loggedIn, null)).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("should require the DAO and the clock")
        void shouldRequireCollaborators_forConstruction() {
            assertThatThrownBy(() -> new DhdrSettingsPersister(null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new DhdrSettingsPersister(dao, null)).isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("unchanged")
    class Unchanged {

        @Test
        @DisplayName("should answer UNCHANGED, and neither write nor audit, when no value differs")
        void shouldReturnUnchanged_whenNothingDiffers() {
            DhdrConfig config = stored();

            assertThat(save(new Form())).isEqualTo(DhdrSettingsSaveOutcome.UNCHANGED);

            assertNotWritten(config);
        }

        @Test
        @DisplayName("should answer UNCHANGED for the same range, whatever days the range default carries")
        void shouldReturnUnchanged_forSameRange() {
            DhdrConfig config = stored();
            config.setDefaultSearchMode("DATE_RANGE");
            config.setDefaultRangeFromDaysAgo(30);
            config.setDefaultRangeToDaysAgo(0);
            Form form = new Form();
            form.period = new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, 45, 30, 0);

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.UNCHANGED);

            assertNotWritten(config);
        }

        @Test
        @DisplayName("should answer UNCHANGED for all available events stored with the column's days")
        void shouldReturnUnchanged_forSameAllEvents() {
            DhdrConfig config = stored();
            config.setDefaultSearchMode("ALL_EVENTS");
            Form form = new Form();
            form.period = new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null, null);

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.UNCHANGED);

            assertNotWritten(config);
            assertThat(config.getDefaultSearchDays()).isEqualTo(120);
        }
    }

    @Nested
    @DisplayName("saved")
    class Saved {

        @Test
        @DisplayName("should write every changed value, stamp the row, merge it and audit each change")
        void shouldSaveEveryChangedValue_withAuditEntry() {
            DhdrConfig config = stored();
            Form form = new Form();
            form.enabled = true;
            form.serviceLabel = "FAKE Renamed Service";
            form.queryProfile = DhdrQueryProfile.MEDICATION_DISPENSE_LEGACY;
            form.endpointValue = "fake/v2/dhdr";
            form.fhirKey = "FHIR_iss2";
            form.pcoiKey = "PCOI_url2";
            form.cmsKey = "hub.url2";
            form.targets = List.of(TARGET_2);
            form.period = new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 90, null, null);
            form.allEventsFrom = LocalDate.of(2001, 2, 3);
            form.pageSize = 25;
            form.maxEvents = 500;
            form.deadline = 90;
            form.minToken = 240;
            form.disclaimerUrl = DISCLAIMER + "/v2";
            form.formularyUrl = FORMULARY + "/v2";
            form.eapUrl = EAP + "/v2";

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.SAVED);

            assertThat(config.isEnabled()).isTrue();
            assertThat(config.getServiceLabel()).isEqualTo("FAKE Renamed Service");
            assertThat(config.getQueryProfile()).isEqualTo("MEDICATION_DISPENSE_LEGACY");
            assertThat(config.getEndpointValue()).isEqualTo("fake/v2/dhdr");
            assertThat(config.getFhirIssuerToolbarKey()).isEqualTo("FHIR_iss2");
            assertThat(config.getPcoiToolbarKey()).isEqualTo("PCOI_url2");
            assertThat(config.getCmsToolbarKey()).isEqualTo("hub.url2");
            assertThat(config.getConsentTarget()).isEqualTo(TARGET_2);
            assertThat(config.getDefaultSearchMode()).isEqualTo("DAYS_BACK");
            assertThat(config.getDefaultSearchDays()).isEqualTo(90);
            assertThat(config.getDefaultRangeFromDaysAgo()).isNull();
            assertThat(config.getDefaultRangeToDaysAgo()).isNull();
            assertThat(config.getAllEventsFromDate()).isEqualTo(LocalDate.of(2001, 2, 3));
            assertThat(config.getPageSize()).isEqualTo(25);
            assertThat(config.getMaxEvents()).isEqualTo(500);
            assertThat(config.getSearchDeadlineSeconds()).isEqualTo(90);
            assertThat(config.getMinTokenSecondsForOverride()).isEqualTo(240);
            assertThat(config.getDisclaimerInfoUrl()).isEqualTo(DISCLAIMER + "/v2");
            assertThat(config.getOdbFormularyUrl()).isEqualTo(FORMULARY + "/v2");
            assertThat(config.getEapUrl()).isEqualTo(EAP + "/v2");
            assertThat(config.getLastUpdateUser()).isEqualTo(PROVIDER);
            assertThat(config.getLastUpdateDate()).isEqualTo(NOW);
            assertThat(config.getVersion()).isEqualTo(STORED_VERSION);
            verify(dao).merge(config);
            assertThat(auditText()).isEqualTo(summary(
                    "enabled false -> true",
                    "serviceLabel FAKE DHDR Service -> FAKE Renamed Service",
                    "queryProfile DOCUMENT_BUNDLE_2025 -> MEDICATION_DISPENSE_LEGACY",
                    "endpointValue fake/dhdr-bundle -> fake/v2/dhdr",
                    "fhirIssuerToolbarKey FHIR_iss -> FHIR_iss2",
                    "pcoiToolbarKey PCOI_url -> PCOI_url2",
                    "cmsToolbarKey hub.url -> hub.url2",
                    "consentTarget " + TARGET_1 + "," + TARGET_2 + " -> " + TARGET_2,
                    "defaultSearchDays 120 -> 90",
                    "allEventsFromDate 1900-01-01 -> 2001-02-03",
                    "pageSize 50 -> 25",
                    "maxEvents 1000 -> 500",
                    "searchDeadlineSeconds 120 -> 90",
                    "minTokenSecondsForOverride 300 -> 240",
                    "disclaimerInfoUrl " + DISCLAIMER + " -> " + DISCLAIMER + "/v2",
                    "odbFormularyUrl " + FORMULARY + " -> " + FORMULARY + "/v2",
                    "eapUrl " + EAP + " -> " + EAP + "/v2"));
        }

        @Test
        @DisplayName("should name only the fields that changed in the audit entry")
        void shouldAuditOnlyChangedFields_whenSomeDiffer() {
            stored();
            Form form = new Form();
            form.serviceLabel = "FAKE Renamed Service";
            form.pageSize = 25;

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.SAVED);

            assertThat(auditText()).isEqualTo(summary("serviceLabel FAKE DHDR Service -> FAKE Renamed Service",
                    "pageSize 50 -> 25"));
        }

        @Test
        @DisplayName("should store the consent targets comma-separated, in their order")
        void shouldJoinConsentTargets_withCommas() {
            DhdrConfig config = stored();
            Form form = new Form();
            form.targets = List.of(TARGET_2, TARGET_1, "https://fake.example/third");

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.SAVED);

            assertThat(config.getConsentTarget()).isEqualTo(TARGET_2 + "," + TARGET_1 + ",https://fake.example/third");
            assertThat(auditText()).isEqualTo(summary("consentTarget " + TARGET_1 + "," + TARGET_2 + " -> " + TARGET_2
                    + "," + TARGET_1 + ",https://fake.example/third"));
        }

        @Test
        @DisplayName("should clear the endpoint value when DHDR is switched off without one")
        void shouldClearEndpointValue_whenSwitchedOffWithoutOne() {
            DhdrConfig config = stored();
            Form form = new Form();
            form.endpointValue = null;

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.SAVED);

            assertThat(config.getEndpointValue()).isNull();
            assertThat(auditText()).isEqualTo(summary("endpointValue fake/dhdr-bundle -> null"));
        }

        @Test
        @DisplayName("should let an audit failure through, so that the transaction rolls the change back")
        void shouldPropagateAuditFailure_toRollBack() {
            stored();
            log.when(() -> LogAction.addLogStrict(any(LoggedInInfo.class), anyString(), anyString(), anyString(),
                    any(), anyString())).thenThrow(new IllegalStateException("FAKE audit store unavailable"));
            Form form = new Form();
            form.pageSize = 25;

            assertThatThrownBy(() -> save(form)).isInstanceOf(IllegalStateException.class);
        }
    }

    @Nested
    @DisplayName("default period")
    class DefaultPeriod {

        private DhdrConfig storedRange(int days, int fromDaysAgo, int toDaysAgo) {
            DhdrConfig config = stored();
            config.setDefaultSearchMode("DATE_RANGE");
            config.setDefaultSearchDays(days);
            config.setDefaultRangeFromDaysAgo(fromDaysAgo);
            config.setDefaultRangeToDaysAgo(toDaysAgo);
            return config;
        }

        @Test
        @DisplayName("should write the days and clear the range when the default becomes days back")
        void shouldClearRange_whenSwitchingToDaysBack() {
            DhdrConfig config = storedRange(120, 30, 0);
            Form form = new Form();
            form.period = new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 90, null, null);

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.SAVED);

            assertThat(config.getDefaultSearchMode()).isEqualTo("DAYS_BACK");
            assertThat(config.getDefaultSearchDays()).isEqualTo(90);
            assertThat(config.getDefaultRangeFromDaysAgo()).isNull();
            assertThat(config.getDefaultRangeToDaysAgo()).isNull();
            assertThat(auditText()).isEqualTo(summary("defaultSearchMode DATE_RANGE -> DAYS_BACK",
                    "defaultSearchDays 120 -> 90", "defaultRangeFromDaysAgo 30 -> null",
                    "defaultRangeToDaysAgo 0 -> null"));
        }

        @Test
        @DisplayName("should clear a range left on a days-back row")
        void shouldClearStaleRange_forDaysBack() {
            DhdrConfig config = stored();
            config.setDefaultRangeFromDaysAgo(30);
            config.setDefaultRangeToDaysAgo(0);

            assertThat(save(new Form())).isEqualTo(DhdrSettingsSaveOutcome.SAVED);

            assertThat(config.getDefaultRangeFromDaysAgo()).isNull();
            assertThat(config.getDefaultRangeToDaysAgo()).isNull();
            assertThat(auditText()).isEqualTo(summary("defaultRangeFromDaysAgo 30 -> null",
                    "defaultRangeToDaysAgo 0 -> null"));
        }

        @Test
        @DisplayName("should write the range and keep the stored days when the default becomes a range")
        void shouldKeepStoredDays_forDateRange() {
            DhdrConfig config = stored();
            Form form = new Form();
            form.period = new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, 45, 60, 7);

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.SAVED);

            assertThat(config.getDefaultSearchMode()).isEqualTo("DATE_RANGE");
            assertThat(config.getDefaultSearchDays()).isEqualTo(120);
            assertThat(config.getDefaultRangeFromDaysAgo()).isEqualTo(60);
            assertThat(config.getDefaultRangeToDaysAgo()).isEqualTo(7);
            assertThat(auditText()).isEqualTo(summary("defaultSearchMode DAYS_BACK -> DATE_RANGE",
                    "defaultRangeFromDaysAgo null -> 60", "defaultRangeToDaysAgo null -> 7"));
        }

        @Test
        @DisplayName("should clear the range and keep the stored days when the default becomes all events")
        void shouldClearRange_forAllEvents() {
            DhdrConfig config = storedRange(75, 30, 0);
            Form form = new Form();
            form.period = new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null, null);

            assertThat(save(form)).isEqualTo(DhdrSettingsSaveOutcome.SAVED);

            assertThat(config.getDefaultSearchMode()).isEqualTo("ALL_EVENTS");
            assertThat(config.getDefaultSearchDays()).isEqualTo(75);
            assertThat(config.getDefaultRangeFromDaysAgo()).isNull();
            assertThat(config.getDefaultRangeToDaysAgo()).isNull();
            assertThat(auditText()).isEqualTo(summary("defaultSearchMode DATE_RANGE -> ALL_EVENTS",
                    "defaultRangeFromDaysAgo 30 -> null", "defaultRangeToDaysAgo 0 -> null"));
        }
    }
}
