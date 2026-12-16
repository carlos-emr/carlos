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
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDao;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportService;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.commn.jobs.OscarJobUtils;
import io.github.carlos_emr.carlos.fax.core.FaxSchedulerJob;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMFixMissingReportHelper;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.CidPrefixResourceResolver;
import io.github.carlos_emr.carlos.integration.patientportal.PortalInviteCodeSweeper;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosCodeEmailSweeper;
import jakarta.servlet.ServletContextEvent;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.xml.security.utils.resolver.ResourceResolver;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.springframework.mock.web.MockServletContext;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class ContextStartupListenerUnitTest {
    @Test void shouldLeaveExportStopped_whenItsDispatcherCannotStart() {
        var export = mock(io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService.class);
        doThrow(new IllegalStateException("synthetic start failure")).when(export).start();
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(
                    io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService.class))
                    .thenReturn(export);
            // Optional export must never decide whether the clinical application deploys.
            assertThatCode(ContextStartupListener::startCdsExport).doesNotThrowAnyException();
            verify(export).start();
        }
    }

    @Test void shouldRetryFaxInitialization_onlyAfterTheGuardedClinicalStartupPhases() {
        var maintenance = mock(CdsImportMaintenanceService.class);
        var coordinator = mock(ClinicalStartupCoordinator.class);
        var fax = mock(FaxSchedulerJob.class);
        var transactionManager = mock(PlatformTransactionManager.class);
        var listener = spy(new ContextStartupListener());
        doNothing().when(listener).initializeDefaultData(transactionManager);
        doNothing().when(listener).loadCaches();
        ReflectionTestUtils.setField(listener, "maintenance", maintenance);
        ReflectionTestUtils.setField(listener, "clinicalStartup", coordinator);
        try (var spring = mockStatic(SpringUtils.class);
                var jobs = mockStatic(OscarJobUtils.class);
                var hrm = mockConstruction(HRMFixMissingReportHelper.class)) {
            spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(transactionManager);
            spring.when(() -> SpringUtils.getBean(FaxSchedulerJob.class)).thenReturn(fax);
            ReflectionTestUtils.invokeMethod(listener, "initializeClinicalProcesses");
            verify(fax).retryDeferredInitialization();
            verify(hrm.constructed().getFirst()).fixIt();
            jobs.verify(OscarJobUtils::initializeJobExecutionFramework);
        }
    }

    @Test void shouldScheduleBothCodeSweepsOnce_evenWhenInitializationRunsTwice_andCancelThemOnShutdown() {
        var maintenance = mock(CdsImportMaintenanceService.class);
        var emailLogs = mock(EmailLogDao.class);
        var scheduler = mock(TaskScheduler.class);
        var future = mock(ScheduledFuture.class);
        var transactionManager = mock(PlatformTransactionManager.class);
        var deviceFuture = mock(ScheduledFuture.class);
        doReturn(future).when(scheduler).scheduleWithFixedDelay(any(PortalInviteCodeSweeper.class),
                any(Instant.class), eq(PortalInviteCodeSweeper.INTERVAL));
        doReturn(deviceFuture).when(scheduler).scheduleWithFixedDelay(any(PortalMyCarlosCodeEmailSweeper.class),
                any(Instant.class), eq(PortalMyCarlosCodeEmailSweeper.INTERVAL));
        var listener = spy(new ContextStartupListener());
        doNothing().when(listener).initializeDefaultData(transactionManager);
        doNothing().when(listener).loadCaches();
        ReflectionTestUtils.setField(listener, "maintenance", maintenance);
        ReflectionTestUtils.setField(listener, "clinicalStartup", mock(ClinicalStartupCoordinator.class));
        try (var spring = mockStatic(SpringUtils.class);
                var jobs = mockStatic(OscarJobUtils.class);
                var hrm = mockConstruction(HRMFixMissingReportHelper.class)) {
            spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(transactionManager);
            spring.when(() -> SpringUtils.getBean(FaxSchedulerJob.class)).thenReturn(mock(FaxSchedulerJob.class));
            spring.when(() -> SpringUtils.getBean(EmailLogDao.class)).thenReturn(emailLogs);
            spring.when(() -> SpringUtils.getBean(TaskScheduler.class)).thenReturn(scheduler);

            ReflectionTestUtils.invokeMethod(listener, "initializeClinicalProcesses");
            // The coordinator re-runs the whole initialization after maintenance returns or a gate read fails.
            ReflectionTestUtils.invokeMethod(listener, "initializeClinicalProcesses");

            verify(scheduler, times(1)).scheduleWithFixedDelay(any(PortalInviteCodeSweeper.class), any(Instant.class),
                    eq(PortalInviteCodeSweeper.INTERVAL));
            verify(scheduler).scheduleWithFixedDelay(any(PortalMyCarlosCodeEmailSweeper.class),
                    any(Instant.class), eq(PortalMyCarlosCodeEmailSweeper.INTERVAL));
            listener.contextDestroyed(new ServletContextEvent(new MockServletContext()));
            verify(future).cancel(false);
            verify(deviceFuture).cancel(false);
        } finally { MiscUtils.setShutdownSignaled(false); }
    }

    // A phase guard rather than a regression test for the restored call: it also passes without the call, and fails
    // if the call is ever moved ahead of the maintenance gate.
    @Test void shouldHoldThePortalInviteSweepBack_whileClinicalStartupIsDeferred() {
        var maintenance = mock(CdsImportMaintenanceService.class);
        when(maintenance.isClinicalAccessBlocked()).thenReturn(true);
        var scheduler = mock(TaskScheduler.class);
        var listener = spy(new ContextStartupListener());
        ReflectionTestUtils.setField(listener, "maintenance", maintenance);
        ReflectionTestUtils.setField(listener, "clinicalStartup", mock(ClinicalStartupCoordinator.class));
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(TaskScheduler.class)).thenReturn(scheduler);

            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(listener, "initializeClinicalProcesses"))
                    .isInstanceOf(IllegalStateException.class).hasMessage("Clinical startup deferred");

            verifyNoInteractions(scheduler);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "forgetLeftoverPortalInviteCodes, 15",
            "forgetLeftoverMyCarlosCodes, 5"
    })
    void shouldRetryCodeSweepRegistration_afterTheSchedulerRejectsIt(String startMethod, int minutes) {
        var interval = java.time.Duration.ofMinutes(minutes);
        var maintenance = mock(CdsImportMaintenanceService.class);
        var scheduler = mock(TaskScheduler.class);
        var future = mock(ScheduledFuture.class);
        var retryWorker = mock(ScheduledExecutorService.class);
        var listener = new ContextStartupListener();
        ReflectionTestUtils.setField(listener, "maintenance", maintenance);
        doThrow(new RejectedExecutionException("temporarily unavailable")).doReturn(future).when(scheduler)
                .scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), eq(interval));

        try (var spring = mockStatic(SpringUtils.class); var executors = mockStatic(Executors.class)) {
            spring.when(() -> SpringUtils.getBean(EmailLogDao.class)).thenReturn(mock(EmailLogDao.class));
            spring.when(() -> SpringUtils.getBean(TaskScheduler.class)).thenReturn(scheduler);
            executors.when(() -> Executors.newSingleThreadScheduledExecutor(any(ThreadFactory.class))).thenReturn(retryWorker);
            ReflectionTestUtils.invokeMethod(listener, startMethod);
            // A second startup attempt while retrying must reuse the one pending worker.
            ReflectionTestUtils.invokeMethod(listener, startMethod);
            var retry = ArgumentCaptor.forClass(Runnable.class);
            verify(retryWorker).scheduleWithFixedDelay(retry.capture(), anyLong(), anyLong(), eq(TimeUnit.SECONDS));
            when(maintenance.isClinicalAccessBlocked()).thenReturn(true, false);
            retry.getValue().run();
            verify(scheduler).scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), eq(interval));
            retry.getValue().run();
            verify(scheduler, times(2)).scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), eq(interval));
            verify(retryWorker).shutdown();
            listener.contextDestroyed(new ServletContextEvent(new MockServletContext()));
            verify(future).cancel(false);
            retry.getValue().run();
            verify(scheduler, times(2)).scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), eq(interval));
        } finally { MiscUtils.setShutdownSignaled(false); }
    }

    @Test void shouldNotScheduleThePortalInviteSweep_afterTheContextWasDestroyed() {
        var maintenance = mock(CdsImportMaintenanceService.class);
        var scheduler = mock(TaskScheduler.class);
        var transactionManager = mock(PlatformTransactionManager.class);
        var listener = spy(new ContextStartupListener());
        doNothing().when(listener).initializeDefaultData(transactionManager);
        doNothing().when(listener).loadCaches();
        ReflectionTestUtils.setField(listener, "maintenance", maintenance);
        ReflectionTestUtils.setField(listener, "clinicalStartup", mock(ClinicalStartupCoordinator.class));
        try (var spring = mockStatic(SpringUtils.class);
                var jobs = mockStatic(OscarJobUtils.class);
                var hrm = mockConstruction(HRMFixMissingReportHelper.class)) {
            spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(transactionManager);
            spring.when(() -> SpringUtils.getBean(FaxSchedulerJob.class)).thenReturn(mock(FaxSchedulerJob.class));
            spring.when(() -> SpringUtils.getBean(EmailLogDao.class)).thenReturn(mock(EmailLogDao.class));
            spring.when(() -> SpringUtils.getBean(TaskScheduler.class)).thenReturn(scheduler);
            listener.contextDestroyed(new ServletContextEvent(new MockServletContext()));

            // A startup that was still running on the clinical thread when shutdown began must not start a timer.
            ReflectionTestUtils.invokeMethod(listener, "initializeClinicalProcesses");

            verifyNoInteractions(scheduler);
        } finally { MiscUtils.setShutdownSignaled(false); }
    }

    @Test void shouldNotStartFax_whenMaintenanceReentersAtTheFinalStartupBoundary() {
        var maintenance = mock(CdsImportMaintenanceService.class);
        when(maintenance.isClinicalAccessBlocked()).thenReturn(false, false, false, false, true);
        var transactionManager = mock(PlatformTransactionManager.class);
        var listener = spy(new ContextStartupListener());
        doNothing().when(listener).initializeDefaultData(transactionManager);
        doNothing().when(listener).loadCaches();
        ReflectionTestUtils.setField(listener, "maintenance", maintenance);
        ReflectionTestUtils.setField(listener, "clinicalStartup", mock(ClinicalStartupCoordinator.class));
        try (var spring = mockStatic(SpringUtils.class);
                var jobs = mockStatic(OscarJobUtils.class);
                var hrm = mockConstruction(HRMFixMissingReportHelper.class)) {
            spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(transactionManager);
            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(listener, "initializeClinicalProcesses"))
                    .isInstanceOf(IllegalStateException.class).hasMessage("Clinical startup deferred");
            spring.verify(() -> SpringUtils.getBean(FaxSchedulerJob.class), never());
            jobs.verify(OscarJobUtils::initializeJobExecutionFramework);
            verify(hrm.constructed().getFirst()).fixIt();
        }
    }

    @Test void shouldDeferPortalInviteSweep_whenFaxInitializationReturnsDuringMaintenance() {
        var maintenance = mock(CdsImportMaintenanceService.class);
        var blocked = new AtomicBoolean();
        when(maintenance.isClinicalAccessBlocked()).thenAnswer(call -> blocked.get());
        var fax = mock(FaxSchedulerJob.class);
        doAnswer(call -> {
            blocked.set(true);
            return null;
        }).when(fax).retryDeferredInitialization();
        var transactionManager = mock(PlatformTransactionManager.class);
        var listener = spy(new ContextStartupListener());
        doNothing().when(listener).initializeDefaultData(transactionManager);
        doNothing().when(listener).loadCaches();
        ReflectionTestUtils.setField(listener, "maintenance", maintenance);
        ReflectionTestUtils.setField(listener, "clinicalStartup", mock(ClinicalStartupCoordinator.class));
        try (var spring = mockStatic(SpringUtils.class);
                var jobs = mockStatic(OscarJobUtils.class);
                var hrm = mockConstruction(HRMFixMissingReportHelper.class)) {
            spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(transactionManager);
            spring.when(() -> SpringUtils.getBean(FaxSchedulerJob.class)).thenReturn(fax);

            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(listener, "initializeClinicalProcesses"))
                    .isInstanceOf(IllegalStateException.class).hasMessage("Clinical startup deferred");
            spring.verify(() -> SpringUtils.getBean(EmailLogDao.class), never());
            spring.verify(() -> SpringUtils.getBean(TaskScheduler.class), never());
        }
    }

    @Test void shouldBootRecoveryContextWithoutClinicalQueries_whenMaintenanceIsRetained() {
        var maintenance = mock(CdsImportMaintenanceService.class);
        var imports = mock(CdsImportService.class);
        var exports = mock(io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService.class);
        when(maintenance.isClinicalAccessBlocked()).thenReturn(true);
        var context = new MockServletContext();
        var listener = new ContextStartupListener();
        // The XML-signature resolver registry is process-wide. This startup-unit fixture
        // must not install the clinical CID resolver into unrelated SOAP peer fixtures.
        try (var spring = mockStatic(SpringUtils.class);
                var resolvers = mockStatic(ResourceResolver.class)) {
            spring.when(() -> SpringUtils.getBean(CdsImportMaintenanceService.class)).thenReturn(maintenance);
            spring.when(() -> SpringUtils.getBean(CdsImportService.class)).thenReturn(imports);
            spring.when(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService.class)).thenReturn(exports);
            listener.contextInitialized(new ServletContextEvent(context));
            resolvers.verify(() -> ResourceResolver.register(any(CidPrefixResourceResolver.class), eq(true)));
            var coordinator = (ClinicalStartupCoordinator) context.getAttribute(ClinicalStartupCoordinator.ATTRIBUTE);
            assertThat(coordinator.state()).isEqualTo(ClinicalStartupCoordinator.State.PENDING);
            // Applies even to an empty database without default program/site: no fabricated rows or IDs.
            spring.verify(() -> SpringUtils.getBean(CdsImportMaintenanceService.class));
            spring.verify(() -> SpringUtils.getBean(CdsImportService.class));
            verify(imports).start();
            spring.verify(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService.class));
            verify(exports).start();
            spring.verifyNoMoreInteractions();
            listener.contextDestroyed(new ServletContextEvent(context));
            assertThat(coordinator.state()).isEqualTo(ClinicalStartupCoordinator.State.CLOSED);
        } finally { MiscUtils.setShutdownSignaled(false); }
    }

    /**
     * The CXF logger property is chosen by {@code OscarSpringContextLoader} (#6336); the listener
     * runs after it and must not set it back to the Log4j2 adapter.
     */
    @Test
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void shouldLeaveCxfLoggerProperty_whenContextInitializedRunsAfterTheLoader() {
        String property = "org.apache.cxf.Logger";
        String slf4j = "org.apache.cxf.common.logging.Slf4jLogger";
        String previous = System.getProperty(property);
        var maintenance = mock(CdsImportMaintenanceService.class);
        var imports = mock(CdsImportService.class);
        var exports = mock(io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService.class);
        when(maintenance.isClinicalAccessBlocked()).thenReturn(true);
        var context = new MockServletContext();
        var listener = new ContextStartupListener();
        try (var spring = mockStatic(SpringUtils.class);
                var resolvers = mockStatic(ResourceResolver.class)) {
            spring.when(() -> SpringUtils.getBean(CdsImportMaintenanceService.class)).thenReturn(maintenance);
            spring.when(() -> SpringUtils.getBean(CdsImportService.class)).thenReturn(imports);
            spring.when(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService.class)).thenReturn(exports);
            System.setProperty(property, slf4j);

            listener.contextInitialized(new ServletContextEvent(context));

            assertThat(System.getProperty(property)).isEqualTo(slf4j);
            listener.contextDestroyed(new ServletContextEvent(context));
        } finally {
            MiscUtils.setShutdownSignaled(false);
            if (previous == null) {
                System.clearProperty(property);
            } else {
                System.setProperty(property, previous);
            }
        }
    }

    @Test void shouldNotStartImportDispatcher_whenClinicalStartupFails() {
        var maintenance=mock(CdsImportMaintenanceService.class);
        var transactions=mock(PlatformTransactionManager.class);
        var listener=spy(new ContextStartupListener());
        doThrow(new IllegalStateException("synthetic startup failure")).when(listener).initializeDefaultData(transactions);
        var context=new MockServletContext();
        var event=new ServletContextEvent(context);
        try(var spring=mockStatic(SpringUtils.class);
                var resolvers=mockStatic(ResourceResolver.class)) {
            spring.when(()->SpringUtils.getBean(CdsImportMaintenanceService.class)).thenReturn(maintenance);
            spring.when(()->SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(transactions);
            assertThatThrownBy(()->listener.contextInitialized(event))
                    .isInstanceOf(RuntimeException.class).hasRootCauseMessage("synthetic startup failure");
            resolvers.verify(() -> ResourceResolver.register(any(CidPrefixResourceResolver.class), eq(true)));
            spring.verify(()->SpringUtils.getBean(CdsImportService.class),never());
            spring.verify(()->SpringUtils.getBean(io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService.class),never());
            listener.contextDestroyed(new ServletContextEvent(context));
        } finally {MiscUtils.setShutdownSignaled(false);}
    }

    @Test void shouldRollbackAllDefaultCreation_whenSiteCreationFails() {
        var programDao = mock(ProgramDao.class);
        var providerDao = mock(ProgramProviderDAO.class);
        var roleDao = mock(SecroleDao.class);
        var facilityDao = mock(FacilityDao.class);
        var siteDao = mock(SiteDao.class);
        var providerSiteDao = mock(ProviderSiteDao.class);
        var program = new Program();
        program.setId(10);
        var facility = new Facility();
        facility.setId(1);
        var role = new Secrole();
        role.setId(1L);
        when(programDao.getProgramByName("OSCAR")).thenReturn(null, program);
        when(facilityDao.findAll(null)).thenReturn(List.of(facility));
        when(roleDao.getRoleByName("doctor")).thenReturn(role);
        when(siteDao.getAllSites()).thenReturn(List.of());
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return null;
        }).when(programDao).saveProgram(any());
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return null;
        }).when(providerDao).saveProgramProvider(any());
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            throw new IllegalStateException("new hold before site write");
        }).when(siteDao).persist(any());
        var transactionManager = new RecordingTransactionManager();
        var listener = new ContextStartupListener();
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(ProgramDao.class)).thenReturn(programDao);
            spring.when(() -> SpringUtils.getBean(ProgramProviderDAO.class)).thenReturn(providerDao);
            spring.when(() -> SpringUtils.getBean(SecroleDao.class)).thenReturn(roleDao);
            spring.when(() -> SpringUtils.getBean(FacilityDao.class)).thenReturn(facilityDao);
            spring.when(() -> SpringUtils.getBean(SiteDao.class)).thenReturn(siteDao);
            spring.when(() -> SpringUtils.getBean(ProviderSiteDao.class)).thenReturn(providerSiteDao);
            assertThatThrownBy(() -> listener.initializeDefaultData(transactionManager))
                    .isInstanceOf(IllegalStateException.class);
        }
        verify(programDao).saveProgram(any());
        verify(providerDao).saveProgramProvider(any());
        assertThat(transactionManager.rollbacks).isEqualTo(1);
        assertThat(transactionManager.commits).isZero();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) {
            // This fixture records completion only; there is no physical transaction to begin.
        }
        @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
        @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }
}
