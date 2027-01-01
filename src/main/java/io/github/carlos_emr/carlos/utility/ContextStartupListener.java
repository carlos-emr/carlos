/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: defer clinical bootstrap during retained import maintenance.
 */

package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.OscarJobDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.ProviderSitePK;
import io.github.carlos_emr.carlos.commn.model.Site;
import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.commn.jobs.OscarJobUtils;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMFixMissingReportHelper;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmReportRepairDeferredException;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;

import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportService;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public class ContextStartupListener implements jakarta.servlet.ServletContextListener {
    private static final Logger logger = MiscUtils.getLogger();

    private ClinicalStartupCoordinator clinicalStartup;
    private CdsImportMaintenanceService maintenance;

    @Override
    public void contextInitialized(jakarta.servlet.ServletContextEvent sce) {

        /*
         * Map log4j version 1 to version 2
         */
        System.setProperty("log4j1.compatibility", "true");


        try {
            String contextPath = sce.getServletContext().getContextPath();

            logger.info("Starting OSCAR context. context=" + contextPath);

            MiscUtils.addLoggingOverrideConfiguration(contextPath);

            MiscUtils.setShutdownSignaled(false);
            MiscUtils.registerShutdownHook();

            maintenance = SpringUtils.getBean(CdsImportMaintenanceService.class);
            clinicalStartup = new ClinicalStartupCoordinator(maintenance::isClinicalAccessBlocked,
                    this::initializeClinicalProcesses);
            sce.getServletContext().setAttribute(ClinicalStartupCoordinator.ATTRIBUTE, clinicalStartup);
            clinicalStartup.start();
            // OscarSpringContextLoader installs SpringUtils only after Spring refresh.
            // Start durable recovery here, including when retained maintenance leaves
            // ordinary clinical initialization pending. Earlier worker execution can
            // mistake an uninitialized privilege lookup for revoked authorization.
            SpringUtils.getBean(CdsImportService.class).start();
            startCdsExport();
            logger.info("OSCAR web context started. context={} clinicalStartup={}", contextPath, clinicalStartup.state());
        } catch (Exception e) {
            logger.error("Unexpected error.", e);
            throw (new RuntimeException(e));
        }
    }

    /**
     * Starts the CDS export dispatcher without letting it decide whether the EMR deploys.
     * Export is optional and off by default; a failure to start it leaves the dispatcher
     * stopped, which the export status page already reports, while clinical use continues.
     */
    static void startCdsExport() {
        try {
            SpringUtils.getBean(io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService.class).start();
        } catch (RuntimeException exportUnavailable) {
            logger.error("CDS_EXPORT_STARTUP_FAILED dispatcher left stopped {}",
                    LogSafe.exceptionTrace(exportUnavailable));
        }
    }

    private void initializeClinicalProcesses() throws Exception {
        requireClinicalAccessOpen();
        // All default rows/links commit together. A new maintenance owner must drain this
        // ordinary transaction before closing admission, rather than leaving half a default.
        initializeDefaultData(SpringUtils.getBean(PlatformTransactionManager.class));
        requireClinicalAccessOpen();
        loadCaches();
        clinicalStartup.preloadFlowsheets(MeasurementTemplateFlowSheetConfig::getInstance);
        requireClinicalAccessOpen();
        OscarJobUtils.initializeJobExecutionFramework(
                SpringUtils.getBean(OscarJobDao.class),
                SpringUtils.getBean(ProviderDao.class),
                SpringUtils.getBean(TaskScheduler.class));
        requireClinicalAccessOpen();
        // Preserve the existing best-effort migration contract for genuine fixer errors.
        // An actual maintenance transition instead leaves initialization pending for retry.
        try {
            new HRMFixMissingReportHelper(
                    CarlosProperties.getInstance().getProperty("OMD_downloads"),
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"),
                    SpringUtils.getBean(HRMDocumentDao.class),
                    SpringUtils.getBean(PropertyDao.class),
                    SpringUtils.getBean(PlatformTransactionManager.class),
                    SpringUtils.getBean(CarlosDataSource.class),
                    FileUtils::copyFileToDirectory).fixIt();
        }
        catch (HrmReportRepairDeferredException deferred) { throw deferred; }
        catch (Exception failure) {
            requireClinicalAccessOpen();
            logger.error("HRM startup fixer failed ({}); completion flag is unchanged", failure.getClass().getName());
        }
        requireClinicalAccessOpen();
        SpringUtils.getBean(io.github.carlos_emr.carlos.fax.core.FaxSchedulerJob.class)
                .retryDeferredInitialization();
    }

    void initializeDefaultData(PlatformTransactionManager transactionManager) {
        var checks = Objects.requireNonNull(new TransactionTemplate(transactionManager).execute(status -> {
            Integer facilityId = ClinicFacilityFallback.ensureAndGetDefaultFacilityId();
            if (io.github.carlos_emr.CarlosProperties.getInstance().isProgramsEnabled()) {
                createDefaultProgramIfNecessary(facilityId);
            }
            createDefaultSiteIfNecessary();
            var jdbc = new JdbcTemplate(SpringUtils.getBean(DataSource.class));
            importRourkeAnswers(jdbc);
            return linkCounts(jdbc);
        }));
        checks.report();
    }

    /**
     * The importer preserves every edition in a verified archive. Promote only
     * checkboxes with a proven imported parent, once, before opening charts.
     * Older installs without the parent provenance column keep their archives.
     * The completion marker commits in the same transaction as the answers.
     */
    private static void importRourkeAnswers(JdbcTemplate jdbc) {
        boolean ready = Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM information_schema.columns
                               WHERE table_schema = SCHEMA() AND LOWER(table_name) = 'formrourke2017'
                                 AND LOWER(column_name) = 'import_archived_id')
                   AND EXISTS (SELECT 1 FROM information_schema.tables
                               WHERE table_schema = SCHEMA() AND LOWER(table_name) = 'import_archived_form_boolean_value')
                """, Boolean.class));
        if (!ready) return;
        String marker = "O19Import.Rourke2017Answers";
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM property WHERE name = ? AND provider_no IS NULL AND value = 'done')",
                Boolean.class, marker))) return;
        new ResourceDatabasePopulator(new ClassPathResource("db/o19/import-rourke-answers.sql"))
                .execute(Objects.requireNonNull(jdbc.getDataSource()));
        jdbc.update("INSERT INTO property (name, value, provider_no) VALUES (?, 'done', NULL)", marker);
        io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAllFromSpringContext(
                io.github.carlos_emr.carlos.config.CacheConfig.PROPERTIES);
    }

    private record LinkCounts(long unresolvedLabs, long pendingDhir) {
        private static final Logger LOG = LogManager.getLogger(ContextStartupListener.class.getName() + ".linkCounts");

        // Only committed counts belong in the journal, never patient or registry identifiers.
        private void report() {
            final String message = "Clinical startup unresolved_lab_links={} pending_dhir_submissions={}";
            if (unresolvedLabs > 0 || pendingDhir > 0) {
                LOG.warn(message, unresolvedLabs, pendingDhir);
            } else {
                LOG.info(message, unresolvedLabs, pendingDhir);
            }
        }
    }

    /** A current patient route cannot prove which independently numbered result was attached. */
    private static LinkCounts linkCounts(JdbcTemplate jdbc) {
        return Objects.requireNonNull(jdbc.queryForObject("""
                SELECT (SELECT COUNT(*) FROM EFormDocs
                        WHERE doctype = 'L' AND deleted IS NULL AND lab_type = ?),
                       (SELECT COUNT(*) FROM DHIRSubmissionLog WHERE LOWER(status) REGEXP ?)
                """, (row, index) -> new LinkCounts(row.getLong(1), row.getLong(2)),
                // A prior import can have tabs and newlines that MariaDB TRIM leaves intact.
                LabAttachmentReference.UNRESOLVED, "^\\s*pending\\s*$"));
    }

    private void requireClinicalAccessOpen() {
        if (Thread.currentThread().isInterrupted() || clinicalStartup.state() == ClinicalStartupCoordinator.State.CLOSED) {
            throw new IllegalStateException("Clinical startup stopped");
        }
        if (maintenance.isClinicalAccessBlocked()) throw new IllegalStateException("Clinical startup deferred");
    }

    public void loadCaches() {
        // ProgramAccessCache already loads each real access map on a cache miss.
        // Avoid eagerly materializing every Program entity/formula and access map here.
        SpringUtils.getBean(RoleCache.class).reload();
    }


    private void createDefaultProgramIfNecessary(Integer facilityId) {
        ProgramDao programDao = (ProgramDao) SpringUtils.getBean(ProgramDao.class);
        SecroleDao secRoleDao = (SecroleDao) SpringUtils.getBean(SecroleDao.class);
        ProgramProviderDAO programProviderDao = (ProgramProviderDAO) SpringUtils.getBean(ProgramProviderDAO.class);

        Program p = programDao.getProgramByName(io.github.carlos_emr.CarlosProperties.DEFAULT_PROGRAM_NAME);
        if (p != null)
            return;


        p = new Program();
        p.setFacilityId(facilityId);
        p.setName(io.github.carlos_emr.CarlosProperties.DEFAULT_PROGRAM_NAME);
        p.setMaxAllowed(99999);
        p.setType("Service");
        p.setProgramStatus("active");
        programDao.saveProgram(p);

        // Re-fetch to get the generated ID (merge() doesn't update the passed object)
        p = programDao.getProgramByName(io.github.carlos_emr.CarlosProperties.DEFAULT_PROGRAM_NAME);

        ProgramProvider pp = new ProgramProvider();
        pp.setProviderNo("999998");
        pp.setProgramId(p.getId().longValue());
        pp.setRoleId(secRoleDao.getRoleByName("doctor").getId());
        programProviderDao.saveProgramProvider(pp);

    }

    private void createDefaultSiteIfNecessary() {
        SiteDao siteDao = SpringUtils.getBean(SiteDao.class);
        ProviderSiteDao providerSiteDao = SpringUtils.getBean(ProviderSiteDao.class);
        
        java.util.List<Site> sites = siteDao.getAllSites();
        if (!sites.isEmpty()) {
            return;
        }
        
        // Create default site
        Site defaultSite = new Site();
        defaultSite.setName("Main Clinic");
        defaultSite.setShortName("MAIN");
        defaultSite.setBgColor("white");
        defaultSite.setStatus((byte) 1);
        siteDao.persist(defaultSite);
        
        // Link default providers (999998) to the site (if not already linked)
        ProviderSitePK psId = new ProviderSitePK();
        psId.setProviderNo("999998");
        psId.setSiteId(defaultSite.getSiteId());
        
        ProviderSite existingPS = providerSiteDao.find(psId);
        if (existingPS == null) {
            ProviderSite ps = new ProviderSite();
            ps.setId(psId);
            providerSiteDao.persist(ps);
        }
        
        logger.info("Created default site: " + defaultSite.getName() + " (ID: " + defaultSite.getSiteId() + ")");
    }

    @Override
    public void contextDestroyed(jakarta.servlet.ServletContextEvent sce) {
        logger.info("Server processes stopping. context=" + sce.getServletContext().getContextPath());

        if (clinicalStartup != null) clinicalStartup.close();
        sce.getServletContext().removeAttribute(ClinicalStartupCoordinator.ATTRIBUTE);
        try {
            MiscUtils.checkShutdownSignaled();
            MiscUtils.deregisterShutdownHook();
            MiscUtils.setShutdownSignaled(true);
        } catch (ShutdownException e) {
            // do nothing it's okay.
        }
    }
}
