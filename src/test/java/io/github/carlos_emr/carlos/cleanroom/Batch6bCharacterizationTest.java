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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Counts;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Operation;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.PatientCount;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxPatientFilter;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.SQLException;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.dao.DataRetrievalFailureException;

/**
 * Pure black-box characterization tests for Track 1 Batch 6b external contracts:
 * {@link CategoryData} and {@link PatientInfo} (minimal Tier B ABI) and the remaining
 * document-inbox routes.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 6b oscarMDS inbox UI and CategoryData characterization")
@ExtendWith(MockInvocationReleaseExtension.class)
class Batch6bCharacterizationTest extends CarlosUnitTestBase {

    private static final String INBOX_MANAGE_ACTION = "documentManager/inboxManage";

    private SecurityInfoManager securityInfoManager;
    private InboxCategoryDao inboxCategoryDao;

    @BeforeEach
    void setUp() throws Exception {
        securityInfoManager = mock(SecurityInfoManager.class);
        inboxCategoryDao = mock(InboxCategoryDao.class);
        SystemPreferencesDao systemPreferencesDao = mock(SystemPreferencesDao.class);

        when(inboxCategoryDao.count(any(), any(), nullable(String.class)))
                .thenReturn(new Counts(0, List.of()));
        when(inboxCategoryDao.count(any(), any(), nullable(String.class), any()))
                .thenReturn(new Counts(0, List.of()));

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderInboxRoutingDao.class, mock(ProviderInboxRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(SecObjectNameDao.class, mock(SecObjectNameDao.class));
        registerMock(QueueDao.class, mock(QueueDao.class));
        registerMock(InboxResultsDao.class, mock(InboxResultsDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(InboxDateSearchService.class, new InboxDateSearchService(systemPreferencesDao));
        registerMock(InboxDateSearchTypeResolver.class, new InboxDateSearchTypeResolver(systemPreferencesDao));
        registerMock(InboxCategoryDao.class, inboxCategoryDao);
        registerMock(DocumentDao.class, mock(DocumentDao.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(OscarLogDao.class, mock(OscarLogDao.class));
        registerMock(SystemPreferencesDao.class, systemPreferencesDao);
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(HrmVersionService.class, new HrmVersionService(
                mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao.class),
                mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class),
                securityInfoManager));
    }

    @Test
    void shouldDeclareInboxManageRoutes_forDocuments() {
        assertThat(PageRoutes.has("/" + INBOX_MANAGE_ACTION)).isFalse();
        assertThat(PageRoutes.has("/documentManager/InboxManageDocumentsInQueues")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageAddQueue")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageRemoveDocumentFromQueues")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageDocumentPatient")).isTrue();
        assertThat(PageRoutes.has("/documentManager/InboxManageLabPatient")).isTrue();
    }

    @Test
    void shouldOrderByLastThenFirstNameAndCompareEqualityById_inPatientInfo() {
        PatientInfo alice = new PatientInfo(101, "FAKE-Alice", "FAKE-Adams");
        PatientInfo bob = new PatientInfo(102, "FAKE-Bob", "FAKE-Baker");
        PatientInfo clara = new PatientInfo(103, "FAKE-Clara", "FAKE-Baker");
        PatientInfo sameIdAsAlice = new PatientInfo(101, "FAKE-Other", "FAKE-Zebra");

        assertThat(alice.getId()).isEqualTo(101);
        assertThat(alice.getFirstName()).isEqualTo("FAKE-Alice");
        assertThat(alice.getLastName()).isEqualTo("FAKE-Adams");
        assertThat(alice.getDocCount()).isZero();
        assertThat(alice.getLabCount()).isZero();
        assertThat(alice.getHrmCount()).isZero();

        assertThat(alice.compareTo(bob)).isNegative();
        assertThat(bob.compareTo(clara)).isNegative();
        assertThat(clara.compareTo(alice)).isPositive();
        assertThat(alice).isEqualTo(sameIdAsAlice);
        assertThat(alice).isNotEqualTo(bob);
    }

    @Test
    void shouldRejectImpossibleDateBoundBeforeQueryingDao_inCategoryData() {
        CategoryData categoryData = new CategoryData(
                "", "", "", false, true, "999998", "N", "all", "2026-02-30", "");

        assertThatThrownBy(categoryData::populateCountsAndPatients)
                .isInstanceOf(DateTimeParseException.class);
        verifyNoInteractions(inboxCategoryDao);
    }

    @Test
    void shouldAggregateMatchedUnmatchedAndSortedPatients_inCategoryData() throws Exception {
        when(inboxCategoryDao.count(any(), eq(Operation.DOCUMENT_PATIENT), isNull()))
                .thenReturn(new Counts(3, List.of(
                        new PatientCount(20, "FAKE-Zara", "FAKE-Young", 0, 2, 0),
                        new PatientCount(10, "FAKE-Ada", "FAKE-Adams", 0, 1, 0))));
        when(inboxCategoryDao.count(any(), eq(Operation.LAB_PATIENT), isNull()))
                .thenReturn(new Counts(4, List.of(
                        new PatientCount(10, "FAKE-Ada", "FAKE-Adams", 4, 0, 0))));
        when(inboxCategoryDao.count(any(), eq(Operation.HRM_PATIENT), isNull()))
                .thenReturn(new Counts(2, List.of(
                        new PatientCount(10, "FAKE-Ada", "FAKE-Adams", 0, 2, 2))));
        when(inboxCategoryDao.count(any(), eq(Operation.DOCUMENT_UNMATCHED), isNull()))
                .thenReturn(new Counts(5, List.of()));
        when(inboxCategoryDao.count(any(), eq(Operation.LAB_UNMATCHED), isNull()))
                .thenReturn(new Counts(6, List.of()));
        when(inboxCategoryDao.count(any(), eq(Operation.HRM_UNMATCHED), isNull()))
                .thenReturn(new Counts(1, List.of()));

        CategoryData categoryData = new CategoryData(
                "", "", "", false, true, "999998", "N", "all", "", "");
        categoryData.populateCountsAndPatients();

        assertThat(categoryData.getUnmatchedDocs()).isEqualTo(5);
        assertThat(categoryData.getUnmatchedLabs()).isEqualTo(6);
        assertThat(categoryData.getMatchedHRMCount()).isEqualTo(2);
        assertThat(categoryData.getUnmatchedHRMCount()).isEqualTo(1);
        assertThat(categoryData.getTotalDocs()).isEqualTo(11);
        assertThat(categoryData.getTotalLabs()).isEqualTo(10);

        List<PatientInfo> patients = categoryData.getPatientList();
        assertThat(patients).hasSize(2);
        assertThat(patients.get(0).getId()).isEqualTo(10);
        assertThat(patients.get(0).getDocCount()).isEqualTo(3);
        assertThat(patients.get(0).getLabCount()).isEqualTo(4);
        assertThat(patients.get(0).getHrmCount()).isEqualTo(2);
        assertThat(patients.get(1).getId()).isEqualTo(20);
        assertThat(patients.get(1).getDocCount()).isEqualTo(2);
        assertThat(patients.get(1).getLabCount()).isZero();
        assertThat(patients.get(1).getHrmCount()).isZero();
    }

    @Test
    void shouldWithholdUnreadableHrmPatientsAndApplyVisibilityFilter_inCategoryData() throws Exception {
        LoggedInInfo actor = mock(LoggedInInfo.class);
        InboxPatientFilter visibility = CategoryData.visibilityFor(securityInfoManager, actor);
        assertThat(visibility).isNotNull();

        when(inboxCategoryDao.count(any(), eq(Operation.HRM_PATIENT), isNull()))
                .thenReturn(new Counts(5, List.of(
                        new PatientCount(10, "FAKE-Ada", "FAKE-Adams", 0, 2, 2),
                        new PatientCount(99, "FAKE-Locked", "FAKE-Patient", 0, 3, 3))));

        CategoryData categoryData = new CategoryData(
                "", "", "", false, true, "999998", "N", "all", "", "");
        categoryData.setPatientFilter(visibility);
        categoryData.setHrmPatientReadable(patientId -> patientId != 99);
        categoryData.populateCountsAndPatients();

        assertThat(categoryData.getMatchedHRMCount()).isEqualTo(2);
        assertThat(categoryData.getTotalDocs()).isEqualTo(2);
        assertThat(categoryData.getPatientList())
                .extracting(PatientInfo::getId)
                .containsExactly(10);
    }

    @Test
    void shouldSkipHrmQueriesWhenAbnormalOnlyAndFailClosedOnDaoError_inCategoryData() throws Exception {
        CategoryData abnormalOnly = new CategoryData(
                "", "", "", false, true, "999998", "N", "abnormalOnly", "", "");
        abnormalOnly.populateCountsAndPatients();

        verify(inboxCategoryDao, never()).count(any(), eq(Operation.HRM_PATIENT), nullable(String.class));
        verify(inboxCategoryDao, never()).count(any(), eq(Operation.HRM_UNMATCHED), nullable(String.class));
        assertThat(abnormalOnly.getMatchedHRMCount()).isZero();
        assertThat(abnormalOnly.getUnmatchedHRMCount()).isZero();

        when(inboxCategoryDao.count(any(), eq(Operation.DOCUMENT_PATIENT), isNull()))
                .thenThrow(new DataRetrievalFailureException("simulated count failure"));
        CategoryData failing = new CategoryData(
                "", "", "", false, true, "999998", "N", "all", "", "");

        assertThatThrownBy(failing::populateCountsAndPatients)
                .isInstanceOf(SQLException.class);
        assertThatThrownBy(failing::getTotalDocs)
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(failing::getTotalLabs)
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(failing::getPatientList)
                .isInstanceOf(IllegalStateException.class);
    }
}
