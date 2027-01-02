/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmRoutingService;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Unit tests for {@link HrmRoutingService}, {@link HrmDisplayNameResolver},
 * {@link HRMUtil}, and {@link HRMResultsData}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("HRM routing service and display name resolver unit tests")
class HrmRoutingAndDisplayUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"invalid", " 42a ", "2147483648"})
    void shouldReturnNoReportsWithoutQueryingTheInbox_whenPatientNumberIsInvalid(String patientNumber) {
        LoggedInInfo info = mock(LoggedInInfo.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilegeReadOnly(info, "_hrm", SecurityInfoManager.READ, null)).thenReturn(true);
        try (MockedStatic<SpringUtils> spring = Mockito.mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            HRMResultsData inbox = new HRMResultsData();
            assertThat(inbox.populateHRMdocumentsResultsData(info, "999998",
                    null, null, null, patientNumber, "N", null, null, true, 0, 20)).isEmpty();
            assertThat(inbox.isPageOccupied()).isFalse();
        }
    }

    @Test
    void shouldQueryOnlyTheRequestedPatient_whenPatientNumberHasSurroundingSpaces() {
        LoggedInInfo info = mock(LoggedInInfo.class);
        HRMDocumentToProviderDao routes = mock(HRMDocumentToProviderDao.class);
        HrmVersionService versions = mock(HrmVersionService.class);
        when(versions.inboxVersions("999998", 0)).thenReturn(new HrmVersionService.InboxVersions(Map.of(), Set.of()));

        try (MockedStatic<SpringUtils> spring = Mockito.mockStatic(SpringUtils.class)) {
            var security = mock(SecurityInfoManager.class);
            when(security.hasPrivilegeReadOnly(info, "_hrm", "r", null)).thenReturn(true);
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(HRMDocumentToProviderDao.class)).thenReturn(routes);
            spring.when(() -> SpringUtils.getBean(HrmVersionService.class)).thenReturn(versions);

            new HRMResultsData().populateHRMdocumentsResultsData(info, "999998",
                    null, null, null, " 42 ", "N", null, null, true, 0, 20);

            verify(routes).findForInbox(org.mockito.ArgumentMatchers.eq("999998"),
                    org.mockito.ArgumentMatchers.eq(List.of(42)), isNull(), isNull(), isNull(), org.mockito.ArgumentMatchers.eq(2),
                    org.mockito.ArgumentMatchers.eq(0), org.mockito.ArgumentMatchers.eq(true), org.mockito.ArgumentMatchers.eq(0),
                    org.mockito.ArgumentMatchers.eq(20), isNull(), org.mockito.ArgumentMatchers.eq(Set.of()),
                    org.mockito.ArgumentMatchers.eq(List.of()));
        }
    }

    @Test
    void shouldRequireDemographicReadBeforeSearchingByName_whenPatientNumberIsBlank() {
        LoggedInInfo info = mock(LoggedInInfo.class);
        DemographicManager patients = mock(DemographicManager.class);
        HRMDocumentToProviderDao routes = mock(HRMDocumentToProviderDao.class);
        SecurityException denied = new SecurityException("Demographic read denied");
        doThrow(denied).when(patients).checkPrivilege(info, SecurityInfoManager.READ);

        try (MockedStatic<SpringUtils> spring = Mockito.mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(patients);
            var security = mock(SecurityInfoManager.class);
            when(security.hasPrivilegeReadOnly(info, "_hrm", "r", null)).thenReturn(true);
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(HRMDocumentToProviderDao.class)).thenReturn(routes);

            assertThatThrownBy(() -> new HRMResultsData().populateHRMdocumentsResultsData(info, "999998",
                    "FAKE-Alice", null, null, "   ", "N", null, null, true, 0, 20)).isSameAs(denied);
            Mockito.verifyNoInteractions(routes);
        }
    }

    @Test
    void shouldUseReadCommittedLockPreserveEightDigitCnoAndClearUnclaimedPlaceholder_whenDelivering() {
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
        HrmReportSubClassAssignmentRepository subRepo = mock(HrmReportSubClassAssignmentRepository.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        DemographicDao demoDao = mock(DemographicDao.class);
        DemographicCustDao custDao = mock(DemographicCustDao.class);
        IncomingLabRulesDao rulesDao = mock(IncomingLabRulesDao.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);

        when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        when(docDao.findForUpdate(50)).thenReturn(new HRMDocument());

        Provider npProvider = new Provider();
        npProvider.setProviderNo("999010");
        when(providerDao.getProvidersByPractitionerNo("12345678")).thenReturn(List.of(npProvider));

        HRMDocumentToProvider existingAuto = new HRMDocumentToProvider();
        existingAuto.setHrmDocumentId(50);
        existingAuto.setProviderNo("999010");
        existingAuto.setMrpDemographicNo(888);
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(50, "999010")).thenReturn(List.of(existingAuto));

        IncomingLabRules forwardRule = mock(IncomingLabRules.class);
        when(forwardRule.getForwardTypeStrings()).thenReturn(List.of("HRM"));
        when(forwardRule.getFrwdProviderNo()).thenReturn("999020");
        when(rulesDao.findCurrentByProviderNo("999010")).thenReturn(List.of(forwardRule));
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(50, "999020")).thenReturn(List.of());

        HRMReport report = mock(HRMReport.class);
        when(report.getDeliverToUserId()).thenReturn("N12345678");
        when(report.getHCN()).thenReturn("");

        HrmRoutingService service = new HrmRoutingService(
                docDao, toProvDao, subRepo, providerDao, demoDao, custDao, rulesDao, txMgr);

        boolean matched = service.deliverToProviders(50, report);

        assertThat(matched).isTrue();
        ArgumentCaptor<TransactionDefinition> defCaptor = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(txMgr).getTransaction(defCaptor.capture());
        assertThat(defCaptor.getValue().getIsolationLevel())
                .isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);

        verify(docDao).findForUpdate(50);
        verify(toProvDao).deleteByHrmDocumentIdAndProviderNo(50, "-1");
        // Existing automatic-MRP row converted to direct delivery by clearing mrpDemographicNo
        assertThat(existingAuto.getMrpDemographicNo()).isNull();
        verify(toProvDao).merge(existingAuto);

        ArgumentCaptor<HRMDocumentToProvider> persistedCaptor = ArgumentCaptor.forClass(HRMDocumentToProvider.class);
        verify(toProvDao).persist(persistedCaptor.capture());
        assertThat(persistedCaptor.getValue().getProviderNo()).isEqualTo("999020");
        assertThat(persistedCaptor.getValue().getSignedOff()).isEqualTo(0);
        assertThat(persistedCaptor.getValue().getMrpDemographicNo()).isNull();
    }

    @Test
    void shouldValidateQueensResidentProvidersAndSkipBlankDobMatching_whenRouting() {
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
        HrmReportSubClassAssignmentRepository subRepo = mock(HrmReportSubClassAssignmentRepository.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        DemographicDao demoDao = mock(DemographicDao.class);
        DemographicCustDao custDao = mock(DemographicCustDao.class);
        IncomingLabRulesDao rulesDao = mock(IncomingLabRulesDao.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);

        when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        when(docDao.findForUpdate(60)).thenReturn(new HRMDocument());

        Demographic patient = new Demographic();
        patient.setDemographicNo(700);
        patient.setProviderNo("999111");
        when(demoDao.searchDemographicByHIN("1234567890")).thenReturn(List.of(patient));

        DemographicCust cust = new DemographicCust();
        cust.setResident("999222");
        cust.setNurse("999999-missing");
        when(custDao.findAllByDemographicNumber(700)).thenReturn(List.of(cust));

        Provider mrp = new Provider();
        mrp.setProviderNo("999111");
        Provider resident = new Provider();
        resident.setProviderNo("999222");
        when(providerDao.getProvider("999111")).thenReturn(mrp);
        when(providerDao.getProvider("999222")).thenReturn(resident);
        when(providerDao.getProvider("999999-missing")).thenReturn(null);

        HRMReport report = mock(HRMReport.class);
        when(report.getDeliverToUserId()).thenReturn("X");
        when(report.getHCN()).thenReturn("1234567890");
        when(report.getDateOfBirthAsString()).thenReturn("");

        String previousTagging = CarlosProperties.getInstance().getProperty("queens_resident_tagging");
        CarlosProperties.getInstance().setProperty("queens_resident_tagging", "yes");
        try {
            HrmRoutingService service = new HrmRoutingService(
                    docDao, toProvDao, subRepo, providerDao, demoDao, custDao, rulesDao, txMgr);

            // Blank DOB must skip demographic matching
            assertThat(service.matchDemographic(report)).isNull();
            // Queens resident tagging adds only verified providers (skipping nonexistent nurse)
            assertThat(service.deliverToProviders(60, report)).isTrue();
            verify(providerDao, never()).getProvidersByPractitionerNo(any());
            verify(toProvDao).findByHrmDocumentIdAndProviderNoList(60, "999111");
            verify(toProvDao).findByHrmDocumentIdAndProviderNoList(60, "999222");
            verify(toProvDao, never()).findByHrmDocumentIdAndProviderNoList(60, "999999-missing");
        } finally {
            if (previousTagging == null) {
                CarlosProperties.getInstance().remove("queens_resident_tagging");
            } else {
                CarlosProperties.getInstance().setProperty("queens_resident_tagging", previousTagging);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"FAC-1,CTHEAD", "FAC-1,", "FAC-1,''", "FAC-1,'   '", ",CTHEAD", "' ',CTHEAD"})
    void shouldUseActiveSubClassAfterOneLookup_whenNoRuleMatches(String facility, String mnemonic) {
        HRMDocumentSubClass inactiveLowerId = new HRMDocumentSubClass();
        inactiveLowerId.setId(1);
        inactiveLowerId.setSubClass("XR");
        inactiveLowerId.setSubClassDescription("Inactive Older Choice");
        inactiveLowerId.setActive(false);

        HRMDocumentSubClass activeHigherId = new HRMDocumentSubClass();
        activeHigherId.setId(2);
        activeHigherId.setSubClass("CT");
        activeHigherId.setSendingFacilityId(facility);
        activeHigherId.setSubClassMnemonic(mnemonic);
        activeHigherId.setSubClassDescription("Clinician Selected CT");
        activeHigherId.setActive(true);

        HRMDocument doc = new HRMDocument();
        doc.setReportType("Diagnostic Imaging Report");
        doc.setReportStatus("C");
        doc.setAccompanyingSubClasses(Set.of(inactiveLowerId, activeHigherId));

        HrmFacilitySubClassRuleRepository rules = mock(HrmFacilitySubClassRuleRepository.class);
        try (MockedStatic<SpringUtils> spring = Mockito.mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(HrmFacilitySubClassRuleRepository.class)).thenReturn(rules);

            HrmDisplayNameResolver.ResolvedLabels resolved = HrmDisplayNameResolver.resolve(doc, null);
            assertThat(resolved.displaySubClass()).isEqualTo("Clinician Selected CT");
            assertThat(resolved.displayName()).isEqualTo("(Cancelled) Clinician Selected CT");
            verify(rules, only()).findApplicable("Diagnostic Imaging Report", "CT", facility, mnemonic);
        }
    }

    @Test
    void shouldUseObservationThenEditedRule_whenMatchingDescriptionWasBlank() {
        HRMReport report = mock(HRMReport.class);
        when(report.getFirstReportClass()).thenReturn("Cardio Respiratory Report");
        when(report.getAccompanyingObservations()).thenReturn(List.of(
                new HRMReport.AccompanyingObservation("ECG", "REST", "Resting ECG", null)));
        HrmFacilitySubClassRule blank = new HrmFacilitySubClassRule();
        blank.setSubClassDescription("   ");
        HrmFacilitySubClassRule edited = new HrmFacilitySubClassRule();
        edited.setSubClassDescription(" Updated ECG ");
        HrmFacilitySubClassRuleRepository rules = mock(HrmFacilitySubClassRuleRepository.class);
        when(rules.findApplicable("Cardio Respiratory Report", "ECG", null, "REST")).thenReturn(blank, edited);

        try (MockedStatic<SpringUtils> spring = Mockito.mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(HrmFacilitySubClassRuleRepository.class)).thenReturn(rules);

            assertThat(HrmDisplayNameResolver.resolve(null, report).displayName()).isEqualTo("Resting ECG");
            assertThat(HrmDisplayNameResolver.resolve(null, report).displayName()).isEqualTo("Updated ECG");
            verify(rules, times(2)).findApplicable("Cardio Respiratory Report", "ECG", null, "REST");
            verifyNoMoreInteractions(rules);
        }
    }

    @Test
    void shouldPreservePlainSubClass_whenParsingCaretDelimitedNames() {
        assertThat(HrmDisplayNameResolver.parseCaretOrPlainSubClass("DS^Discharge Summary"))
                .isEqualTo("Discharge Summary");
        assertThat(HrmDisplayNameResolver.parseCaretOrPlainSubClass("Discharge Summary"))
                .isEqualTo("Discharge Summary");
        assertThat(HrmDisplayNameResolver.parseCaretOrPlainSubClass("DS^ "))
                .isEqualTo("DS");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldExcludeWinnerFromVersionsList_inHrmUtilListDocuments() {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMCategoryDao catDao = mock(HRMCategoryDao.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        when(info.getLocale()).thenReturn(Locale.ENGLISH);
        when(sec.hasPrivilege(info, "_hrm", SecurityInfoManager.READ, null)).thenReturn(true);
        when(sec.hasPrivilege(info, "_hrm", SecurityInfoManager.READ, "4242")).thenReturn(true);
        when(sec.hasPrivilege(info, "_demographic", SecurityInfoManager.READ, "4242")).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(info, "_hrm", SecurityInfoManager.READ, null)).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(info, "_hrm", SecurityInfoManager.READ, "4242")).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(info, "_demographic", SecurityInfoManager.READ, "4242")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(info, 4242)).thenReturn(true);

        HRMDocumentToDemographic linkOlder = new HRMDocumentToDemographic();
        linkOlder.setHrmDocumentId(101);
        linkOlder.setDemographicNo(4242);
        HRMDocumentToDemographic linkNewer = new HRMDocumentToDemographic();
        linkNewer.setHrmDocumentId(102);
        linkNewer.setDemographicNo(4242);
        HRMDocumentToDemographic linkSingleton = new HRMDocumentToDemographic();
        linkSingleton.setHrmDocumentId(103);
        linkSingleton.setDemographicNo(4242);
        when(toDemoDao.findByDemographicNo("4242")).thenReturn(List.of(linkOlder, linkNewer, linkSingleton));
        when(toDemoDao.findByHrmDocumentIds(any())).thenReturn(List.of(linkOlder, linkNewer, linkSingleton));

        HRMDocument docOlder = new HRMDocument();
        docOlder.setId(101);
        docOlder.setReportFile("older.xml");
        docOlder.setReportDate(new GregorianCalendar(2026, Calendar.OCTOBER, 10).getTime());
        docOlder.setTimeReceived(new GregorianCalendar(2026, Calendar.OCTOBER, 10, 9, 0).getTime());
        HRMDocument docNewer = new HRMDocument();
        docNewer.setId(102);
        docNewer.setReportFile("newer.xml");
        docNewer.setReportDate(new GregorianCalendar(2026, Calendar.OCTOBER, 12).getTime());
        docNewer.setTimeReceived(new GregorianCalendar(2026, Calendar.OCTOBER, 12, 9, 0).getTime());
        HRMDocument docSingleton = new HRMDocument();
        docSingleton.setId(103);
        docSingleton.setReportFile("single.xml");
        docSingleton.setReportDate(new GregorianCalendar(2026, Calendar.OCTOBER, 15).getTime());
        docSingleton.setTimeReceived(new GregorianCalendar(2026, Calendar.OCTOBER, 15, 9, 0).getTime());
        when(docDao.findByIds(any())).thenReturn(List.of(docOlder, docNewer, docSingleton));

        HRMReport repOlder = mock(HRMReport.class);
        when(repOlder.getSendingFacilityId()).thenReturn("FAC-1");
        when(repOlder.getSendingFacilityReportNo()).thenReturn("RPT-GRP");
        when(repOlder.getDeliverToUserId()).thenReturn("999998");
        when(repOlder.getFirstReportEventTime()).thenReturn(new GregorianCalendar(2026, Calendar.OCTOBER, 10));

        HRMReport repNewer = mock(HRMReport.class);
        when(repNewer.getSendingFacilityId()).thenReturn("FAC-1");
        when(repNewer.getSendingFacilityReportNo()).thenReturn("RPT-GRP");
        when(repNewer.getDeliverToUserId()).thenReturn("999998");
        when(repNewer.getFirstReportEventTime()).thenReturn(new GregorianCalendar(2026, Calendar.OCTOBER, 12));

        HRMReport repSingleton = mock(HRMReport.class);
        when(repSingleton.getSendingFacilityId()).thenReturn("FAC-1");
        when(repSingleton.getSendingFacilityReportNo()).thenReturn("RPT-SOLO");
        when(repSingleton.getDeliverToUserId()).thenReturn("999998");
        when(repSingleton.getFirstReportEventTime()).thenReturn(new GregorianCalendar(2026, Calendar.OCTOBER, 15));

        String previousRegion = CarlosProperties.getInstance().getProperty("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        try (MockedStatic<SpringUtils> springMock = Mockito.mockStatic(SpringUtils.class);
             MockedStatic<HRMReportParser> parserMock = Mockito.mockStatic(HRMReportParser.class)) {
            springMock.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(sec);
            springMock.when(() -> SpringUtils.getBean(HRMDocumentToDemographicDao.class)).thenReturn(toDemoDao);
            springMock.when(() -> SpringUtils.getBean(HRMDocumentDao.class)).thenReturn(docDao);
            springMock.when(() -> SpringUtils.getBean(HRMCategoryDao.class)).thenReturn(catDao);
            parserMock.when(() -> HRMReportParser.parseReport(info, "older.xml")).thenReturn(repOlder);
            parserMock.when(() -> HRMReportParser.parseReport(info, "newer.xml")).thenReturn(repNewer);
            parserMock.when(() -> HRMReportParser.parseReport(info, "single.xml")).thenReturn(repSingleton);

            List<HashMap<String, ? extends Object>> rows = HRMUtil.listHRMDocuments(
                    info, "report_date", false, "4242", true);
            assertThat(rows).hasSize(2);

            HashMap<String, ? extends Object> soloRow = rows.stream()
                    .filter(r -> Integer.valueOf(103).equals(r.get("id")))
                    .findFirst()
                    .orElseThrow();
            assertThat((List<HrmVersionService.Version>) soloRow.get("versions")).isEmpty();
            assertThat(soloRow.get("duplicateLabIds")).isEqualTo("");

            HashMap<String, ? extends Object> groupedRow = rows.stream()
                    .filter(r -> Integer.valueOf(102).equals(r.get("id")))
                    .findFirst()
                    .orElseThrow();
            List<HrmVersionService.Version> versions =
                    (List<HrmVersionService.Version>) groupedRow.get("versions");
            assertThat(versions).extracting(HrmVersionService.Version::id).containsExactly(101);
            assertThat(groupedRow.get("duplicateLabIds")).isEqualTo("101");
        } finally {
            if (previousRegion == null) {
                CarlosProperties.getInstance().remove("billregion");
            } else {
                CarlosProperties.getInstance().setProperty("billregion", previousRegion);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPreserveLinkedAndUnassignedReports_whenReadIsGeneralOrPatientSpecific(boolean generalRead) {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        DemographicManager demoMgr = mock(DemographicManager.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
        HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        when(sec.hasPrivilege(info, "_hrm", SecurityInfoManager.READ, "4242")).thenReturn(true);
        when(sec.hasPrivilege(info, "_demographic", SecurityInfoManager.READ, "4242")).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(info, "_hrm", SecurityInfoManager.READ, null)).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(info, "_hrm", SecurityInfoManager.READ, "4242")).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(info, "_demographic", SecurityInfoManager.READ, "4242")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(info, 4242)).thenReturn(true);

        HRMDocumentToProvider matchedRoute = new HRMDocumentToProvider();
        matchedRoute.setHrmDocumentId(201);
        matchedRoute.setProviderNo("999998");
        matchedRoute.setSignedOff(0);
        HRMDocumentToProvider unmatchedRoute = new HRMDocumentToProvider();
        unmatchedRoute.setHrmDocumentId(202);
        unmatchedRoute.setProviderNo("999998");
        unmatchedRoute.setSignedOff(0);
        when(toProvDao.findForInbox(any(), any(), any(), any(), any(), any(), any(),
                Mockito.anyBoolean(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(matchedRoute, unmatchedRoute));

        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(201);
        link.setDemographicNo(4242);
        when(toDemoDao.findByHrmDocumentIds(any())).thenReturn(List.of(link));

        HRMDocument matchedDoc = new HRMDocument();
        matchedDoc.setId(201);
        matchedDoc.setReportFile("matched.xml");
        matchedDoc.setTimeReceived(new Date());
        HRMDocument unmatchedDoc = new HRMDocument();
        unmatchedDoc.setId(202);
        unmatchedDoc.setReportFile("unmatched.xml");
        unmatchedDoc.setTimeReceived(new Date());
        when(docDao.findByIds(any())).thenReturn(List.of(matchedDoc, unmatchedDoc));

        Demographic patient = new Demographic();
        patient.setDemographicNo(4242);
        patient.setFirstName("FAKE-Alice");
        patient.setLastName("FAKE-Patient");
        patient.setSex("F");
        patient.setHin("1234567890");
        when(sec.hasPrivilegeReadOnly(info, "_demographic", SecurityInfoManager.READ, null)).thenReturn(generalRead);
        if (generalRead) {
            when(demoMgr.getDemographics(info, List.of(4242))).thenReturn(List.of(patient));
        } else {
            when(demoMgr.getDemographic(info, Integer.valueOf(4242))).thenReturn(patient);
            when(demoMgr.getDemographics(any(), any())).thenThrow(new SecurityException("missing required sec object (_demographic)"));
        }

        HRMReport matchedReport = mock(HRMReport.class);
        when(matchedReport.getResultStatus()).thenReturn("S");
        HRMReport unmatchedReport = mock(HRMReport.class);
        when(unmatchedReport.getResultStatus()).thenReturn("S");
        when(unmatchedReport.getLegalName()).thenReturn("FAKE-Unmatched");

        try (MockedStatic<SpringUtils> springMock = Mockito.mockStatic(SpringUtils.class);
             MockedStatic<HRMReportParser> parserMock = Mockito.mockStatic(HRMReportParser.class)) {
            springMock.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(demoMgr);
            springMock.when(() -> SpringUtils.getBean(HRMDocumentToProviderDao.class)).thenReturn(toProvDao);
            springMock.when(() -> SpringUtils.getBean(InboxDateSearchTypeResolver.class))
                    .thenReturn(new InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class)));
            springMock.when(() -> SpringUtils.getBean(HrmVersionService.class))
                    .thenReturn(new HrmVersionService(docDao, toDemoDao, sec));
            springMock.when(() -> SpringUtils.getBean(HRMDocumentToDemographicDao.class)).thenReturn(toDemoDao);
            springMock.when(() -> SpringUtils.getBean(HRMDocumentDao.class)).thenReturn(docDao);
            springMock.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(sec);
            parserMock.when(() -> HRMReportParser.parseReport(info, "matched.xml")).thenReturn(matchedReport);
            parserMock.when(() -> HRMReportParser.parseReport(info, "unmatched.xml")).thenReturn(unmatchedReport);

            Collection<LabResultData> rows = new HRMResultsData().populateHRMdocumentsResultsData(
                    info, "999998", "N", null, null, false, 0, 20);
            assertThat(rows).hasSize(2);

            LabResultData matchedRow = rows.stream()
                    .filter(r -> "201".equals(r.segmentID))
                    .findFirst()
                    .orElseThrow();
            if (generalRead) {
                verify(demoMgr).getDemographics(info, List.of(4242));
                verify(demoMgr, never()).getDemographic(any(), any(Integer.class));
            } else {
                verify(demoMgr).getDemographic(info, Integer.valueOf(4242));
                verify(demoMgr, never()).getDemographics(any(), any());
            }
            assertThat(matchedRow.isMatchedToPatient()).isTrue();
            assertThat(matchedRow.getLabPatientId()).isEqualTo("4242");
            assertThat(matchedRow.accessionNumber).isNull();

            LabResultData unmatchedRow = rows.stream()
                    .filter(r -> "202".equals(r.segmentID))
                    .findFirst()
                    .orElseThrow();
            assertThat(unmatchedRow.isMatchedToPatient()).isFalse();
            assertThat(unmatchedRow.getLabPatientId()).isEqualTo("-1");
            assertThat(unmatchedRow.accessionNumber).isNull();
        }
    }
}
