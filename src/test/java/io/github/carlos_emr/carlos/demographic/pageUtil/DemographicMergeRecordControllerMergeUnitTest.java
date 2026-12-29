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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockServletContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * A crafted merge POST must not be able to create a merge cycle (issue #3880): the action rejects the whole
 * request, before any row is written, when a selected record or the target is already merged into another.
 *
 * @since 2026-10-19
 */
@Tag("unit")
@Tag("demographic")
class DemographicMergeRecordControllerMergeUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicMergedDao dao = mock(DemographicMergedDao.class);
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final SecObjPrivilegeDao privilegeDao = mock(SecObjPrivilegeDao.class);
    private final RecycleBinDao recycleBinDao = mock(RecycleBinDao.class);
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private final Map<Integer, DemographicMerged> mergeRows = new HashMap<>();
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();

    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;

        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
        @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }

    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, security);
        registerMock(DemographicMergedDao.class, dao);
        registerMock(SecObjPrivilegeDao.class, privilegeDao);
        registerMock(RecycleBinDao.class, recycleBinDao);
        for (int id : List.of(10, 11, 12)) {
            when(security.hasPrivilege(info, "_demographic", "w", Integer.toString(id))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(info, id)).thenReturn(true);
            when(demographicDao.lockForMerge(id)).thenAnswer(invocation -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                return true;
            });
        }
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(info, "_demographic", "w", null)).thenReturn(true);
        request.setMethod("POST");
        request.setParameter("mergeAction", "merge");
        when(dao.findCurrentByDemographicNo(anyInt())).thenAnswer(invocation -> {
            DemographicMerged row = mergeRows.get(invocation.<Integer>getArgument(0));
            return row == null ? List.of() : List.of(row);
        });
        doAnswer(invocation -> {
            DemographicMerged row = invocation.getArgument(0);
            mergeRows.put(row.getDemographicNo(), row);
            return null;
        }).when(dao).persist(any());
    }

    private void alreadyMerged(int source, int head) {
        DemographicMerged row = new DemographicMerged();
        row.setId(source);
        row.setDemographicNo(source);
        row.setMergedTo(head);
        mergeRows.put(source, row);
    }

    private String merge(String head, String... records) throws Exception {
        request.setParameter("head", head);
        request.setParameter("records", records);
        return execute();
    }

    private String execute() throws Exception {
        try (var loggedIn = org.mockito.Mockito.mockStatic(LoggedInInfo.class)) {
            loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            return PageRequests.answer(new DemographicMergeRecordController(security, demographicDao, transactions), "execute", security, request, response);
        }
    }

    @ParameterizedTest
    @CsvSource({"GET,merge", "HEAD,merge", "GET,unmerge", "HEAD,unmerge"})
    void shouldRejectNonPostRequests_beforeStartingAMutation(String method, String action) throws Exception {
        request.setMethod(method);
        request.setParameter("mergeAction", action);
        request.setParameter("head", "10");
        if ("unmerge".equals(action)) {
            alreadyMerged(11, 10);
            request.setParameter("records", "11");
        } else {
            request.setParameter("records", "10", "11");
        }

        assertThat(execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, demographicDao, dao, privilegeDao, recycleBinDao);
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isZero();
    }

    @ParameterizedTest
    @CsvSource({"merge,failure", "unmerge,failureUnMerge"})
    void shouldReturnTheOperationFailure_whenTheSelectionIsMissing(String action, String outcome) throws Exception {
        request.setParameter("mergeAction", action);

        assertThat(execute()).isEqualTo(outcome);
        verifyNoInteractions(demographicDao, dao, privilegeDao, recycleBinDao);
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isZero();
    }

    @Test
    void shouldReturnTheMergeFailure_whenTheOperationIsUnknown() throws Exception {
        request.setParameter("mergeAction", "unknown");
        request.setParameter("caisiSearch", "no");

        assertThat(merge("10", "10", "11")).isEqualTo("failure");
        assertThat(request.getAttribute("mergeoutcome")).isEqualTo("failure");
        verifyNoInteractions(demographicDao, dao, privilegeDao, recycleBinDao);
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isZero();
    }

    @Test
    void shouldMerge_whenAllRecordsAreHeads() throws Exception {
        assertThat(merge("10", "10", "11", "12")).isEqualTo("success");

        verify(dao, times(2)).persist(any());
        assertThat(transactions.commits).isEqualTo(1);
        assertThat(transactions.rollbacks).isZero();
    }

    @Test
    void shouldRejectAMultiSourceMergeBeforeWritingIfOneSourceHasChildren() throws Exception {
        var existing = new DemographicMerged();
        existing.setDemographicNo(13);
        existing.setMergedTo(12);
        when(dao.findCurrentByMergedTo(12)).thenReturn(List.of(existing));
        assertThat(merge("10", "10", "11", "12")).isNotEqualTo("success");
        verify(dao, never()).persist(any());
        verify(privilegeDao, never()).persist(any());
    }

    @Test
    void shouldBuildFreshInjectedActions_forEveryRequest() {
        try (var root = new AnnotationConfigApplicationContext()) {
            root.registerBean(SecurityInfoManager.class, () -> security);
            root.registerBean(DemographicDao.class, () -> demographicDao);
            root.registerBean(PlatformTransactionManager.class, () -> transactions);
            root.refresh();
            try (var pages = PageServletFixture.createContext(new MockServletContext(), root,
                    List.of(DemographicMergeRecordController.class))) {
                Object first = pages.getBean(DemographicMergeRecordController.class);

                assertThat(first).hasNoNullFieldsOrPropertiesExcept("messages")
                        .isNotSameAs(pages.getBean(DemographicMergeRecordController.class));
            }
        }
    }

    @Test
    void shouldRejectWithoutStartingATransaction_whenWritePrivilegeIsMissing() {
        when(security.hasPrivilege(info, "_demographic", "w", null)).thenReturn(false);

        assertThatThrownBy(() -> merge("10", "10", "11")).isInstanceOf(SecurityException.class);

        verifyNoInteractions(demographicDao, dao, privilegeDao, recycleBinDao);
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isZero();
    }

    @Test
    void shouldLockTheWholeSelection_beforeReadingMergeState() throws Exception {
        assertThat(merge("10", "12", "10", "11")).isEqualTo("success");

        var order = inOrder(demographicDao, dao);
        order.verify(demographicDao).lockForMerge(10);
        order.verify(demographicDao).lockForMerge(11);
        order.verify(demographicDao).lockForMerge(12);
        order.verify(dao).findCurrentByDemographicNo(12);
    }

    @Test
    void shouldLockUnmergeParentsAndSourcesInOrder_beforeRecheckingActiveLinks() throws Exception {
        request.setParameter("mergeAction", "unmerge");
        request.setParameter("records", "12", "11");
        alreadyMerged(12, 10);
        alreadyMerged(11, 10);

        assertThat(execute()).isEqualTo("successUnMerge");

        var order = inOrder(demographicDao, dao);
        order.verify(dao).findCurrentByDemographicNo(12);
        order.verify(dao).findCurrentByDemographicNo(11);
        order.verify(demographicDao).lockForMerge(10);
        order.verify(demographicDao).lockForMerge(11);
        order.verify(demographicDao).lockForMerge(12);
        order.verify(dao).findCurrentByDemographicNo(12);
    }

    @Test
    void shouldRefuseUnmergeBeforeLocking_whenTheStoredParentIdIsInvalid() throws Exception {
        request.setParameter("mergeAction", "unmerge");
        request.setParameter("records", "11");
        alreadyMerged(11, 0);

        assertThat(execute()).isEqualTo("failureUnMerge");
        verifyNoInteractions(demographicDao, privilegeDao, recycleBinDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseUnmergeWithoutWrites_whenTheStoredParentCannotBeLocked() throws Exception {
        request.setParameter("mergeAction", "unmerge");
        request.setParameter("records", "11");
        alreadyMerged(11, 10);
        doReturn(false).when(demographicDao).lockForMerge(10);

        assertThat(execute()).isEqualTo("failureUnMerge");
        verify(dao, times(1)).findCurrentByDemographicNo(11);
        verifyNoInteractions(privilegeDao, recycleBinDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseUnmergeWithoutWrites_whenTheLinkChangesBeforeThePatientsAreLocked() throws Exception {
        request.setParameter("mergeAction", "unmerge");
        request.setParameter("records", "11");
        alreadyMerged(11, 10);
        when(dao.findCurrentByDemographicNo(11)).thenReturn(List.of(mergeRows.get(11)), List.of());

        assertThat(execute()).isEqualTo("failureUnMerge");
        verify(dao, times(2)).findCurrentByDemographicNo(11);
        verifyNoInteractions(privilegeDao, recycleBinDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseWholeWebMerge_whenASelectedChartIsRestricted() {
        when(security.isAllowedAccessToPatientRecord(info, 12)).thenReturn(false);
        assertThatThrownBy(() -> merge("10", "10", "11", "12"))
                .isInstanceOf(SecurityException.class);
        verify(dao, never()).persist(any());
        verifyNoInteractions(privilegeDao, recycleBinDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRejectBeforeLockingPatients_whenAMergeIdIsNonPositive() throws Exception {
        assertThat(merge("10", "10", "0")).isEqualTo("failure");
        verifyNoInteractions(demographicDao, dao, privilegeDao, recycleBinDao);
    }

    @Test
    void shouldRollBackTheBatch_whenALaterMergeWriteFails() {
        int[] writes = {0};
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            if (++writes[0] == 2) {
                throw new DataIntegrityViolationException("Synthetic second-write failure");
            }
            return null;
        }).when(dao).persist(any());

        assertThatThrownBy(() -> merge("10", "10", "11", "12"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(writes[0]).isEqualTo(2);
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }

    @Test
    void shouldRollBackTheBatch_whenItsAuditWriteFails() {
        logActionMock.when(() -> LogAction.addLogStrict(any(LoggedInInfo.class), anyString(), anyString(),
                anyString(), anyString(), anyString()))
                .thenThrow(new DataIntegrityViolationException("Synthetic audit failure"));

        assertThatThrownBy(() -> merge("10", "10", "11"))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(dao).persist(any());
        verify(privilegeDao).persist(any());
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }

    @ParameterizedTest
    @CsvSource({"10, 99, 11", "10, 11, 99", "99, 10, 11"})
    void shouldRejectWithoutWrites_whenAnySelectedPatientDoesNotExist(String head, String first, String last) throws Exception {
        assertThat(merge(head, head, first, last)).isEqualTo("failure");
        assertThat(request.getAttribute("mergeoutcome")).isEqualTo("failure");

        verify(dao, never()).persist(any());
        verifyNoInteractions(privilegeDao, recycleBinDao);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"10, 0", "10, -1", "0, 11", "-1, 11"})
    void shouldRejectWithoutWrites_whenAnySelectedIdIsNotPositive(String head, String source) throws Exception {
        assertThat(merge(head, head, source)).isEqualTo("failure");

        verify(dao, never()).persist(any());
        verifyNoInteractions(privilegeDao, recycleBinDao);
    }

    @Test
    void shouldReturnStandardFailureOutcome_whenRetiredCaisiSearchParamIsSentForMissingPatient() throws Exception {
        request.setParameter("caisiSearch", "yes");

        assertThat(merge("10", "10", "11", "99")).isEqualTo("failure");
        assertThat(request.getAttribute("mergeoutcome")).isEqualTo("failure");

        verify(dao, never()).persist(any());
        verifyNoInteractions(privilegeDao, recycleBinDao);
    }

    @Test
    void shouldRejectMerge_whenASelectedRecordIsAlreadyMerged() throws Exception {
        alreadyMerged(11, 20);

        assertThat(merge("10", "10", "11")).isEqualTo("failure");

        verify(dao, never()).persist(any());
    }

    @Test
    void shouldRejectMerge_whenTheTargetIsAlreadyMergedIntoAnotherRecord() throws Exception {
        alreadyMerged(10, 20);

        assertThat(merge("10", "10", "11")).isEqualTo("failure");

        verify(dao, never()).persist(any());
    }

    @Test
    void shouldRejectWholeRequest_whenALaterRecordIsAlreadyMerged() throws Exception {
        alreadyMerged(12, 20);

        assertThat(merge("10", "10", "11", "12")).isEqualTo("failure");

        verify(dao, never()).persist(any());
    }

    @Test
    void shouldReturnStandardFailureOutcome_whenRetiredCaisiSearchParamIsSentForRejectedMerge() throws Exception {
        alreadyMerged(11, 20);
        request.setParameter("caisiSearch", "yes");

        assertThat(merge("10", "10", "11")).isEqualTo("failure");
        assertThat(request.getAttribute("mergeoutcome")).isEqualTo("failure");

        verify(dao, never()).persist(any());
    }

    @Test
    void shouldRejectMerge_whenAnIdIsNotNumeric() throws Exception {
        assertThat(merge("10", "10", "not-a-number")).isEqualTo("failure");

        verify(dao, never()).persist(any());
    }

    @Test
    void shouldCreateOneRow_whenARecordIsSubmittedTwice() throws Exception {
        assertThat(merge("10", "10", "11", "11")).isEqualTo("success");

        verify(dao, times(1)).persist(any());
    }

    @ParameterizedTest
    @CsvSource({"10, 10, 010", "10, 10, +10", "010, 10, +10", "+10, 010, 10"})
    void shouldMergeOnce_whenTheTargetHasEquivalentIdSpellings(String head, String selectedHead, String alias) throws Exception {
        assertThat(merge(head, selectedHead, "11", alias)).isEqualTo("success");
        assertThat(request.getAttribute("mergeoutcome")).isEqualTo("success");

        ArgumentCaptor<DemographicMerged> row = ArgumentCaptor.forClass(DemographicMerged.class);
        verify(dao).persist(row.capture());
        assertThat(row.getValue().getDemographicNo()).isEqualTo(11);
        assertThat(row.getValue().getMergedTo()).isEqualTo(10);
    }

    @ParameterizedTest
    @CsvSource({"11, 011", "11, +11", "011, +11"})
    void shouldMergeOnce_whenASourceHasEquivalentIdSpellings(String source, String alias) throws Exception {
        assertThat(merge("10", "10", source, alias)).isEqualTo("success");
        assertThat(request.getAttribute("mergeoutcome")).isEqualTo("success");

        ArgumentCaptor<DemographicMerged> row = ArgumentCaptor.forClass(DemographicMerged.class);
        verify(dao).persist(row.capture());
        assertThat(row.getValue().getDemographicNo()).isEqualTo(11);
        assertThat(row.getValue().getMergedTo()).isEqualTo(10);
    }

    @ParameterizedTest
    @CsvSource({"10, not-a-number", "10, 2147483648", "not-a-number, 12", "2147483648, 12"})
    void shouldRejectWithoutWrites_whenAnyIdCannotBeParsed(String head, String lastRecord) throws Exception {
        assertThat(merge(head, head, "11", lastRecord)).isEqualTo("failure");
        assertThat(request.getAttribute("mergeoutcome")).isEqualTo("failure");

        verify(dao, never()).persist(any());
    }

    @Test
    void shouldRejectWithoutWrites_whenOnlyAliasesOfTheTargetAreSelected() throws Exception {
        assertThat(merge("10", "10", "010")).isEqualTo("failure");
        assertThat(request.getAttribute("mergeoutcome")).isEqualTo("failure");

        verify(dao, never()).persist(any());
    }

    @Test
    void shouldRejectWithoutWrites_whenTheTargetIsOutsideTheSelection() throws Exception {
        assertThat(merge("10", "11", "12")).isEqualTo("failure");
        verifyNoInteractions(demographicDao, dao, privilegeDao, recycleBinDao);
    }
}
