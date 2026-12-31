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
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.assertj.core.api.SoftAssertions;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionPrintLoader;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportDisplay;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReportFactory;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The prevention page looks its patient up once per request and reads each type's preventions
 * once per request. {@code PreventionData} resolves its DAOs when the class loads, so the test
 * swaps them through reflection for its duration.
 */
@Tag("unit")
@Tag("fast")
@DisplayName("Prevention page lookups, once per request")
class PreventionPageDataUnitTest extends CarlosUnitTestBase {

    private static final String PATIENT = "7";
    private static final String DENIED = "missing required sec object (_demographic)";
    private static final String HIDDEN = "style=\"display:none;\"";

    private final DemographicManager demographicManager = mock(DemographicManager.class);
    private final PreventionDao preventionDao = mock(PreventionDao.class);
    private final PreventionExtDao extensionDao = mock(PreventionExtDao.class);
    private final PartialDateDao partialDateDao = mock(PartialDateDao.class);
    private final PreventionManager preventionManager = mock(PreventionManager.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private final Demographic patient = patient("1980", "03", "15", "F");

    private Object savedPreventionDao;
    private Object savedExtensionDao;
    private Object savedPartialDateDao;

    @BeforeEach
    void setUp() throws Exception {
        // In case this test is the first to load PreventionData or PreventionDisplayConfig.
        registerMock(PreventionDao.class, preventionDao);
        registerMock(PreventionExtDao.class, extensionDao);
        registerMock(PartialDateDao.class, partialDateDao);
        registerMock(CVCImmunizationDao.class, mock(CVCImmunizationDao.class));
        registerMock(CanadianVaccineCatalogueManager.class, mock(CanadianVaccineCatalogueManager.class));
        registerMock(CVCMappingDao.class, mock(CVCMappingDao.class));
        registerMock(DemographicManager.class, demographicManager);
        registerMock(DemographicCustDao.class, mock(DemographicCustDao.class));
        registerMock(PreventionManager.class, preventionManager);
        savedPreventionDao = swapPreventionDataField("preventionDao", preventionDao);
        savedExtensionDao = swapPreventionDataField("preventionExtDao", extensionDao);
        savedPartialDateDao = swapPreventionDataField("partialDateDao", partialDateDao);

        when(partialDateDao.getDatePartial(anyString(), anyInt(), anyInt(), anyInt()))
                .thenAnswer(call -> call.getArgument(0));
        when(demographicManager.getDemographic(user, PATIENT)).thenReturn(patient);
        when(demographicManager.getDemographic(user, Integer.valueOf(PATIENT))).thenReturn(patient);
    }

    @AfterEach
    void restore() throws Exception {
        swapPreventionDataField("preventionDao", savedPreventionDao);
        swapPreventionDataField("preventionExtDao", savedExtensionDao);
        swapPreventionDataField("partialDateDao", savedPartialDateDao);
    }

    @Test
    @DisplayName("should refuse an unavailable source instead of returning an empty or partial chart")
    void shouldRefuseUnavailableSource_insteadOfSilentlyDroppingPreventions() {
        var failure = new org.springframework.dao.DataAccessResourceFailureException("synthetic source failure");
        when(preventionDao.findNotDeletedByDemographicId(7)).thenThrow(failure);
        PreventionPageData pageData = new PreventionPageData(user, PATIENT, demographicManager);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> pageData.getPreventionData("Flu"))
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class).hasCause(failure);
    }

    @Test
    @DisplayName("should refuse every type once one read failed, including types already read")
    void shouldRefuseEveryType_onceOneReadHasFailed() {
        var failure = new org.springframework.dao.DataAccessResourceFailureException("synthetic source failure");
        Prevention flu = prevention(1, "Flu", 2020);
        Prevention pap = prevention(2, "PAP", 2021);
        when(pap.getPreventionExts()).thenThrow(failure);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(flu, pap));
        PreventionPageData pageData = new PreventionPageData(user, PATIENT, demographicManager);
        assertThat(pageData.getPreventionData("Flu")).hasSize(1);

        assertThatThrownBy(() -> pageData.getPreventionData("PAP"))
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class);

        // The Flu rows were read, but a page that showed them now would show part of the history
        // as the whole of it.
        assertThatThrownBy(() -> pageData.getPreventionData("Flu"))
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class).hasCause(failure);
        assertThatThrownBy(() -> pageData.getPreventionData("MMR"))
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class);
        assertThatThrownBy(() -> pageData.getPreventionKeyValues("1"))
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class).hasCause(failure);
        assertThatThrownBy(pageData::getListedPreventionIds)
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class).hasCause(failure);
        verify(preventionDao).findNotDeletedByDemographicId(7);
        verifyNoMoreInteractions(preventionDao);
    }

    @Test
    @DisplayName("should tell a page before it writes anything that the preventions cannot be read")
    void shouldReportUnreadable_beforeThePageWritesAnyType() {
        Prevention flu = prevention(1, "Flu", 2020);
        Prevention pap = prevention(2, "PAP", 2021);
        when(pap.getPreventionExts())
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("synthetic source failure"));
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(flu, pap));
        PreventionPageData pageData = new PreventionPageData(user, PATIENT, demographicManager);

        assertThat(pageData.canReadAll(java.util.Arrays.asList("Flu", null, "PAP", "MMR"))).isFalse();

        assertThatThrownBy(() -> pageData.getPreventionData("Flu"))
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class);
    }

    @Test
    @DisplayName("should read each listed type once when all of them can be read")
    void shouldKeepPreloadedLists_whenEveryTypeCanBeRead() {
        Prevention flu = prevention(1, "Flu", 2020);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(flu));
        PreventionPageData pageData = new PreventionPageData(user, PATIENT, demographicManager);

        assertThat(pageData.canReadAll(List.of("Flu", "PAP"))).isTrue();

        assertThat(pageData.getPreventionData("Flu")).hasSize(1);
        assertThat(pageData.getPreventionData("PAP")).isEmpty();
        verify(preventionDao).findNotDeletedByDemographicId(7);
        verifyNoMoreInteractions(preventionDao);
    }

    @Test
    @DisplayName("should pass a date that needs review through without remembering it as unreadable")
    void shouldPassTheDateReviewRefusalThrough_withoutMarkingThePageUnreadable() {
        Prevention flu = prevention(1, "Flu", 2020);
        var result = new PreventionExt();
        result.setKeyval("result");
        result.setVal("abnormal");
        when(flu.getPreventionExts()).thenReturn(List.of(result));
        Prevention pap = prevention(2, "PAP", 2021);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(flu, pap));
        when(partialDateDao.findFormatsByTableFieldAndIds(PartialDate.PREVENTION,
                PartialDate.PREVENTION_PREVENTIONDATE, List.of(1, 2))).thenReturn(Map.of(1, "unsupported"));
        PreventionPageData pageData = new PreventionPageData(user, PATIENT, demographicManager);

        assertThatThrownBy(() -> pageData.getPreventionData("Flu"))
                .isExactlyInstanceOf(PreventionDatePrecisionException.class);
        assertThat(pageData.getListedPreventionIds()).isEmpty();
        assertThat(pageData.getPreventionKeyValues("1")).isEmpty();

        assertThat(pageData.getPreventionData("PAP")).hasSize(1);
        assertThat(pageData.getListedPreventionIds()).containsExactly(2);
    }

    @Test
    @DisplayName("should look the patient up once, however many types the page reads")
    void shouldLookPatientUpOnce_whenManyTypesAreRead() {
        PreventionPageData pageData = new PreventionPageData(user, PATIENT, demographicManager);
        for (String type : List.of("Flu", "PAP", "MMR", "Flu")) {
            pageData.getPreventionData(type);
        }

        assertThat(pageData.getDemographic()).isSameAs(patient);
        assertThat(pageData.getDateOfBirth()).isEqualTo(patient.getBirthDay().getTime());
        pageData.getDateOfBirth().setTime(0);
        assertThat(pageData.getDateOfBirth()).isEqualTo(patient.getBirthDay().getTime());
        verify(demographicManager).getDemographic(user, PATIENT);
        verifyNoMoreInteractions(demographicManager);
        verify(preventionDao).findNotDeletedByDemographicId(7);
        verifyNoMoreInteractions(preventionDao);
    }

    @ParameterizedTest
    @ValueSource(ints = {40, 400})
    void shouldReadHistoryDatesAndProvidersOnce_whenListingManyDoses(int count) {
        var providers = mock(ProviderDao.class);
        registerMock(ProviderDao.class, providers);
        var doses = new ArrayList<Prevention>();
        for (int id = 1; id <= count; id++) {
            Prevention dose = new Prevention();
            org.springframework.test.util.ReflectionTestUtils.setField(dose, "id", id);
            dose.setPreventionType(id % 2 == 0 ? "Flu" : "Inf");
            dose.setPreventionDate(new GregorianCalendar(2023, 3, 4).getTime());
            dose.setProviderNo("staff1 ");
            doses.add(dose);
        }
        when(providers.getProviderSummariesByIds(List.of("staff1 "))).thenReturn(Map.of(
                "STAFF1", new ProviderSummaryDTO("STAFF1", "Clinician ", " FAKE", null, "0", null)));
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(doses);
        PreventionPageData page = new PreventionPageData(user, PATIENT, demographicManager);

        assertThat(page.canReadAll(List.of("Inf", "PAP", "MMR", "Inf"))).isTrue();
        assertThat(page.getPreventionData("Inf")).hasSize(count)
                .allSatisfy(row -> assertThat(row).containsEntry("provider_name", " FAKE Clinician "));
        assertThat(page.getListedPreventionIds()).hasSize(count);
        for (int id = 1; id <= count; id++) {
            assertThat(page.getPreventionKeyValues(String.valueOf(id))).isEmpty();
        }
        verify(preventionDao).findNotDeletedByDemographicId(7);
        verify(partialDateDao).findFormatsByTableFieldAndIds(PartialDate.PREVENTION,
                PartialDate.PREVENTION_PREVENTIONDATE, doses.stream().map(Prevention::getId).toList());
        verify(providers).getProviderSummariesByIds(List.of("staff1 "));
        verifyNoMoreInteractions(preventionDao, partialDateDao, providers, extensionDao);
    }

    @Test
    void shouldExposeExtensionsAndBadgeIdsOnlyForListedRows_whenOtherTypesAreLoadedInTheBatch() {
        var flu = prevention(1, "Flu", 2020);
        var td = prevention(2, "Td", 2021);
        var result = new PreventionExt();
        result.setKeyval("result");
        result.setVal("abnormal");
        when(td.getPreventionExts()).thenReturn(List.of(result));
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(flu, td));
        var page = new PreventionPageData(user, PATIENT, demographicManager);

        assertThat(page.getListedPreventionIds()).isEmpty();
        assertThat(page.getPreventionKeyValues("2")).isEmpty();
        verifyNoInteractions(preventionDao);

        assertThat(page.canReadAll(List.of("Inf", "Flu"))).isTrue();
        assertThat(page.getListedPreventionIds()).containsExactly(1);
        assertThat(page.getPreventionKeyValues("2")).isEmpty();
        assertThat(page.getPreventionKeyValues(null)).isEmpty();
        assertThat(page.getPreventionKeyValues("")).isEmpty();
        assertThatThrownBy(() -> page.getPreventionKeyValues("invalid")).isInstanceOf(NumberFormatException.class);

        assertThat(page.getPreventionData(null)).extracting(row -> row.get("id")).containsExactly("1", "2");
        assertThat(page.getPreventionKeyValues("2")).containsEntry("result", "abnormal");
        assertThat(page.getListedPreventionIds()).containsExactlyInAnyOrder(1, 2);
        verify(preventionDao).findNotDeletedByDemographicId(7);
        verifyNoMoreInteractions(preventionDao, extensionDao);
    }

    @Test
    void shouldPreserveRecordedProviderAndOutcome_whenAProviderIsExternalMissingOrBlank() {
        var providers = mock(ProviderDao.class);
        registerMock(ProviderDao.class, providers);
        var external = new Prevention();
        org.springframework.test.util.ReflectionTestUtils.setField(external, "id", 1);
        external.setDemographicId(7);
        external.setPreventionType("Td");
        external.setProviderNo("-1");
        external.setCompletedExternally(true);
        var name = new PreventionExt();
        name.setKeyval("providerName");
        name.setVal("FAKE External Clinic");
        external.addPreventionExt(name);
        var missing = prevention(2, "Td", 2021);
        when(missing.getDemographicId()).thenReturn(7);
        when(missing.getProviderNo()).thenReturn("missing");
        when(missing.getRefusedRawValue()).thenReturn(2);
        var blank = prevention(3, "Td", 2022);
        when(blank.getDemographicId()).thenReturn(7);
        when(blank.getProviderNo()).thenReturn("");
        when(blank.getRefusedRawValue()).thenReturn(1);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(blank, missing, external));
        var page = new PreventionPageData(user, PATIENT, demographicManager);

        var rows = page.getPreventionData("Td");

        assertThat(rows).hasSize(3);
        assertThat(rows.getFirst()).containsEntry("provider_name", "FAKE External Clinic")
                .containsEntry("refused", "3").containsEntry("prevention_date", "Unknown");
        assertThat(rows.get(1)).containsEntry("provider_name", "").containsEntry("refused", "2");
        assertThat(rows.getLast()).doesNotContainKey("provider_name").containsEntry("refused", "1");
        verify(providers).getProviderSummariesByIds(List.of("missing"));
        verifyNoMoreInteractions(providers, extensionDao);
    }

    @Test
    void shouldPreserveChartBlocksAndOrderAliasesTogether_whenHistoryIncludesMergedPatients() {
        var head = prevention(1, "Td", 2025);
        var child = prevention(2, "Td", 2020);
        var earlier = prevention(3, "Td", 2024);
        var retired = prevention(4, "dTap", 2023);
        var current = prevention(5, "Tdap", 2022);
        var pediatric = prevention(6, "DTaP", 2021);
        when(child.getDemographicId()).thenReturn(8);
        when(current.getDemographicId()).thenReturn(8);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(
                List.of(head, earlier, retired, pediatric, child, current));
        PreventionPageData page = new PreventionPageData(user, PATIENT, demographicManager);

        assertThat(page.getPreventionData("Td")).extracting(row -> row.get("id")).containsExactly("3", "1", "2");
        assertThat(page.getPreventionData("Tdap")).extracting(row -> row.get("id")).containsExactly("5", "4");
        assertThat(page.getPreventionData("DTaP")).extracting(row -> row.get("id")).containsExactly("6");
    }

    @Test
    @DisplayName("should read a type's preventions once and give the same list again in the request")
    void shouldReadTypeOnce_whenReadAgainInTheSameRequest() {
        Prevention flu = prevention(11, "Flu", 2024);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(flu));
        PreventionPageData pageData = new PreventionPageData(user, PATIENT, demographicManager);

        ArrayList<Map<String, Object>> first = pageData.getPreventionData("Flu");
        ArrayList<Map<String, Object>> again = pageData.getPreventionData("Flu");

        assertThat(again).isSameAs(first);
        assertThat(first).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("id", "11").containsEntry("type", "Flu");
            assertThat(row).containsEntry("age",
                    UtilDateUtilities.calcAgeAtDate(patient.getBirthDay().getTime(), flu.getPreventionDate()));
        });
        verify(preventionDao, times(1)).findNotDeletedByDemographicId(7);
    }

    @Test
    @DisplayName("should list preventions without ages when the patient or the birth date is missing")
    void shouldLeaveAgesOut_whenPatientOrBirthDateIsMissing() {
        Prevention patientsFlu = prevention(11, "Flu", 2024);
        Prevention missingPatientsFlu = prevention(12, "Flu", 2024);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(patientsFlu));
        when(demographicManager.getDemographic(user, "8")).thenReturn(null);
        when(preventionDao.findNotDeletedByDemographicId(8)).thenReturn(List.of(missingPatientsFlu));
        patient.setYearOfBirth(null);

        PreventionPageData noBirthDate = new PreventionPageData(user, PATIENT, demographicManager);
        PreventionPageData noPatient = new PreventionPageData(user, "8", demographicManager);

        assertThat(noBirthDate.getDateOfBirth()).isNull();
        assertThat(noPatient.getDemographic()).isNull();
        assertThat(noPatient.getDateOfBirth()).isNull();
        assertThat(noBirthDate.getPreventionData("Flu")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("id", "11").containsEntry("age", null));
        assertThat(noPatient.getPreventionData("Flu")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("id", "12").containsEntry("age", null));
    }

    @Test
    @DisplayName("should share nothing between requests, patients or users")
    void shouldLookUpAgain_whenAnotherRequestPatientOrUserReads() {
        LoggedInInfo otherUser = new LoggedInInfo();
        Demographic otherPatient = patient("2001", "11", "02", "M");
        when(demographicManager.getDemographic(otherUser, "8")).thenReturn(otherPatient);

        new PreventionPageData(user, PATIENT, demographicManager).getPreventionData("Flu");
        new PreventionPageData(user, PATIENT, demographicManager).getPreventionData("Flu");
        PreventionPageData other = new PreventionPageData(otherUser, "8", demographicManager);
        other.getPreventionData("Flu");

        assertThat(other.getDemographic()).isSameAs(otherPatient);
        verify(demographicManager, times(2)).getDemographic(user, PATIENT);
        verify(demographicManager).getDemographic(otherUser, "8");
        verify(preventionDao, times(2)).findNotDeletedByDemographicId(7);
        verify(preventionDao).findNotDeletedByDemographicId(8);
    }

    @Test
    @DisplayName("should refuse, reading no preventions, when the user may not read the patient")
    void shouldThrow_whenUserMayNotReadPatient() {
        when(demographicManager.getDemographic(user, PATIENT)).thenThrow(new RuntimeException(DENIED));

        assertThatThrownBy(() -> new PreventionPageData(user, PATIENT, demographicManager))
                .hasMessage(DENIED);
        verifyNoInteractions(preventionDao);
    }

    @ParameterizedTest
    @CsvSource({
        "2025-09-01, pending,  false, Up to date, true,  Y, ----",
        "2025-09-01, normal,   false, Up to date, false, Y, ----",
        "2025-09-01, abnormal, false, Up to date, false, Y, ----",
        "2025-09-01,         , false, Up to date, false, Y, ----",
        "2025-09-01, pending,  true,  Refused,    false, N, ----",
        "2026-09-20, pending,  false, No Info,    false, N, L1",
        "2026-09-19, Pending,  false, Up to date, true,  Y, ----",
        "2020-01-01, pending,  false, Overdue,    true,  N, L1"
    })
    void shouldSeparatePendingPapResultFromScreeningCredit_whenReadingHistory(String date, String result,
            boolean refused, String state, boolean pending, String credit, String recall) {
        Prevention record = pap(1, date, result);
        record.setRefused(refused);
        PreventionReportDisplay row = papReport(List.of(record), credit);
        assertThat(row.state).isEqualTo(state);
        assertThat(row.papResultPending).isEqualTo(pending);
        assertThat(row.nextSuggestedProcedure).isEqualTo(recall);
    }

    @Test
    void shouldClearPendingFlag_whenTheLatestPapCollectionIsFinalized() {
        Prevention previous = pap(1, "2024-09-01", "normal");
        Prevention current = pap(2, "2025-09-01", "pending");
        Prevention future = pap(3, "2027-01-01", "normal");
        var history = List.of(previous, current, future);
        PreventionReportDisplay row = papReport(history, "Y");
        assertThat(row.lastDate).startsWith("2025-09-01");
        assertThat(row.papResultPending).isTrue();

        current.getPreventionExts().getFirst().setVal("normal");
        assertThat(papReport(history, "Y").papResultPending).isFalse();
    }

    @Test
    void shouldIgnoreOlderAndFuturePendingResults_whenTheCurrentPapIsFinal() {
        var history = List.of(pap(1, "2024-09-01", "pending"), pap(2, "2025-09-01", "normal"),
                pap(3, "2027-01-01", "pending"));
        assertThat(papReport(history, "Y").papResultPending).isFalse();
    }

    @Test
    void shouldKeepThePriorCollectionResult_whenTheLatestEntryIsARefusal() {
        Prevention refusal = pap(2, "2026-01-01", "normal");
        refusal.setRefused(true);
        var row = papReport(List.of(pap(1, "2025-09-01", "pending"), refusal), "Y");
        assertThat(row.state).isEqualTo("Refused");
        assertThat(row.lastDate).startsWith("2025-09-01");
        assertThat(row.papResultPending).isTrue();
    }

    private static Prevention pap(int id, String date, String result) {
        var record = new Prevention();
        org.springframework.test.util.ReflectionTestUtils.setField(record, "id", id);
        record.setDemographicId(7);
        record.setPreventionType("PAP");
        record.setPreventionDate(java.sql.Date.valueOf(date));
        if (result != null) {
            var extension = new PreventionExt();
            extension.setKeyval("result");
            extension.setVal(result);
            record.addPreventionExt(extension);
        }
        return record;
    }

    private PreventionReportDisplay papReport(List<Prevention> history, String credit) {
        when(preventionDao.findByTypeAndDemoNo("PAP", 7)).thenReturn(history);
        try (var _ = mockConstruction(EctMeasurementsDataBeanHandler.class)) {
            var report = PreventionReportFactory.getPreventionReport("PAP").runReport(user,
                    new ArrayList<>(List.of(new ArrayList<>(List.of(PATIENT)))), java.sql.Date.valueOf("2026-09-19"));
            var row = (PreventionReportDisplay) ((List<?>) report.get("returnReport")).getFirst();
            assertThat(row.bonusStatus).isEqualTo(credit);
            assertThat(row.billStatus).isEqualTo(credit);
            assertThat(report.get("up2date")).isEqualTo("Y".equals(credit) ? "1" : "0");
            verifyNoInteractions(extensionDao);
            return row;
        }
    }

    @Test
    @DisplayName("should keep the standalone lookup checking the patient on every call")
    void shouldLookPatientUpPerCall_whenCalledWithoutThePage() {
        PreventionData.getPreventionData(user, "Flu", 7);
        PreventionData.getPreventionData(user, "Flu", 7);

        verify(demographicManager, times(2)).getDemographic(user, Integer.valueOf(7));
        verify(preventionDao, times(2)).findByTypeAndDemoNo("Flu", 7);
    }

    @Test
    @DisplayName("should keep the standalone lookup returning nothing when the user may not read the patient")
    void shouldReturnNothing_whenStandaloneLookupIsDenied() {
        // A denial is a SecurityException, as DemographicManagerImpl.checkPrivilege throws it.
        when(demographicManager.getDemographic(user, Integer.valueOf(7))).thenThrow(new SecurityException(DENIED));

        try (LogCapture logs = LogCapture.forLogger(PreventionData.class)) {
            assertThat(PreventionData.getPreventionData(user, "Flu", 7)).isEmpty();

            // An expected outcome, not a fault: one warning with the chart number, no stack trace.
            assertThat(logs.events()).hasSize(1).allSatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getThrown()).isNull();
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("demographicNo=7", "may not read the chart").doesNotContain(DENIED);
            });
        }
        verifyNoInteractions(preventionDao);
    }

    @Test
    @DisplayName("should keep the standalone lookup returning nothing when a patient directive refuses the chart")
    void shouldReturnNothing_whenAPatientDirectiveRefusesTheChart() {
        when(demographicManager.getDemographic(user, Integer.valueOf(7)))
                .thenThrow(new io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException("synthetic directive"));

        try (LogCapture logs = LogCapture.forLogger(PreventionData.class)) {
            assertThat(PreventionData.getPreventionData(user, "Flu", 7)).isEmpty();

            assertThat(logs.events()).noneMatch(event -> event.getLevel().isMoreSpecificThan(Level.ERROR)
                    || event.getThrown() != null);
        }
        verifyNoInteractions(preventionDao);
    }

    @Test
    @DisplayName("should refuse the read, not return an empty history, when the patient lookup itself fails")
    void shouldRefuseTheRead_whenThePatientLookupFails() {
        var failure = new org.springframework.dao.DataAccessResourceFailureException("synthetic source failure");
        when(demographicManager.getDemographic(user, Integer.valueOf(7))).thenThrow(failure);

        // An empty list here would read as "this patient has no preventions".
        assertThatThrownBy(() -> PreventionData.getPreventionData(user, "Flu", 7))
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class).hasCause(failure);
        assertThatThrownBy(() -> PreventionData.getExactPreventionData(user, "Flu", 7))
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class).hasCause(failure);
        assertThatThrownBy(() -> PreventionData.getPreventionData(user, 7))
                .isExactlyInstanceOf(PreventionSourceUnavailableException.class).hasCause(failure);
        verifyNoInteractions(preventionDao);
    }

    @Test
    @DisplayName("should decide what shows from the patient the page looked up, as the per-patient lookup does")
    void shouldDecideDisplay_fromThePatientAlreadyLookedUp() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        Map<String, String> adults = Map.of("name", "Flu", "minAge", "18");
        Map<String, String> children = Map.of("name", "MMR", "maxAge", "17");
        Map<String, String> men = Map.of("name", "PSA", "sex", "M");
        Map<String, Object> adultSet = Map.of("minAge", "18");
        Map<String, Object> childSet = Map.of("maxAge", "17");
        Map<String, Object> womenSet = Map.of("sex", "F");
        Map<String, Object> menSet = Map.of("sex", "M");

        assertThat(config.display(adults, patient, 0)).isTrue();
        assertThat(config.display(children, patient, 0)).isFalse();
        assertThat(config.display(men, patient, 0)).isFalse();
        assertThat(config.getDisplay(adultSet, patient)).isEmpty();
        assertThat(config.getDisplay(womenSet, patient)).isEmpty();
        assertThat(config.getDisplay(childSet, patient)).isEqualTo(HIDDEN);
        assertThat(config.getDisplay(menSet, patient)).isEqualTo(HIDDEN);
        assertThat(config.getDisplay(Map.of(), patient)).isEqualTo(HIDDEN);
        assertThat(config.getDisplay(adultSet, null)).isEqualTo(HIDDEN);
        assertThat(config.getDisplay(Map.of("minAge", "invalid"), patient)).isEqualTo(HIDDEN);
        assertThat(config.display(adults, null, 0)).isFalse();
        verifyNoInteractions(demographicManager);

        assertThat(config.display(user, adults, PATIENT, 0)).isTrue();
        assertThat(config.display(user, children, PATIENT, 0)).isFalse();
        verify(demographicManager, times(2)).getDemographic(user, PATIENT);
    }

    @Test
    @DisplayName("should hide every prevention type without log noise when the patient is missing")
    void shouldHideTypesWithoutLogging_whenPatientIsMissing() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        try (LogCapture logs = LogCapture.forLogger(PreventionDisplayConfig.class)) {
            for (String type : List.of("Flu", "PAP", "MMR")) {
                assertThat(config.display(Map.of("name", type, "minAge", "18"), null, 0)).isFalse();
            }
            assertThat(logs.events()).isEmpty();
        }
        verifyNoInteractions(preventionManager);
    }

    @Test
    @DisplayName("should hide configuration sets without log noise when the patient is missing")
    void shouldHideSetsWithoutLogging_whenPatientIsMissing() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        try (LogCapture logs = LogCapture.forLogger(PreventionDisplayConfig.class)) {
            for (Map<String, Object> set : List.<Map<String, Object>>of(
                    Map.of("minAge", "18"), Map.of("maxAge", "17"), Map.of("sex", "F"))) {
                assertThat(config.getDisplay(set, null)).isEqualTo(HIDDEN);
            }
            assertThat(logs.events()).isEmpty();
        }
    }

    @Test
    @DisplayName("should hide the type without log noise when the patient lookup returns nothing")
    void shouldHideTypeWithoutLogging_whenPatientLookupReturnsNothing() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        when(demographicManager.getDemographic(user, PATIENT)).thenReturn(null);
        try (LogCapture logs = LogCapture.forLogger(PreventionDisplayConfig.class)) {
            assertThat(config.display(user, Map.of("name", "Flu", "minAge", "18"), PATIENT, 0)).isFalse();
            assertThat(logs.events()).noneMatch(event -> event.getLevel().isMoreSpecificThan(Level.WARN));
        }
        verify(demographicManager).getDemographic(user, PATIENT);
        verifyNoInteractions(preventionManager);
    }

    @Test
    @DisplayName("should still log unexpected configuration failures as errors")
    void shouldLogUnexpectedFailure_whenAgeConfigurationIsInvalid() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        try (LogCapture logs = LogCapture.forLogger(PreventionDisplayConfig.class)) {
            assertThat(config.display(Map.of("name", "Flu", "minAge", "invalid"), patient, 0)).isFalse();
            assertThat(logs.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getThrown()).isInstanceOf(NumberFormatException.class);
            });
        }
    }

    @Test
    @DisplayName("should preserve the record threshold override of age and sex filters")
    void shouldPreserveRecordOverride_whenPatientDoesNotMatchFilters() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        Map<String, String> type = Map.of("name", "Flu", "minAge", "200", "sex", "M", "showIfMinRecordNum", "1");
        assertThat(config.display(type, patient, 0)).isFalse();
        assertThat(config.display(type, patient, 1)).isTrue();
        assertThat(config.display(Map.of("name", "Flu", "minAge", "invalid", "showIfMinRecordNum", "1"), patient, 1))
                .isTrue();
        when(preventionManager.hideItem("Flu")).thenReturn(true);
        assertThat(config.display(Map.of("name", "Flu", "showIfMinRecordNum", "0"), patient, 0)).isFalse();
    }

    @Test
    @DisplayName("should decide as hideItem would when the caller gives the hidden types, without asking the manager")
    void shouldMatchHideItem_whenHiddenTypesGiven() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        Map<String, String> flu = Map.of("name", "Flu", "minAge", "18");
        java.util.function.Predicate<String> fluHidden = "Flu"::equals;

        assertThat(config.display(flu, patient, 0, fluHidden)).as("hidden with no record").isFalse();
        assertThat(config.display(flu, patient, 1, fluHidden)).as("a hidden type with a record still shows").isTrue();
        assertThat(config.display(flu, patient, 0, name -> false)).isTrue();
        assertThat(config.display(flu, null, 0, name -> false)).isFalse();
        verify(preventionManager, org.mockito.Mockito.never()).hideItem(org.mockito.ArgumentMatchers.anyString());

        when(preventionManager.hideItem("Flu")).thenReturn(true);
        assertThat(config.display(flu, patient, 0)).as("the three-argument form still asks hideItem").isFalse();
    }

    @Test
    @DisplayName("should apply demographic filters when the record threshold has not been reached")
    void shouldApplyFilters_whenRecordThresholdIsNotReached() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        assertThat(config.display(Map.of("name", "Flu", "minAge", "18", "sex", "F", "showIfMinRecordNum", "2"), patient, 1))
                .isTrue();
        assertThat(config.display(Map.of("name", "Flu", "showIfMinRecordNum", "2"), patient, 1)).isFalse();
        assertThat(config.display(Map.of("name", "Flu"), patient, 0)).isFalse();
    }

    @Test
    @DisplayName("should preserve mapped items, preferred replacements and generic deduplication")
    void shouldPreserveCatalogueMapping_whenLoadingConfiguredPreventions() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        CVCMappingDao savedMappings = PreventionDisplayConfig.cvcMapping;
        CVCImmunizationDao savedImmunizations = PreventionDisplayConfig.cvcImmunizationDao;
        CanadianVaccineCatalogueManager savedCatalogue = PreventionDisplayConfig.cvcManager;
        CVCMappingDao mappings = mock(CVCMappingDao.class);
        CVCImmunizationDao immunizations = mock(CVCImmunizationDao.class);
        CanadianVaccineCatalogueManager catalogue = mock(CanadianVaccineCatalogueManager.class);
        CVCMapping mapped = new CVCMapping();
        mapped.setCvcSnomedId("FAKE-Td");
        CVCMapping preferred = new CVCMapping();
        preferred.setOscarName("MMR");
        preferred.setCvcSnomedId("FAKE-MMR");
        preferred.setPreferCVC(true);
        CVCImmunization td = mock(CVCImmunization.class);
        when(td.getSnomedConceptId()).thenReturn("FAKE-Td");
        when(td.getPicklistName()).thenReturn("FAKE-Td-picklist");
        CVCImmunization mmr = mock(CVCImmunization.class);
        when(mmr.getSnomedConceptId()).thenReturn("FAKE-MMR");
        when(mmr.getPicklistName()).thenReturn("FAKE-MMR-picklist");
        when(mappings.findMultipleByOscarName("Td")).thenReturn(List.of(mapped));
        when(mappings.findMultipleByOscarName("MMR")).thenReturn(List.of(preferred));
        when(immunizations.findBySnomedConceptId("FAKE-Td")).thenReturn(td);
        CVCMapping retired = new CVCMapping();
        retired.setOscarName("Flu");
        retired.setCvcSnomedId("FAKE-Flu");
        retired.setPreferCVC(true);
        CVCImmunization flu = mock(CVCImmunization.class);
        when(flu.getSnomedConceptId()).thenReturn("FAKE-Flu");
        when(flu.getPicklistName()).thenReturn("FAKE-Flu-picklist");
        when(mappings.findMultipleByOscarName("Inf")).thenReturn(List.of(retired));
        when(immunizations.findBySnomedConceptId("FAKE-Flu")).thenReturn(flu);
        when(catalogue.getGenericImmunizationList()).thenReturn(List.of(td, mmr, flu));
        try {
            PreventionDisplayConfig.cvcMapping = mappings;
            PreventionDisplayConfig.cvcImmunizationDao = immunizations;
            PreventionDisplayConfig.cvcManager = catalogue;
            config.loadPreventions();
            // Classic history looks up Inf by name. The modern view iterates
            // the same configured item, enriched with the imported vaccine.
            assertThat(config.getPrevention("Inf")).containsEntry("name", "Inf")
                    .containsEntry("snomedConceptCode", "FAKE-Flu")
                    .containsEntry("cvcName", "FAKE-Flu-picklist");
            assertThat(config.getPreventions()).extracting(item -> item.get("name"))
                    .containsOnlyOnce("Inf", "FAKE-Flu-picklist");
            assertThat(config.getPrevention("Td")).containsEntry("snomedConceptCode", "FAKE-Td")
                    .containsEntry("cvcName", "FAKE-Td-picklist");
            assertThat(config.getPrevention("FAKE-Td-picklist")).containsEntry("snomedConceptCode", "FAKE-Td");
            assertThat(config.isOffered("FAKE-Td-picklist")).isFalse();
            assertThat(config.isOffered("Td")).isTrue();
            assertThat(config.isOffered(null)).isFalse();
            assertThat(config.getPrevention("MMR")).containsEntry("name", "MMR");
            assertThat(config.preferredName("MMR")).isEqualTo("FAKE-MMR-picklist");
            assertThat(config.preferredName("Inf")).isEqualTo("Inf");
            assertThat(config.preferredName(null)).isNull();
            assertThat(config.getPrevention("FAKE-MMR-picklist")).containsEntry("showIfMinRecordNum", "1");
        } finally {
            PreventionDisplayConfig.cvcMapping = savedMappings;
            PreventionDisplayConfig.cvcImmunizationDao = savedImmunizations;
            PreventionDisplayConfig.cvcManager = savedCatalogue;
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Inf", "Flu"})
    @DisplayName("should show both histories once with a current or retired preference")
    void shouldKeepBothHistories_whenThePreferredVaccineHasADifferentName(String mappedName) throws Exception {
        var config = newDisplayConfig();
        var savedMappings = PreventionDisplayConfig.cvcMapping;
        var savedImmunizations = PreventionDisplayConfig.cvcImmunizationDao;
        var savedCatalogue = PreventionDisplayConfig.cvcManager;
        var mappings = mock(CVCMappingDao.class);
        var immunizations = mock(CVCImmunizationDao.class);
        var catalogue = mock(CanadianVaccineCatalogueManager.class);
        var mapping = new CVCMapping();
        mapping.setOscarName(mappedName);
        mapping.setPreferCVC(true);
        mapping.setCvcSnomedId("123");
        when(mappings.findMultipleByOscarName("Inf")).thenReturn(List.of(mapping));
        var vaccine = new CVCImmunization();
        vaccine.setPicklistName("Generic influenza");
        vaccine.setSnomedConceptId("123");
        when(immunizations.findBySnomedConceptId("123")).thenReturn(vaccine);
        when(catalogue.getGenericImmunizationList()).thenReturn(List.of(vaccine, vaccine));
        Prevention imported = prevention(11, "Inf", 2022);
        Prevention recent = prevention(12, "Generic influenza", 2024);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(imported, recent));
        try {
            PreventionDisplayConfig.cvcMapping = mappings;
            PreventionDisplayConfig.cvcImmunizationDao = immunizations;
            PreventionDisplayConfig.cvcManager = catalogue;
            config.loadPreventions();
            boolean currentPreference = "Inf".equals(mappedName);
            assertThat(config.preferredName("Inf")).isEqualTo(currentPreference ? "Generic influenza" : "Inf");
            assertThat(config.isOffered("Inf")).isEqualTo(!currentPreference);
            assertThat(config.isOffered("Generic influenza")).isEqualTo(currentPreference);
            assertThat(config.confirmedType("Generic influenza", "123")).isEqualTo("Inf");
            assertThat(config.hasConfirmedHistory("Inf")).isTrue();
            var page = new PreventionPageData(user, PATIENT, demographicManager);
            // The modern view and print loader enumerate the configured types.
            var names = config.getPreventions().stream().map(item -> item.get("name")).toList();
            assertThat(names).containsOnlyOnce("Inf", "Generic influenza");
            assertThat(names.stream().flatMap(name -> page.getPreventionData(name).stream())
                    .map(row -> row.get("id")).toList()).containsExactlyInAnyOrder("11", "12");
            // Classic view enumerates a configured set and resolves each name.
            String[] classic = (String[]) config.getConfigurationSets().getFirst().get("prevList");
            assertThat(classic).containsOnlyOnce("Inf", "Generic influenza");
            String[] otherChart = (String[]) config.getConfigurationSets().getFirst().get("prevList");
            assertThat(otherChart).isNotSameAs(classic).containsExactly(classic);
            assertThat(java.util.Arrays.stream(classic)
                    .flatMap(name -> page.getPreventionData(config.getPrevention(name).get("name")).stream())
                    .map(row -> row.get("id")).toList()).containsExactlyInAnyOrder("11", "12");

            // Mutations by one chart cannot change the names or presentation in another.
            config.getPrevention("Inf").clear();
            config.getPreventions().forEach(Map::clear);
            assertThat(config.getPrevention("Inf")).containsEntry("name", "Inf");
            assertThat(config.getPreventions()).extracting(item -> item.get("name")).containsExactlyElementsOf(names);

            // A retired picklist name is normalized by the add form to Inf.
            // Reloading a catalogue must also retire the old classic set.
            vaccine.setPicklistName("Flu");
            config.loadPreventions();
            assertThat(config.preferredName("Inf")).isEqualTo("Inf");
            assertThat(config.hasConfirmedHistory("Inf")).isFalse();
            assertThat(config.confirmedType("Generic influenza", "123")).isNull();
            assertThat(config.confirmedType("Flu", "123")).isNull();
            assertThat(config.getPrevention(PreventionTypeAliases.current("Flu"))).containsEntry("name", "Inf");
            assertThat(config.getPreventions()).extracting(item -> item.get("name"))
                    .containsOnlyOnce("Inf").doesNotContain("Flu", "Generic influenza");
            assertThat((String[]) config.getConfigurationSets().getFirst().get("prevList"))
                    .containsOnlyOnce("Inf").doesNotContain("Flu", "Generic influenza");
        } finally {
            PreventionDisplayConfig.cvcMapping = savedMappings;
            PreventionDisplayConfig.cvcImmunizationDao = savedImmunizations;
            PreventionDisplayConfig.cvcManager = savedCatalogue;
        }
    }

    private static CVCImmunization generic(String name, String code) {
        var vaccine = new CVCImmunization();
        vaccine.setPicklistName(name);
        vaccine.setSnomedConceptId(code);
        return vaccine;
    }

    private static PreventionDisplayConfig influenzaCatalogue(List<CVCImmunization> rows) throws Exception {
        return influenzaCatalogue(rows, sharedInfluenzaMappings());
    }

    private static PreventionDisplayConfig influenzaCatalogue(List<CVCImmunization> rows,
                                                              CVCMappingDao mappings) throws Exception {
        var config = newDisplayConfig();
        var originalMappings = PreventionDisplayConfig.cvcMapping;
        var originalCatalogue = PreventionDisplayConfig.cvcManager;
        try {
            PreventionDisplayConfig.cvcMapping = mappings;
            var catalogue = mock(CanadianVaccineCatalogueManager.class);
            when(catalogue.getGenericImmunizationList()).thenReturn(rows);
            PreventionDisplayConfig.cvcManager = catalogue;
            config.loadPreventions();
            config.loadConfigurationSets();
            return config;
        } finally {
            PreventionDisplayConfig.cvcMapping = originalMappings;
            PreventionDisplayConfig.cvcManager = originalCatalogue;
        }
    }

    private List<String> recordedIds(PreventionDisplayConfig config, List<String> names) {
        var page = new PreventionPageData(user, PATIENT, demographicManager);
        return names.stream().filter(name -> config.getPrevention(name) != null)
                .flatMap(name -> page.getPreventionData(name).stream())
                .map(row -> (String) row.get("id")).toList();
    }

    private List<PreventionPrintLoader.Section> print(PreventionDisplayConfig config, String... names) {
        try (var display = mockStatic(PreventionDisplayConfig.class)) {
            display.when(PreventionDisplayConfig::getInstance).thenReturn(config);
            return new PreventionPrintLoader().load(user, PATIENT, names, true).sections();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"conflict", "reversed", "missing", "blank", "mixed"})
    void shouldRetainRecordedDosesWithoutChoosingACode_whenThePicklistNameIsUncertain(String example) throws Exception {
        String name = "Generic influenza";
        var first = generic(name, "123");
        var other = generic(name, "456");
        var missing = generic(name, null);
        var config = influenzaCatalogue(switch (example) {
            case "conflict" -> List.of(first, other, first);
            case "reversed" -> List.of(other, first);
            case "missing" -> List.of(missing);
            case "blank" -> List.of(generic(name, "  "));
            default -> List.of(missing, first);
        });
        var dose = prevention(42, name, 2024);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(dose));

        var modern = config.getPreventions().stream().map(item -> item.get("name")).toList();
        assertThat(recordedIds(config, modern)).containsExactly("42");
        var classic = config.getConfigurationSets().stream()
                .flatMap(set -> Arrays.stream((String[]) set.get("prevList"))).toList();
        assertThat(recordedIds(config, classic)).containsExactly("42");
        assertThat(config.getDisplay(config.getConfigurationSets().getLast(), patient)).isEmpty();
        assertThat(config.isCatalogueUncertain(null)).isFalse();
        assertThat(config.isCatalogueUncertain(name)).isTrue();
        assertThat(config.isCatalogueUncertain("Inf")).isFalse();
        assertThat(config.hasConfirmedHistory("Inf")).isFalse();
        assertThat(config.confirmedType(name, "123")).isNull();
        assertThat(config.getPrevention(name)).containsEntry("catalogueUncertain", "true")
                .doesNotContainKeys("snomedConceptCode", "ispa", "cvcName");
        assertThat(config.isOffered(name)).isFalse();
        assertThat(config.preferredName("Inf")).isEqualTo("Inf");
        assertThat(config.isOffered("Inf")).isTrue();
        assertThat(print(config, name, name)).singleElement().satisfies(section -> {
            assertThat(section.preventionType()).isEqualTo(name);
            assertThat(section.catalogueUncertain()).isTrue();
            assertThat(section.entries()).extracting(PreventionPrintLoader.Entry::date).containsExactly("2024-10-01");
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReadBothNamesOnce_whenAnInfluenzaSetHasTwoNamesForTheSameCode(boolean reverse) throws Exception {
        var first = generic("Generic influenza", "123");
        var other = generic("Generic flu alternate", "123");
        var config = influenzaCatalogue(reverse ? List.of(other, first, other) : List.of(first, other, first));
        var earlierDose = prevention(41, first.getPicklistName(), 2023);
        var laterDose = prevention(42, other.getPicklistName(), 2024);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(earlierDose, laterDose));
        var womens = config.getConfigurationSets().stream()
                .filter(set -> "Women's Preventive Care".equals(set.get("title"))).findFirst().orElseThrow();
        var names = (String[]) womens.get("prevList");
        assertThat(config.preferredName("Inf")).isEqualTo("Inf");
        assertThat(config.hasConfirmedHistory("Inf")).isTrue();
        for (String label : List.of(first.getPicklistName(), other.getPicklistName())) {
            assertThat(config.isOffered(label)).isTrue();
            assertThat(config.getPrevention(label)).containsEntry("name", label)
                    .containsEntry("snomedConceptCode", "123").containsEntry("addType", "Inf");
            assertThat(config.confirmedType(label, "123")).isEqualTo("Inf");
            assertThat(config.confirmedType(label, "456")).isNull();
            assertThat(config.confirmedType(label, " ")).isNull();
            assertThat(config.confirmedType(label, null)).isNull();
        }
        assertThat(config.confirmedType("Inf", "123")).isNull();
        assertThat(config.confirmedType("Unrelated", "123")).isNull();
        assertThat(config.confirmedType(null, "123")).isNull();
        assertThat(config.hasConfirmedHistory(null)).isFalse();
        assertThat(config.hasConfirmedHistory("Td")).isFalse();
        assertThat(recordedIds(config, Arrays.asList(names))).containsExactlyInAnyOrder("41", "42");
        assertThat(recordedIds(config, config.getPreventions().stream().map(item -> item.get("name")).toList()))
                .containsExactlyInAnyOrder("41", "42");
        assertThat(print(config, names)).extracting(PreventionPrintLoader.Section::preventionType)
                .containsExactlyInAnyOrder(first.getPicklistName(), other.getPicklistName());
    }

    @ParameterizedTest
    @CsvSource({"456, true, false", "456, true, true", "123, false, false", "123, false, true"})
    void shouldShowAndPrintBothSavedNamesOnceForReview_whenCurrentAndRetiredMappingsDisagree(
            String retiredCode, boolean retiredPreference, boolean reverse) throws Exception {
        var current = new CVCMapping();
        current.setOscarName("Inf");
        current.setCvcSnomedId("123");
        current.setPreferCVC(true);
        var retired = new CVCMapping();
        retired.setOscarName("Flu");
        retired.setCvcSnomedId(retiredCode);
        retired.setPreferCVC(retiredPreference);
        var mappings = mock(CVCMappingDao.class);
        when(mappings.findMultipleByOscarName("Inf"))
                .thenReturn(reverse ? List.of(retired, current) : List.of(current, retired));
        var first = generic("Generic influenza", "123");
        var other = generic("Generic flu alternate", retiredCode);
        var config = influenzaCatalogue(reverse ? List.of(other, first, other) : List.of(first, other, first), mappings);
        String earlier = first.getPicklistName();
        String later = other.getPicklistName();
        var earlierDose = prevention(41, earlier, 2023);
        var laterDose = prevention(42, later, 2024);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(earlierDose, laterDose));

        var modern = config.getPreventions().stream().map(item -> item.get("name")).toList();
        assertThat(recordedIds(config, modern)).containsExactlyInAnyOrder("41", "42");
        var classic = config.getConfigurationSets().stream()
                .flatMap(set -> Arrays.stream((String[]) set.get("prevList"))).toList();
        assertThat(recordedIds(config, classic)).containsExactlyInAnyOrder("41", "42");
        var review = config.getConfigurationSets().getLast();
        assertThat(review).containsEntry("title", "Immunizations to verify").containsEntry("catalogueReview", true);
        assertThat((String[]) review.get("prevList")).containsExactlyInAnyOrder(earlier, later);
        assertThat(config.hasConfirmedHistory("Inf")).isFalse();
        assertThat(config.confirmedType(earlier, "123")).isNull();
        assertThat(config.confirmedType(later, retiredCode)).isNull();
        for (String name : List.of(earlier, later)) {
            assertThat(config.getPrevention(name)).containsEntry("catalogueUncertain", "true")
                    .doesNotContainKeys("snomedConceptCode", "ispa", "cvcName");
            assertThat(config.isOffered(name)).isFalse();
        }
        assertThat(config.isOffered("Inf")).isTrue();
        assertThat(config.getPrevention("Inf")).doesNotContainKeys("snomedConceptCode", "cvcName");
        var sections = print(config, classic.toArray(String[]::new));
        assertThat(sections).extracting(PreventionPrintLoader.Section::preventionType)
                .containsExactlyInAnyOrder(earlier, later);
        assertThat(sections).allSatisfy(section -> {
            assertThat(section.catalogueUncertain()).isTrue();
            assertThat(section.entries()).extracting(PreventionPrintLoader.Entry::date)
                    .containsExactly(section.preventionType().equals(earlier) ? "2023-10-01" : "2024-10-01");
        });
    }

    private static CVCMappingDao sharedInfluenzaMappings() {
        var mappings = mock(CVCMappingDao.class);
        var preferred = new CVCMapping();
        preferred.setOscarName("Inf");
        preferred.setPreferCVC(true);
        preferred.setCvcSnomedId("123");
        var mapped = new CVCMapping();
        mapped.setOscarName("Local influenza");
        mapped.setCvcSnomedId("123");
        mapped.setPreferCVC(false);
        when(mappings.findMultipleByOscarName("Inf")).thenReturn(List.of(preferred));
        when(mappings.findMultipleByOscarName("Local influenza")).thenReturn(List.of(mapped));
        return mappings;
    }

    @Test
    void shouldWaitForConfirmedHistory_whenTwoChartsOpenDuringCatalogueLoad() throws Exception {
        Field singleton = PreventionDisplayConfig.class.getDeclaredField("preventionDisplayConfig");
        singleton.setAccessible(true);
        Object original = singleton.get(null);
        var mappings = PreventionDisplayConfig.cvcMapping;
        var manager = PreventionDisplayConfig.cvcManager;
        var secondChart = new FutureTask<>(() ->
                PreventionDisplayConfig.getInstance().confirmedType("Generic influenza", "123"));
        try {
            singleton.set(null, newDisplayConfig());
            PreventionDisplayConfig.cvcMapping = sharedInfluenzaMappings();
            var catalogue = mock(CanadianVaccineCatalogueManager.class);
            PreventionDisplayConfig.cvcManager = catalogue;
            when(catalogue.getGenericImmunizationList()).thenAnswer(invocation -> {
                // The XML types are already visible here, but the catalogue rows are still loading.
                Thread reader = Thread.ofPlatform().start(secondChart);
                long start = System.nanoTime();
                while (!secondChart.isDone() && reader.getState() != Thread.State.BLOCKED
                        && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5)) {
                    Thread.onSpinWait();
                }
                return List.of(generic("Generic influenza", "123"));
            });
            assertThat(PreventionDisplayConfig.getInstance().confirmedType("Generic influenza", "123"))
                    .isEqualTo("Inf");
            assertThat(secondChart.get(10, TimeUnit.SECONDS)).isEqualTo("Inf");
        } finally {
            singleton.set(null, original);
            PreventionDisplayConfig.cvcMapping = mappings;
            PreventionDisplayConfig.cvcManager = manager;
        }
    }

    @Test
    void shouldUseTheConfiguredAddTypeOnlyForAUniquePreference() throws Exception {
        var rows = List.of(generic("Generic influenza", "123"), generic("Unmapped vaccine", "456"));
        var mappings = sharedInfluenzaMappings();
        var unique = influenzaCatalogue(rows, mappings);
        assertThat(unique.getPrevention("Generic influenza")).containsEntry("addType", "Inf");
        assertThat(unique.getPrevention("Unmapped vaccine")).doesNotContainKey("addType");
        assertThat(unique.confirmedType("Unmapped vaccine", "456")).isNull();

        var second = new CVCMapping();
        second.setOscarName("Td");
        second.setCvcSnomedId("123");
        second.setPreferCVC(true);
        when(mappings.findMultipleByOscarName("Td")).thenReturn(List.of(second));
        var shared = influenzaCatalogue(rows, mappings);
        assertThat(shared.getPrevention("Generic influenza")).containsEntry("addType", "Generic influenza");
        assertThat(shared.confirmedType("Generic influenza", "123")).isNull();
        assertThat(shared.hasConfirmedHistory("Inf")).isFalse();
        assertThat(shared.hasConfirmedHistory("Td")).isFalse();
    }

    @Test
    void shouldIgnoreBlankTypesAndRequireAUniqueOwnerEvenWithoutVaccineDetails() {
        var mappings = sharedInfluenzaMappings();
        var blank = new CVCMapping();
        blank.setOscarName(" ");
        blank.setCvcSnomedId("123");
        when(mappings.findMultipleByOscarName(" ")).thenReturn(List.of(blank));
        var vaccines = mock(CVCImmunizationDao.class);
        var labels = List.of(generic("Generic influenza", "123"), generic("Generic flu alternate", "123"));
        var unique = PreventionCatalogue.resolve(Set.of(" ", "Inf"), mappings, vaccines, labels);
        assertThat(unique.addTypes()).containsEntry("Generic influenza", "Inf")
                .containsEntry("Generic flu alternate", "Inf");
        var shared = PreventionCatalogue.resolve(Set.of("Inf", "Local influenza"), mappings, vaccines, labels);
        assertThat(shared.addTypes()).containsEntry("Generic influenza", "Generic influenza")
                .containsEntry("Generic flu alternate", "Generic flu alternate");
    }

    @Test
    @DisplayName("should show a shared generic history once in each classic set without offering a second choice")
    void shouldKeepGenericHistory_whenASetListsOnlyThePreferredItemOrBothNames(@TempDir Path directory) throws Exception {
        Path items = Files.writeString(directory.resolve("items.xml"),
                "<preventions><item name='Inf'/><item name='Local influenza'/></preventions>");
        Path sets = Files.writeString(directory.resolve("sets.xml"),
                "<preventionConfig><set title='Standard' prevList='Inf'/>"
                        + "<set title='Both' prevList='Local influenza,Inf'/></preventionConfig>");
        var properties = mock(CarlosProperties.class);
        when(properties.getProperty("PREVENTION_ITEMS")).thenReturn(items.toString());
        when(properties.getProperty("PREVENTION_CONFIG_SETS")).thenReturn(sets.toString());

        var config = newDisplayConfig();
        var savedMappings = PreventionDisplayConfig.cvcMapping;
        var savedImmunizations = PreventionDisplayConfig.cvcImmunizationDao;
        var savedCatalogue = PreventionDisplayConfig.cvcManager;
        var vaccine = new CVCImmunization();
        vaccine.setSnomedConceptId("123");
        vaccine.setPicklistName("Generic influenza");
        var vaccines = mock(CVCImmunizationDao.class);
        when(vaccines.findBySnomedConceptId("123")).thenReturn(vaccine);
        var catalogue = mock(CanadianVaccineCatalogueManager.class);
        when(catalogue.getGenericImmunizationList()).thenReturn(List.of(vaccine));

        try (var settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            PreventionDisplayConfig.cvcMapping = sharedInfluenzaMappings();
            PreventionDisplayConfig.cvcImmunizationDao = vaccines;
            PreventionDisplayConfig.cvcManager = catalogue;
            config.loadPreventions();
            config.loadConfigurationSets();
        } finally {
            PreventionDisplayConfig.cvcMapping = savedMappings;
            PreventionDisplayConfig.cvcImmunizationDao = savedImmunizations;
            PreventionDisplayConfig.cvcManager = savedCatalogue;
        }

        assertThat(config.getPreventions()).extracting(item -> item.get("name"))
                .containsExactly("Inf", "Local influenza", "Generic influenza");
        assertThat(config.isOffered("Inf")).isTrue();
        assertThat(config.isOffered("Local influenza")).isTrue();
        assertThat(config.isOffered("Generic influenza")).isFalse();
        assertThat(config.confirmedType("Generic influenza", "123")).isNull();
        assertThat(config.hasConfirmedHistory("Inf")).isFalse();
        assertThat(config.hasConfirmedHistory("Local influenza")).isFalse();
        var classic = config.getConfigurationSets();
        assertThat((String[]) classic.getFirst().get("prevList")).containsExactly("Inf", "Generic influenza");
        assertThat((String[]) classic.getLast().get("prevList"))
                .containsExactly("Local influenza", "Generic influenza", "Inf");

        var genericDose = prevention(12, "Generic influenza", 2024);
        when(preventionDao.findNotDeletedByDemographicId(7)).thenReturn(List.of(genericDose));
        var page = new PreventionPageData(user, PATIENT, demographicManager);
        for (var set : classic) {
            assertThat(java.util.Arrays.stream((String[]) set.get("prevList"))
                    .flatMap(name -> page.getPreventionData(config.getPrevention(name).get("name")).stream())
                    .map(row -> row.get("id")).toList()).containsExactly("12");
        }
    }

    @Test
    void shouldKeepUnmappedConfiguredNamesAndDefaultToNoUncertainHistoryForOlderCatalogues() {
        var configured = PreventionCatalogue.resolve(Set.of("Inf"), null, null,
                List.of(generic("Inf", "123"), generic("Inf", null)));
        assertThat(configured.uncertainNames()).isEmpty();
        assertThat(configured.generics()).isEmpty();
        var legacy = new PreventionCatalogue(configured.details(), configured.replacements(),
                configured.generics(), configured.historyOnly(), configured.historicalNames());
        assertThat(legacy).isEqualTo(configured);
    }

    @Test
    @DisplayName("should not overwrite a configured key with history for a shared vaccine code")
    void shouldKeepConfiguredKeys_whenAMappedVaccineIsAlsoPreferredByAnotherItem() {
        var mappings = sharedInfluenzaMappings();
        var vaccines = mock(CVCImmunizationDao.class);
        var vaccine = new CVCImmunization();
        vaccine.setPicklistName("Inf");
        vaccine.setSnomedConceptId("123");
        when(vaccines.findBySnomedConceptId("123")).thenReturn(vaccine);

        var result = PreventionCatalogue.resolve(Set.of("Inf", "Local influenza"), mappings, vaccines, List.of(vaccine));
        assertThat(result.historyOnly()).isEmpty();
        assertThat(result.generics()).isEmpty();
        assertThat(result.replacements()).isEmpty();
        assertThat(result.details()).containsOnlyKeys("Local influenza");
    }

    @Test
    @DisplayName("should keep configured vaccines when the preferred catalogue item is unavailable")
    void shouldKeepConfiguredChoices_whenImportedPreferencesHaveNoUsableReplacement() throws Exception {
        PreventionDisplayConfig config = newDisplayConfig();
        CVCMappingDao savedMappings = PreventionDisplayConfig.cvcMapping;
        CanadianVaccineCatalogueManager savedCatalogue = PreventionDisplayConfig.cvcManager;
        CVCMappingDao mappings = mock(CVCMappingDao.class);
        CanadianVaccineCatalogueManager catalogue = mock(CanadianVaccineCatalogueManager.class);
        CVCMapping flu = new CVCMapping();
        flu.setOscarName("Inf");
        flu.setPreferCVC(true);
        flu.setCvcSnomedId("FAKE-Flu");
        when(mappings.findMultipleByOscarName("Inf")).thenReturn(List.of(flu));
        CVCImmunization unnamed = mock(CVCImmunization.class);
        when(unnamed.getSnomedConceptId()).thenReturn("FAKE-Flu");
        CVCImmunization collision = mock(CVCImmunization.class);
        when(collision.getPicklistName()).thenReturn("Inf");
        when(collision.getSnomedConceptId()).thenReturn("OTHER");
        CVCImmunization match = mock(CVCImmunization.class);
        when(match.getPicklistName()).thenReturn("Inf");
        when(match.getSnomedConceptId()).thenReturn("FAKE-Flu");
        CVCImmunization alternate = mock(CVCImmunization.class);
        when(alternate.getPicklistName()).thenReturn("Another picklist");
        when(alternate.getSnomedConceptId()).thenReturn("FAKE-Flu");
        CVCImmunization missingCode = mock(CVCImmunization.class);
        when(missingCode.getPicklistName()).thenReturn("Uncoded");
        try {
            PreventionDisplayConfig.cvcMapping = mappings;
            PreventionDisplayConfig.cvcManager = catalogue;
            for (List<CVCImmunization> offered : List.of(List.<CVCImmunization>of(), List.of(unnamed),
                    List.of(collision, missingCode), List.of(match, alternate), List.of(alternate, match))) {
                when(catalogue.getGenericImmunizationList()).thenReturn(offered);
                config.loadPreventions();
                assertThat(config.isCatalogueUncertain(null)).isFalse();
                assertThat(config.getPrevention("Inf")).doesNotContainKey("snomedConceptCode");
                assertThat(config.getPreventions()).extracting(item -> item.get("name"))
                        .containsOnlyOnce("Inf");
                if (offered.contains(missingCode)) {
                    assertThat(config.getPrevention("Uncoded")).containsEntry("catalogueUncertain", "true");
                    assertThat(config.isOffered("Uncoded")).isFalse();
                } else {
                    assertThat(config.getPrevention("Uncoded")).isNull();
                }
            }
            when(catalogue.getGenericImmunizationList()).thenReturn(List.of(match, collision));
            config.loadPreventions();
            assertThat(config.getPrevention("Inf")).containsEntry("snomedConceptCode", "FAKE-Flu");
            assertThat(config.getPreventions()).extracting(item -> item.get("name")).containsOnlyOnce("Inf");
        } finally {
            PreventionDisplayConfig.cvcMapping = savedMappings;
            PreventionDisplayConfig.cvcManager = savedCatalogue;
        }
    }

    @Test
    @DisplayName("should not select vaccine identities by row order when a clinic catalogue is ambiguous")
    void shouldKeepConfiguredItem_whenGenericNamesOrIdentifiersConflict() {
        var mappings = mock(CVCMappingDao.class);
        var vaccines = mock(CVCImmunizationDao.class);
        var preferred = new CVCMapping();
        preferred.setOscarName("Inf");
        preferred.setPreferCVC(true);
        preferred.setCvcSnomedId("123");
        when(mappings.findMultipleByOscarName("Inf")).thenReturn(List.of(preferred));
        when(mappings.findMultipleByOscarName("MMR")).thenReturn(List.of(new CVCMapping()));
        var first = new CVCImmunization();
        first.setPicklistName("Generic influenza");
        first.setSnomedConceptId("123");
        var second = new CVCImmunization();
        second.setPicklistName("Generic influenza");
        second.setSnomedConceptId("456");
        var names = java.util.Set.of("Inf", "MMR");
        var conflict = PreventionCatalogue.resolve(names, mappings, vaccines, List.of(first, second));
        assertThat(conflict.replacements()).isEmpty();
        assertThat(conflict.generics()).isEmpty();
        assertThat(PreventionCatalogue.resolve(names, mappings, vaccines, List.of(first, first)).generics())
                .containsExactly(first);
        second.setPicklistName("Another picklist");
        second.setSnomedConceptId("123");
        assertThat(PreventionCatalogue.resolve(names, mappings, vaccines, List.of(first, second)).replacements())
                .isEmpty();
    }

    @Test
    @DisplayName("should show or hide every shipped configuration set as the per-call lookup did, at each age boundary")
    void shouldMatchPerCallLookup_forEveryShippedConfigurationSet() throws Exception {
        // Load the shipped sets independently of a previous test's static catalogue beans.
        PreventionDisplayConfig config = influenzaCatalogue(List.of(), mock(CVCMappingDao.class));
        List<Map<String, Object>> sets = new ArrayList<>(config.getConfigurationSets());
        List<BoundaryPatient> patients = boundaryPatients();

        // The nine sets in oscar/prevention/PreventionConfigSets.xml, read by the real loader.
        assertThat(sets).hasSize(9);
        // No shipped set has an upper age alone or a sex alone; these cover those branches too.
        sets.add(Map.of("title", "FAKE up to 19 only", "maxAge", "19"));
        sets.add(Map.of("title", "FAKE women only", "sex", "F"));
        SoftAssertions softly = new SoftAssertions();
        for (Map<String, Object> set : sets) {
            Set<String> outcomes = new HashSet<>();
            for (BoundaryPatient boundary : patients) {
                // The removed getDisplay(LoggedInInfo, Map, String) looked the patient up through
                // DemographicData on every call, then ran the rules getDisplay(Map, Demographic)
                // now holds unchanged. This rebuilds that path; the rules themselves are checked
                // against shows() below.
                String perCallLookup = config.getDisplay(set,
                        new DemographicData().getDemographic(user, boundary.demographicNo()));
                String pageLookup = config.getDisplay(set,
                        new PreventionPageData(user, boundary.demographicNo(), demographicManager).getDemographic());
                softly.assertThat(pageLookup)
                        .as("%s for %s", set.get("title"), boundary)
                        .isEqualTo(perCallLookup)
                        .isEqualTo(shows(set, boundary) ? "" : HIDDEN);
                outcomes.add(pageLookup);
            }
            // Each set is shown to some of these patients and hidden from others, so a rule that
            // always hid (or always showed) a set could not pass.
            softly.assertThat(outcomes).as("%s outcomes", set.get("title")).containsExactlyInAnyOrder("", HIDDEN);
        }
        softly.assertAll();
    }

    /**
     * A FAKE patient whose age today is exactly {@code age}, or no patient at all when
     * {@code demographic} is {@code null} (the number is not stubbed, so the lookup finds nothing).
     */
    private record BoundaryPatient(String demographicNo, int age, String sex, Demographic demographic) {
        @Override
        public String toString() {
            return demographic == null ? "no patient" : sex + " aged " + age;
        }
    }

    /**
     * Both sexes on each side of every age limit in the shipped sets (19/20, 49/50, 54/55,
     * 64/65, 74/75, 80/81), plus newborns and a number with no patient. Each is born a day (two
     * on 29 February in a common birth year) before the birthday that gives the age, so the age
     * still holds tomorrow and a run that crosses midnight is safe.
     */
    private List<BoundaryPatient> boundaryPatients() {
        List<BoundaryPatient> patients = new ArrayList<>();
        LocalDate today = LocalDate.now();
        int demographicNo = 100;
        for (int age : new int[] {0, 19, 20, 49, 50, 54, 55, 64, 65, 74, 75, 80, 81}) {
            LocalDate born = today.minusYears(age).minusDays(1);
            for (String sex : List.of("F", "M")) {
                Demographic demographic = patient(String.valueOf(born.getYear()),
                        String.format("%02d", born.getMonthValue()), String.format("%02d", born.getDayOfMonth()), sex);
                String number = String.valueOf(demographicNo++);
                when(demographicManager.getDemographic(user, number)).thenReturn(demographic);
                patients.add(new BoundaryPatient(number, age, sex, demographic));
            }
        }
        patients.add(new BoundaryPatient(String.valueOf(demographicNo), 0, null, null));
        return patients;
    }

    /**
     * The rule as the prevention page states it, worked out independently of the code under test:
     * a set shows when it has an age range or a sex and the patient meets every one it has.
     */
    private static boolean shows(Map<String, Object> set, BoundaryPatient boundary) {
        String minAge = (String) set.get("minAge");
        String maxAge = (String) set.get("maxAge");
        String sex = (String) set.get("sex");
        if (boundary.demographic() == null || (minAge == null && maxAge == null && sex == null)) {
            return false;
        }
        return (minAge == null || boundary.age() >= Integer.parseInt(minAge))
                && (maxAge == null || boundary.age() <= Integer.parseInt(maxAge))
                && (sex == null || sex.equals(boundary.sex()));
    }

    private static Demographic patient(String year, String month, String day, String sex) {
        Demographic demographic = new Demographic();
        demographic.setYearOfBirth(year);
        demographic.setMonthOfBirth(month);
        demographic.setDateOfBirth(day);
        demographic.setSex(sex);
        return demographic;
    }

    private static Prevention prevention(int id, String type, int year) {
        Prevention prevention = mock(Prevention.class);
        when(prevention.getId()).thenReturn(id);
        when(prevention.getPreventionType()).thenReturn(type);
        when(prevention.getPreventionDate()).thenReturn(new GregorianCalendar(year, 9, 1).getTime());
        return prevention;
    }

    private static PreventionDisplayConfig newDisplayConfig() throws Exception {
        Constructor<PreventionDisplayConfig> constructor = PreventionDisplayConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    private static Object swapPreventionDataField(String name, Object value) throws Exception {
        Field field = PreventionData.class.getDeclaredField(name);
        field.setAccessible(true);
        Object previous = field.get(null);
        field.set(null, value);
        return previous;
    }
}
