package io.github.carlos_emr.carlos.log;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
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

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @Tag("create")
    void shouldRecordContentIdAndPatient_whenLoggingSynchronously(boolean requireAudit) {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        Security security = new Security();
        security.setSecurityNo(99);
        when(loggedInInfo.getLoggedInSecurity()).thenReturn(security);
        when(loggedInInfo.getLoggedInProvider()).thenReturn(mock(Provider.class));
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(loggedInInfo.getIp()).thenReturn("127.0.0.1");
        if (requireAudit) LogAction.addLogSynchronousOrThrow(loggedInInfo, "retire", "consent", "11", 100, "data");
        else LogAction.addLogSynchronous(loggedInInfo, "retire", "consent", "11", 100, "data");

        verify(oscarLogDao).persist(argThat((OscarLog log) ->
                "retire".equals(log.getAction())
                        && Integer.valueOf(99).equals(log.getSecurityId())
                        && "999998".equals(log.getProviderNo())
                        && "consent".equals(log.getContent())
                        && "11".equals(log.getContentId())
                        && Integer.valueOf(100).equals(log.getDemographicId())
                        && "127.0.0.1".equals(log.getIp())
                        && "data".equals(log.getData())));
    }

    @Test
    @Tag("create")
    void shouldPropagateAuditFailure_whenCallerRequiresAudit() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        IllegalStateException failure = new IllegalStateException("synthetic audit failure");
        doThrow(failure).when(oscarLogDao).persist(any(OscarLog.class));

        assertThatThrownBy(() -> LogAction.addLogSynchronousOrThrow(mock(LoggedInInfo.class),
                "change", "consent", "11", 100, "data"))
                .isSameAs(failure);
    }

    @Test
    @Tag("create")
    void shouldKeepLegacyFailureHandling_whenLoggingSynchronously() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        doThrow(new IllegalStateException("synthetic audit failure")).when(oscarLogDao).persist(any(OscarLog.class));

        assertThatCode(() -> LogAction.addLogSynchronous(mock(LoggedInInfo.class),
                "change", "consent", "11", 100, "data"))
                .doesNotThrowAnyException();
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
        doThrow(new IllegalStateException("synthetic persistence failure")).when(oscarLogDao).persist(any());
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
            LogAction.addLog("999998", "read", "Jane Roe 4034-chart", "chest-pain-501", "127.0.0.1", "101", NOTE_TEXT_WITH_PHI);

            assertThat(capture.events()).anyMatch(event -> event.getMessage().getFormattedMessage().contains("action=read"));
            assertThat(capture.events()).noneMatch(event -> event.getMessage().getFormattedMessage().contains("Jane Roe")
                    || event.getMessage().getFormattedMessage().contains("chest pain")
                    || event.getMessage().getFormattedMessage().contains("chest-pain-501")
                    || event.getMessage().getFormattedMessage().contains("101"));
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
        doThrow(new IllegalStateException("synthetic persistence failure")).when(oscarLogDao)
                .persistInNewTransaction(any());
        LogAction.setOscarLogDaoForTesting(oscarLogDao);
        OscarLog entry = new OscarLog();
        entry.setAction("read");
        entry.setContent("Jane Roe 4034-chart");
        entry.setData(NOTE_TEXT_WITH_PHI);

        try (LogCapture capture = LogCapture.forLogger(LogAction.class)) {
            assertThatCode(() -> LogAction.addLogSynchronousInNewTransaction(entry)).doesNotThrowAnyException();

            assertThat(capture.events()).anyMatch(event -> event.getMessage().getFormattedMessage().contains("action=read"));
            assertThat(capture.events()).noneMatch(event -> event.getMessage().getFormattedMessage().contains("Jane Roe")
                    || event.getMessage().getFormattedMessage().contains("chest pain"));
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
}
