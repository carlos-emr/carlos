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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportService;
import io.github.carlos_emr.carlos.commn.jobs.OscarJobUtils;
import io.github.carlos_emr.carlos.fax.core.FaxSchedulerJob;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMFixMissingReportHelper;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.CidPrefixResourceResolver;
import io.github.carlos_emr.carlos.model.security.Secrole;
import jakarta.servlet.ServletContextEvent;
import java.util.List;
import javax.sql.DataSource;
import org.apache.xml.security.utils.resolver.ResourceResolver;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.init.ScriptStatementFailedException;
import org.springframework.mock.web.MockServletContext;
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

    @Test void shouldRollbackDefaultSite_whenSiteCreationFailsWithProgramsDisabled() {
        var programDao = mock(ProgramDao.class);
        var providerDao = mock(ProgramProviderDAO.class);
        var siteDao = mock(SiteDao.class);
        var providerSiteDao = mock(ProviderSiteDao.class);
        when(siteDao.getAllSites()).thenReturn(List.of());
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            throw new IllegalStateException("new hold before site write");
        }).when(siteDao).persist(any());
        var transactionManager = new RecordingTransactionManager();
        var listener = new ContextStartupListener();
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(ProgramDao.class)).thenReturn(programDao);
            spring.when(() -> SpringUtils.getBean(ProgramProviderDAO.class)).thenReturn(providerDao);
            spring.when(() -> SpringUtils.getBean(SiteDao.class)).thenReturn(siteDao);
            spring.when(() -> SpringUtils.getBean(ProviderSiteDao.class)).thenReturn(providerSiteDao);
            assertThatThrownBy(() -> listener.initializeDefaultData(transactionManager))
                    .isInstanceOf(IllegalStateException.class);
        }
        verifyNoInteractions(programDao, providerDao);
        assertThat(transactionManager.rollbacks).isEqualTo(1);
        assertThat(transactionManager.commits).isZero();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    @Test void shouldResolveImportedLabLinksOnce_afterAllRoutingIsAvailable() {
        try (var db = new StartupDatabase()) {
            db.jdbc.update("INSERT INTO EFormDocs VALUES (1, 10, 20, 'L', NULL, '__O19LAB__'),"
                    + "(2, 10, 21, 'L', NULL, '__O19LAB__'), (3, 10, 22, 'L', NULL, '__O19LAB__'),"
                    + "(4, 10, 20, 'L', NULL, NULL), (5, 10, 20, 'L', NULL, 'MDS'),"
                    + "(6, 11, 20, 'L', NULL, '__O19LAB__'), (7, 10, 0, 'L', NULL, '__O19LAB__')");
            db.jdbc.execute("CREATE TABLE eform_data(fdid INT, demographic_no INT)");
            db.jdbc.execute("CREATE TABLE patientLabRouting(demographic_no INT, lab_no INT, lab_type VARCHAR(3))");
            db.jdbc.update("INSERT INTO eform_data VALUES (10, 7), (11, 0)");
            db.jdbc.update("INSERT INTO patientLabRouting VALUES (7,20,'hl7'),(7,20,'HL7'),(8,20,'MDS'),"
                    + "(7,21,'MDS'),(7,21,'CML'),(8,22,'BCP'),(0,20,'MDS'),(7,0,'HL7')");
            db.start();
            assertThat(db.sources()).containsExactly("HL7", null, null, null, "MDS", null, null);
            db.jdbc.update("DELETE FROM patientLabRouting WHERE lab_type = 'CML'");
            db.jdbc.update("INSERT INTO patientLabRouting VALUES (7,22,'BCP')");
            db.start();
            assertThat(db.sources()).containsExactly("HL7", null, null, null, "MDS", null, null);
        }
    }

    @Test void shouldCheckPendingDhirWithoutResolvingLabs_whenThereAreNoMarkedLinks() {
        try (var db = new StartupDatabase()) {
            // No routing tables: even a no-op UPDATE would fail on this fixture.
            db.start();
            db.jdbc.update("INSERT INTO DHIRSubmissionLog VALUES ('Pending')");
            db.start();
            assertThat(db.sources()).isEmpty();
        }
    }

    @Test void shouldRollbackAndRefuseStartup_whenLabResolutionFailsOrLeavesMarkers() {
        try (var db = new StartupDatabase()) {
            db.jdbc.update("INSERT INTO EFormDocs VALUES (1, 10, 20, 'L', NULL, '__O19LAB__'),"
                    + "(2, 10, 21, 'L', NULL, '__O19LAB__')");
            // A missing *target* table is a schema error, not an empty source.
            assertThatThrownBy(db::start).isInstanceOf(ScriptStatementFailedException.class);
            try (var partial = mockConstruction(ResourceDatabasePopulator.class, (script, context) ->
                    doAnswer(invocation -> db.jdbc.update("UPDATE EFormDocs SET lab_type='HL7' WHERE id=1"))
                            .when(script).execute(db.source))) {
                assertThatThrownBy(db::start).isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("still await initialization");
                assertThat(partial.constructed()).hasSize(1);
            }
            assertThat(db.sources()).containsExactly("__O19LAB__", "__O19LAB__");
        }
    }

    private static final class StartupDatabase implements AutoCloseable {
        private final SingleConnectionDataSource source = new SingleConnectionDataSource("jdbc:h2:mem:;MODE=MariaDB", true);
        private final JdbcTemplate jdbc = new JdbcTemplate(source);
        private final ContextStartupListener listener = new ContextStartupListener();

        StartupDatabase() {
            jdbc.execute("CREATE TABLE EFormDocs(id INT, fdid INT, document_no INT, doctype CHAR, "
                    + "deleted CHAR, lab_type VARCHAR(10))");
            jdbc.execute("CREATE TABLE DHIRSubmissionLog(status VARCHAR(255))");
        }

        List<String> sources() {
            return jdbc.queryForList("SELECT lab_type FROM EFormDocs ORDER BY id", String.class);
        }

        void start() {
            var sites = mock(SiteDao.class);
            when(sites.getAllSites()).thenReturn(List.of(new Site()));
            var programs = mock(ProgramDao.class);
            var program = new Program();
            program.setId(5);
            when(programs.getProgramByName(CarlosProperties.DEFAULT_PROGRAM_NAME)).thenReturn(null, program);
            var roles = mock(SecroleDao.class);
            var role = new Secrole();
            role.setId(2L);
            when(roles.getRoleByName("doctor")).thenReturn(role);
            var providers = mock(ProgramProviderDAO.class);
            var settings = mock(CarlosProperties.class);
            when(settings.isProgramsEnabled()).thenReturn(true);
            try (var spring = mockStatic(SpringUtils.class);
                    var properties = mockStatic(CarlosProperties.class);
                    var facility = mockStatic(ClinicFacilityFallback.class)) {
                properties.when(CarlosProperties::getInstance).thenReturn(settings);
                facility.when(ClinicFacilityFallback::ensureAndGetDefaultFacilityId).thenReturn(1);
                spring.when(() -> SpringUtils.getBean(ProgramDao.class)).thenReturn(programs);
                spring.when(() -> SpringUtils.getBean(ProgramProviderDAO.class)).thenReturn(providers);
                spring.when(() -> SpringUtils.getBean(SecroleDao.class)).thenReturn(roles);
                spring.when(() -> SpringUtils.getBean(SiteDao.class)).thenReturn(sites);
                spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
                listener.initializeDefaultData(new DataSourceTransactionManager(source));
            }
        }

        @Override public void close() { source.destroy(); }
    }

    static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        int commits; int rollbacks;
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) {
            // This fixture records completion only; there is no physical transaction to begin.
        }
        @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
        @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }
}
