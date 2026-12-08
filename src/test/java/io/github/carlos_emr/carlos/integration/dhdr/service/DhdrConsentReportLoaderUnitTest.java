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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentReportCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConsentOverrideDao;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrTransactionLogDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReport;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReportEntry;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * One page of the temporary consent unblock report (DHDR13.02): the patient filter built from a
 * number or a last name, the clinic's days turned into instants, the page asked for clamped to
 * the last one, and the blocked searches, users and patients of a page each read once. Every
 * patient, provider and health card number is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrConsentReportLoader")
class DhdrConsentReportLoaderUnitTest {

    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final Instant NOW = Instant.parse("2026-12-08T20:00:00Z");
    private static final String LAST_NAME = "FAKE-Patient";
    private static final int PAGE_SIZE = DhdrConsentReportLoader.PAGE_SIZE;

    private final DhdrConsentOverrideDao overrideDao = mock(DhdrConsentOverrideDao.class);
    private final DhdrTransactionLogDao logDao = mock(DhdrTransactionLogDao.class);
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final DhdrConsentReportLoader loader = new DhdrConsentReportLoader(overrideDao, logDao, demographicDao,
            providerDao, Clock.fixed(NOW, ZoneOffset.UTC), ZONE);

    private static DhdrConsentReportCommand command(LocalDate from, LocalDate to, Integer demographicNo,
            String lastName, int page) {
        return new DhdrConsentReportCommand(from, to, demographicNo, lastName, page);
    }

