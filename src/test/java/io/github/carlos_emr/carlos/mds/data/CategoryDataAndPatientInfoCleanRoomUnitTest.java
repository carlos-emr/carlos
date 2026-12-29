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
package io.github.carlos_emr.carlos.mds.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Counts;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Filter;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Operation;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.PatientCount;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxPatientFilter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import java.sql.SQLException;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Clean-room unit tests for {@link PatientInfo} and {@link CategoryData}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("CategoryData and PatientInfo clean-room behavior")
class CategoryDataAndPatientInfoCleanRoomUnitTest extends CarlosUnitTestBase {

    private InboxCategoryDao categoryDao;
    private InboxDateSearchTypeResolver dateSearchTypeResolver;

    @BeforeEach
    void setUp() throws Exception {
        categoryDao = mock(InboxCategoryDao.class);
        dateSearchTypeResolver = mock(InboxDateSearchTypeResolver.class);

        when(dateSearchTypeResolver.resolve()).thenReturn(DateSearchType.SERVICE_OBSERVATION);
        when(categoryDao.count(any(), any(), nullable(String.class)))
                .thenReturn(new Counts(0, List.of()));
        when(categoryDao.count(any(), any(), nullable(String.class), any()))
                .thenReturn(new Counts(0, List.of()));

        registerMock(InboxCategoryDao.class, categoryDao);
        registerMock(InboxDateSearchTypeResolver.class, dateSearchTypeResolver);
        registerMock(DocumentDao.class, mock(DocumentDao.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
    }

    @Test
    void shouldCoalesceNullNamesAndFormatToString_inPatientInfo() {
        PatientInfo noLast = new PatientInfo(1, "FAKE-First", null);
        PatientInfo withLast = new PatientInfo(2, null, "FAKE-Last");
        PatientInfo sameId = new PatientInfo(1, "FAKE-Other", "FAKE-Other");

        assertThat(noLast.getFirstName()).isEqualTo("FAKE-First");
        assertThat(noLast.getLastName()).isEmpty();
        assertThat(noLast.toString()).isEqualTo("FAKE-First");

        assertThat(withLast.getFirstName()).isEmpty();
        assertThat(withLast.getLastName()).isEqualTo("FAKE-Last");
        assertThat(withLast.toString()).isEqualTo("FAKE-Last, ");

        assertThat(noLast).isEqualTo(sameId);
        assertThat(noLast.hashCode()).isEqualTo(sameId.hashCode());
        assertThat(noLast.compareTo(withLast)).isNegative();

        noLast.addDocCount(3);
        noLast.addLabCount(2);
        noLast.addHrmCount(1);
        assertThat(noLast.getDocCount()).isEqualTo(3);
        assertThat(noLast.getLabCount()).isEqualTo(2);
        assertThat(noLast.getHrmCount()).isEqualTo(1);
    }

    @Test
    void shouldRejectInvalidDateBeforeResolvingDateModeOrQueryingDao() {
        CategoryData data = new CategoryData(
                categoryDao, dateSearchTypeResolver,
                "", "", "", false, true, "999998", "N", "all", "", "2026-02-29");

        assertThatThrownBy(data::populateCountsAndPatients)
                .isInstanceOf(DateTimeParseException.class);
        verifyNoInteractions(dateSearchTypeResolver, categoryDao);
        assertThatThrownBy(data::getTotalDocs).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(data::getCategoryHash).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldSnapshotDateModeOncePerPopulationAndReuseForLazyAbnormalCounts() throws Exception {
        when(dateSearchTypeResolver.resolve())
                .thenReturn(DateSearchType.RECEIVED_CREATED)
                .thenReturn(DateSearchType.SERVICE_OBSERVATION);
        when(categoryDao.count(any(), eq(Operation.LAB_PATIENT), isNull()))
                .thenReturn(new Counts(5, List.of()));
        when(categoryDao.count(any(), eq(Operation.LAB_UNMATCHED), isNull()))
                .thenReturn(new Counts(3, List.of()));
        when(categoryDao.count(any(), eq(Operation.ABNORMAL), isNull()))
                .thenReturn(new Counts(2, List.of()));

        CategoryData data = new CategoryData(
                categoryDao, dateSearchTypeResolver,
                "", "", "", false, true, "999998", "N", "all", "2026-01-01", "2026-01-31");

        // Before population, lazy abnormal/normal return 0 without querying DAO.
        assertThat(data.getAbnormalCount()).isZero();
        assertThat(data.getNormalCount()).isZero();
        verify(categoryDao, never()).count(any(), eq(Operation.ABNORMAL), nullable(String.class));

        data.populateCountsAndPatients();
        verify(dateSearchTypeResolver, times(1)).resolve();
        verify(categoryDao, never()).count(any(), eq(Operation.ABNORMAL), nullable(String.class));
        assertThat(data.getDateSearchType()).isEqualTo("receivedCreated");

        assertThat(data.getAbnormalCount()).isEqualTo(2);
        assertThat(data.getNormalCount()).isEqualTo(6);
        assertThat(data.getAbnormalCount()).isEqualTo(2);

        verify(dateSearchTypeResolver, times(1)).resolve();
        ArgumentCaptor<Filter> filterCaptor = ArgumentCaptor.forClass(Filter.class);
        verify(categoryDao, times(1)).count(filterCaptor.capture(), eq(Operation.ABNORMAL), isNull());
        assertThat(filterCaptor.getValue().dateSearchType()).isEqualTo(DateSearchType.RECEIVED_CREATED);
    }

    @Test
    void shouldRetryLazyAbnormalCountAfterTransientFailureWithoutCachingZero() throws Exception {
        when(categoryDao.count(any(), eq(Operation.LAB_PATIENT), isNull()))
                .thenReturn(new Counts(4, List.of()));
        when(categoryDao.count(any(), eq(Operation.ABNORMAL), isNull()))
                .thenThrow(new SQLException("transient abnormal failure"))
                .thenReturn(new Counts(1, List.of()));

        CategoryData data = new CategoryData(
                categoryDao, dateSearchTypeResolver,
                "", "", "", false, true, "999998", "N", "all", "", "");
        data.populateCountsAndPatients();

        assertThatThrownBy(data::getAbnormalCount).isInstanceOf(IllegalStateException.class);
        assertThat(data.getAbnormalCount()).isEqualTo(1);
        assertThat(data.getNormalCount()).isEqualTo(3);
    }

    @Test
    void shouldWrapSpringJpaAndTransactionFailuresIntoSqlExceptionAndRecoverOnRetry() throws Exception {
        when(categoryDao.count(any(), eq(Operation.DOCUMENT_PATIENT), isNull()))
                .thenThrow(new DataAccessResourceFailureException("spring fail"))
                .thenThrow(new PersistenceException("jpa fail"))
                .thenThrow(new CannotCreateTransactionException("tx fail"))
                .thenReturn(new Counts(2, List.of(new PatientCount(7, "FAKE-Pat", "FAKE-One", 0, 2, 0))));

        CategoryData data = new CategoryData(
                categoryDao, dateSearchTypeResolver,
                "", "", "", true, false, "-1", "N", "all", "", "");

        for (int attempt = 0; attempt < 3; attempt++) {
            assertThatThrownBy(data::populateCountsAndPatients).isInstanceOf(SQLException.class);
            assertThatThrownBy(data::getTotalDocs).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getTotalLabs).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getTotalNumDocs).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getUnmatchedDocs).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getUnmatchedLabs).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getMatchedHRMCount).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getUnmatchedHRMCount).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getAbnormalCount).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getNormalCount).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getPatients).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getPatientList).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(data::getCategoryHash).isInstanceOf(IllegalStateException.class);
        }

        // Subsequent clean population recovers from fail-closed state.
        data.populateCountsAndPatients();
        assertThat(data.getTotalDocs()).isEqualTo(2);
        assertThat(data.getTotalNumDocs()).isEqualTo(2);
        assertThat(data.getPatientList()).extracting(PatientInfo::getId).containsExactly(7);
        assertThat(data.getCategoryHash()).isNotNull();
        // patientSearch == true must skip unmatched queries.
        verify(categoryDao, never()).count(any(), eq(Operation.DOCUMENT_UNMATCHED), nullable(String.class));
        verify(categoryDao, never()).count(any(), eq(Operation.LAB_UNMATCHED), nullable(String.class));
        verify(categoryDao, never()).count(any(), eq(Operation.HRM_UNMATCHED), nullable(String.class));
    }

    @Test
    void shouldDelegateAllSingleCategoryQueriesAndHonorVisibilityFilters() throws Exception {
        when(categoryDao.count(any(), eq(Operation.LAB_UNMATCHED), isNull(), any())).thenReturn(new Counts(1, List.of()));
        when(categoryDao.count(any(), eq(Operation.ABNORMAL), isNull(), any())).thenReturn(new Counts(2, List.of()));
        when(categoryDao.count(any(), eq(Operation.NORMAL), isNull(), any())).thenReturn(new Counts(3, List.of()));
        when(categoryDao.count(any(), eq(Operation.DOCUMENT_UNMATCHED), isNull(), any())).thenReturn(new Counts(4, List.of()));
        when(categoryDao.count(any(), eq(Operation.LAB_PATIENT), isNull(), any()))
                .thenReturn(new Counts(5, List.of(new PatientCount(20, "FAKE-Lab", "FAKE-Pat", 5, 0, 0))));
        when(categoryDao.count(any(), eq(Operation.LAB_DEMOGRAPHIC), eq("42")))
                .thenReturn(new Counts(6, List.of(new PatientCount(42, "FAKE-Demo", "FAKE-Pat", 6, 0, 0))));
        when(categoryDao.count(any(), eq(Operation.DOCUMENT_PATIENT), isNull(), any()))
                .thenReturn(new Counts(7, List.of(new PatientCount(20, "FAKE-Lab", "FAKE-Pat", 0, 7, 0))));
        when(categoryDao.count(any(), eq(Operation.HRM_PATIENT), isNull()))
                .thenReturn(new Counts(9, List.of(
                        new PatientCount(10, "FAKE-Open", "FAKE-Pat", 0, 4, 4),
                        new PatientCount(11, "FAKE-Locked", "FAKE-Pat", 0, 5, 5))));
        when(categoryDao.count(any(), eq(Operation.HRM_UNMATCHED), isNull())).thenReturn(new Counts(8, List.of()));

        InboxPatientFilter filter = CategoryData.visibilityFor(mock(SecurityInfoManager.class), mock(LoggedInInfo.class));
        CategoryData data = new CategoryData(
                categoryDao, dateSearchTypeResolver,
                "", "", "", false, true, "999998", "N", "all", "", "");
        data.setPatientFilter(filter);
        data.setHrmPatientReadable(id -> id != 11);

        assertThat(data.getLabCountForUnmatched()).isEqualTo(1);
        assertThat(data.getAbnormalCount(true)).isEqualTo(2);
        assertThat(data.getAbnormalCount(false)).isEqualTo(3);
        assertThat(data.getDocumentCountForUnmatched()).isEqualTo(4);
        assertThat(data.getLabCountForPatientSearch()).isEqualTo(5);
        assertThat(data.getLabCountForDemographic("42")).isEqualTo(6);
        assertThat(data.getDocumentCountForPatientSearch()).isEqualTo(7);
        assertThat(data.getHRMDocumentCountForPatient()).isEqualTo(4);
        assertThat(data.getHRMDocumentCountForUnmatched()).isEqualTo(8);

        assertThat(data.getPatients()).containsKeys(10, 20, 42).doesNotContainKey(11);
        assertThat(data.getPatients().get(20).getLabCount()).isEqualTo(5);
        assertThat(data.getPatients().get(20).getDocCount()).isEqualTo(7);
        assertThat(data.getPatients().get(42).getLabCount()).isEqualTo(6);
        assertThat(data.getPatients().get(10).getHrmCount()).isEqualTo(4);
        assertThat(data.getPatients().get(10).getDocCount()).isEqualTo(4);
    }
}
