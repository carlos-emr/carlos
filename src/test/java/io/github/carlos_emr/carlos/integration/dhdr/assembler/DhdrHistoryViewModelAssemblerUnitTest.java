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
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrPatientIdentityLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchDefaultResolver;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrMessages;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrHistoryViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrIdentityComparison;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrResumeViewModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The DHDR page as it first opens: the patient's CARLOS identity, the period the form starts
 * with, what setup is missing, the mandated disclaimer and the labels its scripts word things
 * with; and the page ONE ID returns a window to. Every patient is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrHistoryViewModelAssemblerUnitTest {

    private static final int DEMO = 123;
    private static final String PROVIDER = "999998";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final DhdrPatientIdentity PATIENT = new DhdrPatientIdentity(List.of("Ann", "Marie"),
            "FAKE-Patient", "9876543225", "female", LocalDate.of(1980, 6, 15));

    private final DhdrPatientIdentityLoader identityLoader = mock(DhdrPatientIdentityLoader.class);
    private final DhdrSearchDefaultResolver defaultResolver = mock(DhdrSearchDefaultResolver.class);
    private final DhdrHistoryViewModelAssembler assembler =
            new DhdrHistoryViewModelAssembler(identityLoader, defaultResolver);

    private static DhdrSettings settings(String serviceLabel, String disclaimerUrl) {
        return new DhdrSettings(true, serviceLabel, DhdrQueryProfile.DOCUMENT_BUNDLE_2025, "dhdr/Bundle",
                "FHIR_iss", "PCOI_url", "hub.url", List.of(), DhdrSearchDefault.STANDARD, LocalDate.of(1900, 1, 1),
                50, 1000, 120, 300, disclaimerUrl, null, null, 1L);
    }

    private DhdrHistoryViewModel open(DhdrAvailability availability, DhdrSearchDefault first, boolean canSave) {
        when(identityLoader.load(DEMO)).thenReturn(Optional.of(PATIENT));
        when(defaultResolver.resolve(anyString(), any(), any())).thenReturn(first);
        return assembler.assemble(DEMO, PROVIDER, availability, canSave, Locale.ENGLISH, TODAY).orElseThrow();
    }

    @Test
    @DisplayName("should give no page for a patient CARLOS does not have")
    void shouldReturnEmpty_whenPatientMissing() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());

        assertThat(assembler.assemble(DEMO, PROVIDER, DhdrAvailability.available(settings("DHDR", null)), true,
                Locale.ENGLISH, TODAY)).isEmpty();
        verifyNoInteractions(defaultResolver);
    }

    @Test
    @DisplayName("should open with the resolved days-back period, the patient and the search limits")
    void shouldOpenWithDaysBack_forAvailableService() {
        DhdrSettings settings = settings("DHDR", " https://fake.example/disclaimer ");

        DhdrHistoryViewModel view = open(DhdrAvailability.available(settings),
                new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 365, null, null), true);

        verify(defaultResolver).resolve(PROVIDER, DhdrSearchDefault.STANDARD, TODAY);
        assertThat(view.demographicNo()).isEqualTo(DEMO);
        assertThat(view.locale()).isEqualTo(Locale.ENGLISH);
        assertThat(view.serviceLabel()).isEqualTo("DHDR");
        assertThat(view.patientName()).isEqualTo("FAKE-Patient, Ann");
        assertThat(view.identity().items()).extracting(DhdrIdentityComparison.Item::state)
                .containsOnly(DhdrIdentityComparison.State.NOT_SEARCHED);
        assertThat(view.setUp()).isTrue();
        assertThat(view.missingSetup()).isEmpty();
        assertThat(view.defaultMode()).isEqualTo("DAYS_BACK");
        assertThat(view.defaultDays()).isEqualTo("365");
        assertThat(view.defaultFrom()).isEqualTo("2025-12-08");
        assertThat(view.defaultTo()).isEqualTo("2026-12-08");
        assertThat(view.today()).isEqualTo("2026-12-08");
        assertThat(view.latestDate()).isEqualTo("2026-12-09");
        assertThat(view.earliestDate()).isEqualTo("1900-01-01");
        assertThat(view.maxDaysBack()).isEqualTo(DhdrSearchValidator.MAX_DAYS_BACK);
        assertThat(view.canSaveDefault()).isTrue();
        assertThat(view.disclaimerUrl()).isEqualTo("https://fake.example/disclaimer");
        assertThat(view.disclaimerBeforeLink() + "[URL]" + view.disclaimerAfterLink()).isEqualTo(DhdrMessages.DISCLAIMER);
    }

    @Test
    @DisplayName("should open a range default with its own dates and the standard day count")
    void shouldOpenWithRange_forRangeDefault() {
        DhdrHistoryViewModel view = open(DhdrAvailability.available(settings("DHDR", null)),
                new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, 30, 1), false);

        assertThat(view.defaultMode()).isEqualTo("DATE_RANGE");
        assertThat(view.defaultDays()).isEqualTo("120");
        assertThat(view.defaultFrom()).isEqualTo("2026-11-08");
        assertThat(view.defaultTo()).isEqualTo("2026-12-07");
        assertThat(view.canSaveDefault()).isFalse();
        assertThat(view.disclaimerUrl()).isEmpty();
    }

    @Test
    @DisplayName("should fill the inactive fields with the standard period for an all-events default")
    void shouldUseStandardDays_forAllEventsDefault() {
        DhdrHistoryViewModel view = open(DhdrAvailability.available(settings(null, null)),
                new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null, null), true);

        assertThat(view.defaultMode()).isEqualTo("ALL_EVENTS");
        assertThat(view.defaultDays()).isEqualTo("120");
        assertThat(view.defaultFrom()).isEqualTo("2026-08-10");
        assertThat(view.serviceLabel()).isEqualTo("DHDR");
    }

    @Test
    @DisplayName("should word each missing setup item when DHDR is not set up")
    void shouldListMissingSetup_whenNotSetUp() {
        DhdrHistoryViewModel view = open(DhdrAvailability.notSetUp(
                List.of(DhdrAvailability.Missing.ENDPOINT_VALUE, DhdrAvailability.Missing.ONE_ID_PROFILE),
                settings("DHDR", null)), DhdrSearchDefault.STANDARD, true);

        assertThat(view.setUp()).isFalse();
        assertThat(view.missingSetup()).containsExactly("The DHDR endpoint value", "An active ONE ID profile");
    }

    @Test
    @DisplayName("should give the scripts every DHDR page label without its prefix, and the mandated texts")
    void shouldWriteLabels_forScripts() throws Exception {
        Map<String, String> labels = new ObjectMapper().readValue(
                DhdrHistoryViewModelAssembler.labelsJson(ResourceBundle.getBundle("oscarResources", Locale.ENGLISH)),
                new TypeReference<Map<String, String>>() { });

        assertThat(labels).containsEntry("label.item.GENDER", "Gender");
        assertThat(labels.keySet()).noneMatch(key -> key.startsWith("dhdr."));
        assertThat(labels).doesNotContainKey("title");
        assertThat(labels).containsEntry("mandated.noRecords", DhdrMessages.NO_RECORDS);
        assertThat(labels).containsEntry("mandated.consentBlocked", DhdrMessages.CONSENT_BLOCKED);
        assertThat(labels).containsEntry("mandated.consentRefused", DhdrMessages.CONSENT_REFUSED);
        assertThat(labels).containsEntry("mandated.consentCancelled", DhdrMessages.CONSENT_CANCELLED);
    }

    @Test
    @DisplayName("should give the labels in the user's language")
    void shouldWriteLabels_inUsersLanguage() throws Exception {
        Map<String, String> english = new ObjectMapper().readValue(
                DhdrHistoryViewModelAssembler.labelsJson(ResourceBundle.getBundle("oscarResources", Locale.ENGLISH)),
                new TypeReference<Map<String, String>>() { });
        Map<String, String> french = new ObjectMapper().readValue(
                DhdrHistoryViewModelAssembler.labelsJson(ResourceBundle.getBundle("oscarResources", Locale.FRENCH)),
                new TypeReference<Map<String, String>>() { });

        assertThat(french.keySet()).isEqualTo(english.keySet());
        assertThat(french.get("label.item.GENDER")).isNotEqualTo(english.get("label.item.GENDER"));
    }

    @Test
    @DisplayName("should send a window back from ONE ID to the DHDR page under this context")
    void shouldGiveHistoryPath_forResume() {
        DhdrResumeViewModelAssembler resume = new DhdrResumeViewModelAssembler();

        DhdrResumeViewModel view = resume.assemble("/carlos", Locale.CANADA_FRENCH);

        assertThat(view.historyPath()).isEqualTo("/carlos/dhdr/history");
        assertThat(view.maxAgeMinutes()).isEqualTo(DhdrResumeViewModelAssembler.NOTE_MAX_AGE_MINUTES);
        assertThat(view.locale()).isEqualTo(Locale.CANADA_FRENCH);
        assertThat(resume.assemble(null, Locale.ENGLISH).historyPath()).isEqualTo("/dhdr/history");
    }
}