    private static Demographic patient(int demographicNo, String first, String last, String hin, String ver) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(demographicNo);
        patient.setFirstName(first);
        patient.setLastName(last);
        patient.setHin(hin);
        patient.setVer(ver);
        return patient;
    }

    private static Demographic match(int demographicNo) {
        return patient(demographicNo, "FAKE-First", LAST_NAME, null, null);
    }

    private static List<Demographic> matches(int count) {
        List<Demographic> matches = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            matches.add(match(90001 + i));
        }
        return matches;
    }

    private static Provider provider(String providerNo, String first, String last) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setFirstName(first);
        provider.setLastName(last);
        return provider;
    }

    private static DhdrConsentOverride decision(long id, String providerNo, Integer demographicNo, Long searchId) {
        DhdrConsentOverride decision = new DhdrConsentOverride();
        decision.setId(id);
        decision.setCreatedAt(NOW.minus(Duration.ofHours(1)));
        decision.setProviderNo(providerNo);
        decision.setDemographicNo(demographicNo);
        decision.setDecision(DhdrConsentCodes.Decision.CONTINUE.name());
        decision.setSearchTransactionId(searchId);
        return decision;
    }

    private static DhdrTransactionLog search(long id) {
        DhdrTransactionLog search = new DhdrTransactionLog();
        search.setId(id);
        search.setEmrTransactionId("FAKE-EMR-" + id);
        return search;
    }

    /** One row matches; the DAO returns the given decisions for any page. */
    private void returning(long total, DhdrConsentOverride... decisions) {
        when(overrideDao.countReport(any(), any(), any())).thenReturn(total);
        when(overrideDao.findReport(any(), any(), any(), anyInt(), anyInt())).thenReturn(List.of(decisions));
    }

    @SuppressWarnings("unchecked")
    private Collection<Integer> patientsCounted() {
        ArgumentCaptor<Collection<Integer>> patients = ArgumentCaptor.forClass(Collection.class);
        verify(overrideDao).countReport(any(), any(), patients.capture());
        return patients.getValue();
    }

    @Test
    @DisplayName("should refuse a missing command and any missing collaborator")
    void shouldRefuse_whenArgumentsMissing() {
        assertThatThrownBy(() -> loader.load(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DhdrConsentReportLoader(overrideDao, logDao, demographicDao, providerDao, null,
                ZONE)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DhdrConsentReportLoader(overrideDao, logDao, demographicDao, providerDao,
                Clock.systemUTC(), null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DhdrConsentReportLoader(null, logDao, demographicDao, providerDao))
                .isInstanceOf(NullPointerException.class);
    }

    @Nested
    @DisplayName("patient filter")
    class PatientFilter {

        @Test
        @DisplayName("should apply no patient filter, and read nothing else, when no filter is given")
        void shouldPassNullPatients_whenUnfiltered() {
            when(overrideDao.countReport(any(), any(), any())).thenReturn(0L);

            DhdrConsentReport report = loader.load(DhdrConsentReportCommand.FIRST_PAGE);

            verify(overrideDao).countReport(isNull(), isNull(), isNull());
            verify(overrideDao, never()).findReport(any(), any(), any(), anyInt(), anyInt());
            verifyNoInteractions(demographicDao, providerDao, logDao);
            assertThat(report.tooManyNames()).isFalse();
            assertThat(report.page().rows()).isEmpty();
            assertThat(report.page().total()).isZero();
            assertThat(report.page().page()).isZero();
            assertThat(report.page().pageSize()).isEqualTo(PAGE_SIZE);
        }

        @Test
        @DisplayName("should filter by the one patient number, without a name search")
        void shouldPassOnePatient_whenOnlyDemographicNo() {
            loader.load(command(null, null, 90001, null, 0));

            assertThat(patientsCounted()).containsExactly(90001);
            verify(demographicDao, never()).searchDemographicByName(any(), anyInt(), anyInt(), any(), eq(true));
        }

        @Test
        @DisplayName("should search every patient with the last name, out of domain, for one more than the limit")
        void shouldSearchLastName_forMatchingPatients() {
            when(demographicDao.searchDemographicByName(LAST_NAME, DhdrConsentReportLoader.MAX_NAME_MATCHES + 1, 0,
                    null, true)).thenReturn(List.of(match(90001), match(90002)));

            loader.load(command(null, null, null, LAST_NAME, 0));

            verify(demographicDao).searchDemographicByName(LAST_NAME, 501, 0, null, true);
            assertThat(patientsCounted()).containsExactly(90001, 90002);
        }

        @Test
        @DisplayName("should keep the numbered patient when its last name begins with the name given, without a name search")
        void shouldKeepNumberedPatient_whenLastNameMatches() {
            when(demographicDao.getDemographicById(90002)).thenReturn(match(90002));

            loader.load(command(null, null, 90002, "fake-pat", 0));

            assertThat(patientsCounted()).containsExactly(90002);
            verify(demographicDao, never()).searchDemographicByName(any(), anyInt(), anyInt(), any(), eq(true));
        }

        @Test
        @DisplayName("should pass an empty patient list, which matches nothing, when the numbered patient has another name")
        void shouldPassEmptyPatients_whenNumberedPatientNamedOtherwise() {
            when(demographicDao.getDemographicById(90009)).thenReturn(patient(90009, "FAKE-First", "FAKE-Other", null,
                    null));
            when(overrideDao.countReport(any(), any(), any())).thenReturn(0L);

            DhdrConsentReport report = loader.load(command(null, null, 90009, LAST_NAME, 0));

            assertThat(patientsCounted()).isNotNull().isEmpty();
            verify(overrideDao, never()).findReport(any(), any(), any(), anyInt(), anyInt());
            assertThat(report.tooManyNames()).isFalse();
            assertThat(report.page().rows()).isEmpty();
        }

        @Test
        @DisplayName("should pass an empty patient list when no patient has the number")
        void shouldPassEmptyPatients_whenNumberUnknown() {
            loader.load(command(null, null, 90009, LAST_NAME, 0));

            assertThat(patientsCounted()).isNotNull().isEmpty();
        }

        @Test
        @DisplayName("should not ask for a narrower name when a number is given with a common one")
        void shouldUseNumber_whenNameAloneWouldMatchTooMany() {
            when(demographicDao.searchDemographicByName(eq("F"), anyInt(), anyInt(), any(), eq(true)))
                    .thenReturn(matches(DhdrConsentReportLoader.MAX_NAME_MATCHES + 1));
            when(demographicDao.getDemographicById(90123)).thenReturn(match(90123));

            DhdrConsentReport report = loader.load(command(null, null, 90123, "F", 0));

            assertThat(report.tooManyNames()).isFalse();
            assertThat(patientsCounted()).containsExactly(90123);
        }

        @ParameterizedTest
        @CsvSource(quoteCharacter = '"', value = {"FAKE-L\u00e9v\u00eaque,fake-leve,true",
                "FAKE-Leveque,FAKE-L\u00c9V\u00ca,true", "FAKE-O'Neil,fake-o'n,true", "FAKE-Smith,FAKE-Smyth,false",
                "FAKE-Smith,FAKE-Smith-Jones,false", "FAKE-Smith,\" FAKE-Sm \",true"})
        @DisplayName("should match the start of the last name ignoring case and accents, as the name search does")
        void shouldFoldCaseAndAccents_whenCheckingNumberedPatient(String chartName, String typed, boolean expected) {
            assertThat(DhdrConsentReportLoader.lastNameBegins(patient(90001, "FAKE-First", chartName, null, null), typed))
                    .isEqualTo(expected);
        }

        @Test
        @DisplayName("should not match a patient without a last name")
        void shouldNotMatch_whenChartHasNoLastName() {
            assertThat(DhdrConsentReportLoader.lastNameBegins(patient(90001, "FAKE-First", null, null, null), "F"))
                    .isFalse();
            assertThat(DhdrConsentReportLoader.lastNameBegins(null, "F")).isFalse();
        }

        @Test
        @DisplayName("should pass an empty patient list when no patient has the last name")
        void shouldPassEmptyPatients_whenNoNameMatches() {
            when(demographicDao.searchDemographicByName(eq(LAST_NAME), anyInt(), anyInt(), any(), eq(true)))
                    .thenReturn(List.of());

            loader.load(command(null, null, null, LAST_NAME, 0));

            assertThat(patientsCounted()).isNotNull().isEmpty();
        }

        @Test
        @DisplayName("should ask for a narrower name, and read no decisions, when more than 500 patients match")
        void shouldReportTooManyNames_whenOverLimit() {
            when(demographicDao.searchDemographicByName(eq(LAST_NAME), anyInt(), anyInt(), any(), eq(true)))
                    .thenReturn(matches(DhdrConsentReportLoader.MAX_NAME_MATCHES + 1));

            DhdrConsentReport report = loader.load(command(null, null, null, LAST_NAME, 3));

            assertThat(report.tooManyNames()).isTrue();
            assertThat(report.page().rows()).isEmpty();
            assertThat(report.page().total()).isZero();
            assertThat(report.page().page()).isZero();
            verifyNoInteractions(overrideDao, logDao, providerDao);
            verify(demographicDao, never()).getDemographics(anyList());
        }

        @Test
        @DisplayName("should use all of exactly 500 matching patients")
        void shouldUseMatches_whenAtLimit() {
            when(demographicDao.searchDemographicByName(eq(LAST_NAME), anyInt(), anyInt(), any(), eq(true)))
                    .thenReturn(matches(DhdrConsentReportLoader.MAX_NAME_MATCHES));

            DhdrConsentReport report = loader.load(command(null, null, null, LAST_NAME, 0));

            assertThat(report.tooManyNames()).isFalse();
            assertThat(patientsCounted()).hasSize(DhdrConsentReportLoader.MAX_NAME_MATCHES);
        }
    }

    @Nested
    @DisplayName("dates and paging")
    class DatesAndPaging {

        @Test
        @DisplayName("should read the first day from its start and the last day to its end, at the clinic")
        void shouldMapDays_toClinicInstants() {
            loader.load(command(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8), null, null, 0));

            verify(overrideDao).countReport(Instant.parse("2026-12-01T05:00:00Z"),
                    Instant.parse("2026-12-09T05:00:00Z"), null);
        }

        @Test
        @DisplayName("should follow the clinic's clock change when a day starts in winter and the next in summer")
        void shouldMapDays_acrossDaylightSavingChange() {
            loader.load(command(LocalDate.of(2026, 3, 8), LocalDate.of(2026, 3, 8), null, null, 0));

            verify(overrideDao).countReport(Instant.parse("2026-03-08T05:00:00Z"),
                    Instant.parse("2026-03-09T04:00:00Z"), null);
        }

        @Test
        @DisplayName("should leave out a bound that is not given")
        void shouldPassNullBound_whenDayMissing() {
            loader.load(command(null, LocalDate.of(2026, 12, 8), null, null, 0));

            verify(overrideDao).countReport(null, Instant.parse("2026-12-09T05:00:00Z"), null);
        }

        @Test
        @DisplayName("should read the page asked for with its offset and size")
        void shouldReadPage_withOffsetAndLimit() {
            returning(120, decision(1, null, null, null));
            LocalDate from = LocalDate.of(2026, 12, 1);

            DhdrConsentReport report = loader.load(command(from, null, 90001, null, 1));

            verify(overrideDao).findReport(Instant.parse("2026-12-01T05:00:00Z"), null, List.of(90001), 50, 50);
            assertThat(report.page().page()).isEqualTo(1);
            assertThat(report.page().total()).isEqualTo(120);
            assertThat(report.page().pageSize()).isEqualTo(PAGE_SIZE);
            assertThat(report.page().rows()).hasSize(1);
        }

        @Test
        @DisplayName("should show the last page when the page asked for is past the end")
        void shouldClampPage_whenPastEnd() {
            returning(120, decision(1, null, null, null));

            DhdrConsentReport report = loader.load(command(null, null, null, null, 7));

            verify(overrideDao).findReport(null, null, null, 100, PAGE_SIZE);
            assertThat(report.page().page()).isEqualTo(2);
        }

        @Test
        @DisplayName("should not read decisions when none match")
        void shouldSkipFind_whenTotalZero() {
            when(overrideDao.countReport(any(), any(), any())).thenReturn(0L);

            DhdrConsentReport report = loader.load(command(null, null, 90001, null, 4));

            verify(overrideDao, never()).findReport(any(), any(), any(), anyInt(), anyInt());
            assertThat(report.page().page()).isZero();
            verifyNoInteractions(logDao, providerDao);
        }
    }

    @Nested
    @DisplayName("rows")
    class Rows {

        @Test
        @DisplayName("should read the page's searches, users and patients each in one call")
        void shouldReadLinkedRows_onceEach() {
            DhdrConsentOverride first = decision(1, "999998", 90001, 11L);
            DhdrConsentOverride second = decision(2, "999997", 90002, 12L);
            DhdrConsentOverride third = decision(3, "999998", 90001, null);
            returning(3, first, second, third);
            DhdrTransactionLog search11 = search(11);
            when(logDao.findByIds(anyCollection())).thenReturn(List.of(search11, search(12)));
            when(providerDao.getProviders(any(String[].class))).thenReturn(List.of(
                    provider("999998", " FAKE-Doctor ", "FAKE-Provider "), provider("999997", null, "FAKE-Other")));
            when(demographicDao.getDemographics(anyList())).thenReturn(List.of(
                    patient(90001, "Ann", LAST_NAME, "FAKE-HIN-0001", "ZZ"),
                    patient(90002, "Bob", LAST_NAME, "FAKE-HIN-0002", null)));

            List<DhdrConsentReportEntry> entries = loader.load(DhdrConsentReportCommand.FIRST_PAGE).page().rows();

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
            verify(logDao).findByIds(ids.capture());
            assertThat(ids.getValue()).containsExactly(11L, 12L);
            ArgumentCaptor<String[]> users = ArgumentCaptor.forClass(String[].class);
            verify(providerDao).getProviders(users.capture());
            assertThat(users.getValue()).containsExactly("999998", "999997");
            verify(demographicDao).getDemographics(List.of(90001, 90002));

            assertThat(entries).hasSize(3);
            assertThat(entries.get(0).decision()).isSameAs(first);
            assertThat(entries.get(0).search()).isSameAs(search11);
            assertThat(entries.get(0).userName()).isEqualTo("FAKE-Doctor FAKE-Provider");
            assertThat(entries.get(0).firstName()).isEqualTo("Ann");
            assertThat(entries.get(0).lastName()).isEqualTo(LAST_NAME);
            assertThat(entries.get(1).userName()).isEqualTo("FAKE-Other");
            assertThat(entries.get(1).search().getEmrTransactionId()).isEqualTo("FAKE-EMR-12");
            assertThat(entries.get(2).search()).isNull();
            assertThat(entries.get(2).userName()).isEqualTo("FAKE-Doctor FAKE-Provider");
        }

        @Test
        @DisplayName("should read no users and no patients when no decision on the page names one")
        void shouldSkipLookups_whenNothingToRead() {
            returning(1, decision(1, null, null, null));

            DhdrConsentReportEntry entry = loader.load(DhdrConsentReportCommand.FIRST_PAGE).page().rows().get(0);

            verifyNoInteractions(providerDao);
            verify(demographicDao, never()).getDemographics(anyList());
            verify(logDao, never()).findByIds(argThat(ids -> ids != null && !ids.isEmpty()));
            assertThat(entry.search()).isNull();
            assertThat(entry.userName()).isNull();
            assertThat(entry.firstName()).isNull();
            assertThat(entry.lastName()).isNull();
            assertThat(entry.hin()).isNull();
        }

        @Test
        @DisplayName("should leave the names empty for a user or patient CARLOS no longer has")
        void shouldLeaveNamesEmpty_whenRowsMissing() {
            returning(1, decision(1, "999998", 90001, 11L));

            DhdrConsentReportEntry entry = loader.load(DhdrConsentReportCommand.FIRST_PAGE).page().rows().get(0);

            assertThat(entry.search()).isNull();
            assertThat(entry.userName()).isNull();
            assertThat(entry.firstName()).isNull();
            assertThat(entry.hin()).isNull();
        }

        @Test
        @DisplayName("should show the health card number with its version, trimmed, or alone")
        void shouldFormatHealthCard_withVersion() {
            returning(4, decision(1, null, 90001, null), decision(2, null, 90002, null),
                    decision(3, null, 90003, null), decision(4, null, 90004, null));
            when(demographicDao.getDemographics(anyList())).thenReturn(List.of(
                    patient(90001, "Ann", LAST_NAME, " FAKE-HIN-0001 ", " ZZ "),
                    patient(90002, "Bob", LAST_NAME, "FAKE-HIN-0002", "  "),
                    patient(90003, "Cy", LAST_NAME, "FAKE-HIN-0003", null),
                    patient(90004, "Di", LAST_NAME, "  ", "ZZ")));

            List<DhdrConsentReportEntry> entries = loader.load(DhdrConsentReportCommand.FIRST_PAGE).page().rows();

            assertThat(entries).extracting(DhdrConsentReportEntry::hin)
                    .containsExactly("FAKE-HIN-0001 ZZ", "FAKE-HIN-0002", "FAKE-HIN-0003", null);
        }

        @Test
        @DisplayName("should mark an open session as lapsed once eight hours have passed since its patient opened")
        void shouldMarkLapsed_whenOpenPastEightHours() {
            DhdrConsentOverride lapsed = decision(1, null, null, null);
            lapsed.setPatientOpenedAt(NOW.minus(Duration.ofHours(9)));
            DhdrConsentOverride recent = decision(2, null, null, null);
            recent.setPatientOpenedAt(NOW.minus(Duration.ofHours(7)));
            DhdrConsentOverride exactly = decision(3, null, null, null);
            exactly.setPatientOpenedAt(NOW.minus(Duration.ofHours(8)));
            DhdrConsentOverride finished = decision(4, null, null, null);
            finished.setPatientOpenedAt(NOW.minus(Duration.ofHours(9)));
            finished.setFinalOutcome(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED.name());
            DhdrConsentOverride neverOpened = decision(5, null, null, null);
            returning(5, lapsed, recent, exactly, finished, neverOpened);

            List<DhdrConsentReportEntry> entries = loader.load(DhdrConsentReportCommand.FIRST_PAGE).page().rows();

            assertThat(entries).extracting(DhdrConsentReportEntry::lapsed)
                    .containsExactly(true, false, false, false, false);
        }
    }
}
