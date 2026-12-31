/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */
package io.github.carlos_emr.carlos.log;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class LogActionUnitTest {

    @AfterEach
    void tearDown() {
        LogAction.setOscarLogDaoForTesting(null);
        LogAction.resetExecutorServiceForTesting();
        Thread.interrupted();
    }

    @Test
    void shouldBoundRetries_whenTheAuditTransactionCannotStart() {
        var dao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(dao);
        var entries = List.of(new OscarLog(), new OscarLog());
        doThrow(new org.springframework.transaction.CannotCreateTransactionException("Pool timeout",
                new IllegalStateException(NOTE_TEXT_WITH_PHI)))
                .when(dao).persistBatch(entries);
        try (LogCapture capture = LogCapture.forLogger(LogAction.class)) {
            LogAction.addLogsSynchronous(entries);
            assertThatNothingEchoesThePhi(capture);
            assertThat(capture.events()).noneMatch(event -> event.getThrown() != null);
            assertThat(capture.events()).anyMatch(event -> event.getMessage().getFormattedMessage()
                    .contains("CannotCreateTransactionException"));
        }
        verify(dao, org.mockito.Mockito.times(2)).persistBatch(entries);
        org.mockito.Mockito.verifyNoMoreInteractions(dao);
    }

    @Test
    void shouldBoundAuditBatchesInResultOrder_whenSearchReturnsMoreThanOneBatch() {
        var dao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(dao);
        var data = java.util.stream.IntStream.rangeClosed(1, 501).mapToObj(id -> "id=" + id).toList();
        LogAction.addLogsSynchronous(mock(LoggedInInfo.class), "Synthetic search", data);

        var ordered = org.mockito.Mockito.inOrder(dao);
        org.mockito.ArgumentCaptor<List<OscarLog>> batch = org.mockito.ArgumentCaptor.captor();
        ordered.verify(dao).persistBatch(batch.capture());
        assertThat(batch.getValue()).extracting(OscarLog::getData).containsExactlyElementsOf(data.subList(0, 500));
        ordered.verify(dao).persist(argThat((OscarLog entry) -> "id=501".equals(entry.getData())
                && "Synthetic search".equals(entry.getAction())));
        ordered.verifyNoMoreInteractions();
    }

    @Test
    @Tag("create")
    void shouldPersistSynchronously_whenExecutorRejectsAuditTask() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        LogAction.setExecutorServiceForTesting(new RejectingExecutorService());

        LogAction.addLog("999998", "view", "document", "123", "127.0.0.1", null, "data");

        verify(oscarLogDao).persist(argThat((OscarLog log) ->
                "999998".equals(log.getProviderNo())
                        && "view".equals(log.getAction())
                        && "document".equals(log.getContent())
                        && "123".equals(log.getContentId())));
    }

    private static final String NOTE_TEXT_WITH_PHI = "Jane Roe reports chest pain\nIssues\nHypertension\n";

    /**
     * The unparsable value must reach neither a message nor an attached exception (a
     * {@code NumberFormatException} message is the input itself); the rejected-executor warning of the
     * synchronous test path is unrelated and carries no input.
     */
    private static void assertThatNothingEchoesThePhi(LogCapture capture) {
        assertThat(capture.events()).anyMatch(event -> event.getLevel() == Level.ERROR);
        assertThat(capture.events()).noneMatch(event -> event.getLevel() == Level.ERROR && event.getThrown() != null);
        assertThat(capture.events()).noneMatch(event -> event.getMessage().getFormattedMessage().contains("Jane Roe")
                || event.getMessage().getFormattedMessage().contains("chest pain")
                || (event.getThrown() != null && String.valueOf(event.getThrown().getMessage()).contains("chest pain")));
    }

    @Test
    @Tag("create")
    void shouldSaveRowWithoutPatientAndNotLogInput_whenDemographicNoIsNotNumeric() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        LogAction.setExecutorServiceForTesting(new RejectingExecutorService());

        try (LogCapture capture = LogCapture.forLogger(LogAction.class)) {
            LogAction.addLog("999998", "read", "note", "501", "127.0.0.1", NOTE_TEXT_WITH_PHI);

            verify(oscarLogDao).persist(argThat((OscarLog log) ->
                    log.getDemographicId() == null && "501".equals(log.getContentId())));
            assertThatNothingEchoesThePhi(capture);
        }
    }

    @Test
    @Tag("create")
    void shouldSaveRowWithoutPatientAndNotLogInput_whenLoggedInInfoDemographicNoIsNotNumeric() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        LogAction.setExecutorServiceForTesting(new RejectingExecutorService());
        LoggedInInfo info = mock(LoggedInInfo.class);

        try (LogCapture capture = LogCapture.forLogger(LogAction.class)) {
            LogAction.addLog(info, "read", "note", "501", NOTE_TEXT_WITH_PHI, "data");

            verify(oscarLogDao).persist(argThat((OscarLog log) ->
                    log.getDemographicId() == null && "data".equals(log.getData())));
            assertThatNothingEchoesThePhi(capture);
        }
    }

    @Test
    @Tag("create")
    void shouldRecordPatientAndData_whenDemographicNoIsNumericWithWhitespace() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        LogAction.setExecutorServiceForTesting(new RejectingExecutorService());

        try (LogCapture capture = LogCapture.forLogger(LogAction.class)) {
            LogAction.addLog("999998", "read", "note", "501", "127.0.0.1", " 101 ", "note body");

            verify(oscarLogDao).persist(argThat((OscarLog log) ->
                    Integer.valueOf(101).equals(log.getDemographicId()) && "note body".equals(log.getData())));
            assertThat(capture.events()).noneMatch(event -> event.getLevel() == Level.ERROR);
        }
    }

    @Test
    @Tag("create")
    void shouldLeavePatientUnset_whenDemographicNoIsBlank() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        LogAction.setExecutorServiceForTesting(new RejectingExecutorService());

        try (LogCapture capture = LogCapture.forLogger(LogAction.class)) {
            LogAction.addLog("999998", "read", "note", "501", "127.0.0.1", "  ", "data");

            verify(oscarLogDao).persist(argThat((OscarLog log) -> log.getDemographicId() == null));
            assertThat(capture.events()).noneMatch(event -> event.getLevel() == Level.ERROR);
        }
    }

    @Test
    @Tag("create")
    void shouldPropagatePersistenceFailure_fromStrictAudit() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        RuntimeException failure = new IllegalStateException("synthetic persistence failure");
        doThrow(failure).when(oscarLogDao).persist(any());
        LogAction.setOscarLogDaoForTesting(oscarLogDao);

        assertThatThrownBy(() -> LogAction.addLogStrict(loggedInInfo(), "read", "LabEmbeddedDocument", "456",
                "123", "segment=1,group=0,disposition=inline")).isSameAs(failure);

        verify(oscarLogDao).persist(argThat((OscarLog log) ->
                "999998".equals(log.getProviderNo())
                        && "read".equals(log.getAction())
                        && "LabEmbeddedDocument".equals(log.getContent())
                        && "456".equals(log.getContentId())
                        && Integer.valueOf(123).equals(log.getDemographicId())
                        && "segment=1,group=0,disposition=inline".equals(log.getData())));
    }

    @Test
    @Tag("create")
    void shouldRefuseWithAReasonAndWriteNothing_whenThereIsNoSignedInUser() {
        // A caller that asks the session for its user after the session ended passes null. The
        // entry would name nobody, so it is refused with a reason rather than on a field read.
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        LogAction.setExecutorServiceForTesting(new RejectingExecutorService());
        LoggedInInfo nobody = null;

        List<org.assertj.core.api.ThrowableAssert.ThrowingCallable> audits = List.of(
                () -> LogAction.addLogStrict(nobody, "read", "note", "501", "42", null),
                () -> LogAction.addLog(nobody, "read", "note", "501", "42", null),
                () -> LogAction.addLogSynchronous(nobody, "read", "note", "501", "42", null),
                () -> LogAction.addLogSynchronousInNewTransaction(nobody, "read", "note", "501", "42", null));
        for (org.assertj.core.api.ThrowableAssert.ThrowingCallable audit : audits) {
            assertThatThrownBy(audit).isInstanceOf(IllegalStateException.class)
                    .hasMessage("An audit entry needs the signed-in user it is recorded for");
        }

        verify(oscarLogDao, never()).persist(any());
        verify(oscarLogDao, never()).persistInNewTransaction(any());
    }

    @Test
    @Tag("create")
    void shouldSwallowPersistenceFailure_fromBestEffortAuditFallback() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        doThrow(new IllegalStateException(NOTE_TEXT_WITH_PHI)).when(oscarLogDao).persist(any());
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        // Saturated executor: the best-effort addLog falls back to a synchronous persist.
        LogAction.setExecutorServiceForTesting(new RejectingExecutorService());

        assertThatCode(() -> LogAction.addLog(loggedInInfo(), "read", "LabEmbeddedDocument", "456", "123", "data"))
                .doesNotThrowAnyException();

        verify(oscarLogDao).persist(any());
    }

    @Test
    @Tag("create")
    void shouldNotLogAuditedData_whenPersistenceFails() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        doThrow(new IllegalStateException("synthetic persistence failure")).when(oscarLogDao).persist(any());
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        LogAction.setExecutorServiceForTesting(new RejectingExecutorService());

        try (LogCapture capture = LogCapture.forLogger(LogAction.class)) {
            LogAction.addLog("999998", "read", "Jane Roe 4034-chart", "chest-pain-501", "127.0.0.1", "754100101", NOTE_TEXT_WITH_PHI);

            assertThatNothingEchoesThePhi(capture);
            assertThat(capture.events()).anyMatch(event -> event.getMessage().getFormattedMessage().contains("action=read"));
            assertThat(capture.events()).noneMatch(event -> event.getMessage().getFormattedMessage().contains("chest-pain-501")
                    || event.getMessage().getFormattedMessage().contains("754100101"));
        }
    }

    @Test
    @Tag("create")
    void shouldWriteInItsOwnTransaction_whenCallerTransactionIsReadOnly() {
        // #6995: a read-only transaction cannot hold the row. MariaDB refuses the insert, and the
        // refusal marks the caller's transaction rollback-only even though it is swallowed.
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        OscarLog entry = new OscarLog();
        entry.setAction("DemographicManager.getHealthCareTeam");

        org.springframework.transaction.support.TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        try {
            LogAction.addLogSynchronous(entry);
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        }

        verify(oscarLogDao).persistInNewTransaction(entry);
        verify(oscarLogDao, never()).persist(any());
    }

    @Test
    @Tag("create")
    void shouldJoinCallerTransaction_whenCallerTransactionIsNotReadOnly() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        OscarLog entry = new OscarLog();
        entry.setAction("update");

        LogAction.addLogSynchronous(entry);

        // A writing caller keeps the old contract: the row commits and rolls back with its work.
        verify(oscarLogDao).persist(entry);
        verify(oscarLogDao, never()).persistInNewTransaction(any());
    }

    @Test
    @Tag("create")
    void shouldSwallowPersistenceFailure_whenCallerTransactionIsReadOnly() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        doThrow(new IllegalStateException("synthetic persistence failure")).when(oscarLogDao)
                .persistInNewTransaction(any());
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        OscarLog entry = new OscarLog();
        entry.setAction("read");
        entry.setData(NOTE_TEXT_WITH_PHI);

        org.springframework.transaction.support.TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        try (LogCapture capture = LogCapture.forLogger(LogAction.class)) {
            assertThatCode(() -> LogAction.addLogSynchronous(entry)).doesNotThrowAnyException();

            assertThat(capture.events()).noneMatch(
                    event -> event.getMessage().getFormattedMessage().contains("chest pain"));
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        }
    }

    @Test
    @Tag("create")
    void shouldUseDaoOwnTransaction_forIndependentAudit() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        OscarLog entry = new OscarLog();
        entry.setAction("REST WS: FAILURE: synthetic");

        LogAction.addLogSynchronousInNewTransaction(entry);

        // Not persist(), which would join a transaction the caller has open.
        verify(oscarLogDao).persistInNewTransaction(entry);
        verify(oscarLogDao, never()).persist(any());
    }

    @Test
    @Tag("create")
    void shouldKeepReadAuditsIndependentAndJoinWrites_whenRecordingMobileActivity() {
        OscarLogDao dao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(dao);
        LoggedInInfo actor = loggedInInfo();

        LogAction.addLogSynchronousInNewTransaction(actor, "read", "synthetic");
        LogAction.addLogStrictInNewTransaction(actor, "Mobile.profile", "authorized", "grant", null, null);
        LogAction.addLogStrict("999998", "Mobile.revoke", "device", "assignment", null, null, null);

        verify(dao).persistInNewTransaction(argThat((OscarLog row) ->
                "read".equals(row.getAction()) && "synthetic".equals(row.getData())));
        verify(dao).persistInNewTransaction(argThat((OscarLog row) ->
                "Mobile.profile".equals(row.getAction()) && "grant".equals(row.getContentId())
                        && "999998".equals(row.getProviderNo())));
        verify(dao).persist(argThat((OscarLog row) ->
                "Mobile.revoke".equals(row.getAction()) && "assignment".equals(row.getContentId())));
    }

    @Test
    @Tag("create")
    void shouldPersistCompleteRowInTheCallingThread_fromSynchronousLoggedInInfoAudit() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        java.util.concurrent.ExecutorService executor = mock(java.util.concurrent.ExecutorService.class);
        LogAction.setExecutorServiceForTesting(executor);

        LogAction.addLogSynchronous(loggedInInfo(), "delete", "appointment", "77", "42", null);

        // Handed to the DAO by the caller's own thread, never queued.
        org.mockito.Mockito.verifyNoInteractions(executor);
        verify(oscarLogDao).persist(argThat((OscarLog log) ->
                "999998".equals(log.getProviderNo())
                        && "delete".equals(log.getAction())
                        && "appointment".equals(log.getContent())
                        && "77".equals(log.getContentId())
                        && "127.0.0.1".equals(log.getIp())
                        && Integer.valueOf(42).equals(log.getDemographicId())
                        && log.getData() == null));
    }

    @Test
    @Tag("create")
    void shouldSwallowPersistenceFailureAndNotLogAuditedData_fromIndependentAudit() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        doThrow(new IllegalStateException(NOTE_TEXT_WITH_PHI)).when(oscarLogDao)
                .persistInNewTransaction(any());
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        OscarLog entry = new OscarLog();
        entry.setAction("read");
        entry.setContent("Jane Roe 4034-chart");
        entry.setData(NOTE_TEXT_WITH_PHI);

        try (LogCapture capture = LogCapture.forLogger(LogAction.class)) {
            assertThatCode(() -> LogAction.addLogSynchronousInNewTransaction(entry)).doesNotThrowAnyException();

            assertThatNothingEchoesThePhi(capture);
            assertThat(capture.events()).anyMatch(event -> event.getMessage().getFormattedMessage().contains("action=read"));
        }
    }

    @Test
    @Tag("create")
    void shouldPersistCompleteRowInItsOwnTransaction_fromIndependentLoggedInInfoAudit() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        java.util.concurrent.ExecutorService executor = mock(java.util.concurrent.ExecutorService.class);
        LogAction.setExecutorServiceForTesting(executor);
        LoggedInInfo info = loggedInInfo();
        io.github.carlos_emr.carlos.commn.model.Security security = mock(io.github.carlos_emr.carlos.commn.model.Security.class);
        when(security.getSecurityNo()).thenReturn(7);
        when(info.getLoggedInSecurity()).thenReturn(security);

        LogAction.addLogSynchronousInNewTransaction(info, "read", "query_by_example", null, null, "outcome=success");

        // Written by the caller's own thread, in a transaction of its own: never queued, never joined.
        org.mockito.Mockito.verifyNoInteractions(executor);
        verify(oscarLogDao, never()).persist(any());
        verify(oscarLogDao).persistInNewTransaction(argThat((OscarLog log) ->
                "999998".equals(log.getProviderNo())
                        && Integer.valueOf(7).equals(log.getSecurityId())
                        && "127.0.0.1".equals(log.getIp())
                        && "read".equals(log.getAction())
                        && "query_by_example".equals(log.getContent())
                        && log.getContentId() == null
                        && log.getDemographicId() == null
                        && "outcome=success".equals(log.getData())));
    }

    @Test
    @Tag("create")
    void shouldSwallowPersistenceFailure_fromIndependentLoggedInInfoAudit() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        doThrow(new IllegalStateException("synthetic persistence failure")).when(oscarLogDao)
                .persistInNewTransaction(any());
        LogAction.setOscarLogDaoForTesting(oscarLogDao);

        assertThatCode(() -> LogAction.addLogSynchronousInNewTransaction(loggedInInfo(), "read", "query_by_example",
                null, null, "outcome=failed")).doesNotThrowAnyException();
    }

    @Test
    @Tag("create")
    void shouldSwallowPersistenceFailure_fromSynchronousLoggedInInfoAudit() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        doThrow(new IllegalStateException("synthetic persistence failure")).when(oscarLogDao).persist(any());
        LogAction.setOscarLogDaoForTesting(oscarLogDao);

        assertThatCode(() -> LogAction.addLogSynchronous(loggedInInfo(), "delete", "appointment", "77", "42", null))
                .doesNotThrowAnyException();
    }

    private static LoggedInInfo loggedInInfo() {
        LoggedInInfo info = mock(LoggedInInfo.class);
        Provider provider = mock(Provider.class);
        when(info.getLoggedInProvider()).thenReturn(provider);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(info.getIp()).thenReturn("127.0.0.1");
        return info;
    }

    @Test
    @Tag("delete")
    void shouldShutdownExecutor_whenAlreadyTerminated() {
        ControllableExecutorService executor = new ControllableExecutorService(true, List.of());
        LogAction.setExecutorServiceForTesting(executor);

        LogAction.shutdownExecutorService();

        org.assertj.core.api.Assertions.assertThat(executor.shutdownCalled).isTrue();
        org.assertj.core.api.Assertions.assertThat(executor.shutdownNowCalled).isFalse();
    }

    @Test
    @Tag("delete")
    void shouldCallShutdownNow_whenAwaitTerminationTimesOut() {
        Runnable droppedTask = () -> { };
        ControllableExecutorService executor = new ControllableExecutorService(false, List.of(droppedTask));
        LogAction.setExecutorServiceForTesting(executor);

        LogAction.shutdownExecutorService();

        org.assertj.core.api.Assertions.assertThat(executor.shutdownCalled).isTrue();
        org.assertj.core.api.Assertions.assertThat(executor.shutdownNowCalled).isTrue();
    }

    @Test
    @Tag("delete")
    void shouldCallShutdownNowAndRestoreInterrupt_whenAwaitTerminationIsInterrupted() {
        ControllableExecutorService executor = new ControllableExecutorService(false, List.of(), true);
        LogAction.setExecutorServiceForTesting(executor);

        LogAction.shutdownExecutorService();

        org.assertj.core.api.Assertions.assertThat(executor.shutdownNowCalled).isTrue();
        org.assertj.core.api.Assertions.assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }

    private static final class RejectingExecutorService extends ControllableExecutorService {
        private RejectingExecutorService() {
            super(true, List.of());
        }

        @Override
        public void execute(Runnable command) {
            throw new RejectedExecutionException("closed");
        }
    }

    private static class ControllableExecutorService extends AbstractExecutorService {
        private final boolean terminatedAfterShutdown;
        private final List<Runnable> droppedTasks;
        private final boolean interruptDuringAwait;
        private boolean shutdownCalled;
        private boolean shutdownNowCalled;

        private ControllableExecutorService(boolean terminatedAfterShutdown, List<Runnable> droppedTasks) {
            this(terminatedAfterShutdown, droppedTasks, false);
        }

        private ControllableExecutorService(boolean terminatedAfterShutdown, List<Runnable> droppedTasks,
                                           boolean interruptDuringAwait) {
            this.terminatedAfterShutdown = terminatedAfterShutdown;
            this.droppedTasks = droppedTasks;
            this.interruptDuringAwait = interruptDuringAwait;
        }

        @Override
        public void shutdown() {
            shutdownCalled = true;
        }

        @Override
        public List<Runnable> shutdownNow() {
            shutdownNowCalled = true;
            return droppedTasks;
        }

        @Override
        public boolean isShutdown() {
            return shutdownCalled;
        }

        @Override
        public boolean isTerminated() {
            return shutdownCalled && terminatedAfterShutdown;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
            if (interruptDuringAwait) {
                throw new InterruptedException("interrupted");
            }
            return terminatedAfterShutdown;
        }

        @Override
        public void execute(Runnable command) {
            command.run();
        }
    }

    @Test
    @Tag("create")
    void shouldKeepTheRequestNumber_whileAnotherThreadWritesTheAuditRow() throws Exception {
        AtomicReference<String> whileWriting = new AtomicReference<>();
        OscarLogDao dao = mock(OscarLogDao.class);
        doAnswer(_ -> {
            whileWriting.set(ThreadContext.get(RequestNumber.KEY));
            return null;
        }).when(dao).persist(any(OscarLog.class));
        LogAction.setOscarLogDaoForTesting(dao);
        ExecutorService other = Executors.newSingleThreadExecutor();
        LogAction.setExecutorServiceForTesting(other);

        try (var _ = CloseableThreadContext.put(RequestNumber.KEY, "FAKE-number")) {
            LogAction.addLog("999998", "view", "document", "123", "127.0.0.1", null, "data");
        }
        other.shutdown();

        assertThat(other.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
        assertThat(whileWriting.get()).isEqualTo("FAKE-number");
    }
}
