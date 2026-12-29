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
 */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

@Tag("integration")
@Isolated("Captures the clinical startup logger")
public class ClinicalStartupCountsIntegrationTest {
    private static final String COUNTS_LOG = ContextStartupListener.class.getName() + ".linkCounts";

    @Test void shouldKeepUnqualifiedAttachmentsUnresolved_evenWithOnePatientRoute() {
        try (var db = new StartupDatabase(); var log = LogCapture.forLogger(COUNTS_LOG)) {
            db.jdbc.update("INSERT INTO EFormDocs VALUES (1, 10, 20, 'L', NULL, 'UNRESOLVED'),"
                    + "(2, 10, 21, 'L', NULL, 'UNRESOLVED'), (3, 10, 22, 'L', NULL, 'UNRESOLVED'),"
                    + "(4, 10, 20, 'D', NULL, NULL), (5, 10, 20, 'L', NULL, 'MDS'),"
                    + "(6, 10, 20, 'L', 'Y', 'UNRESOLVED'), (7, 10, 20, 'L', NULL, NULL)");
            db.jdbc.execute("CREATE TABLE eform_data(fdid INT, demographic_no INT)");
            db.jdbc.execute("CREATE TABLE patientLabRouting(demographic_no INT, lab_no INT, lab_type VARCHAR(3))");
            db.jdbc.update("INSERT INTO eform_data VALUES (10, 7)");
            // Lab 20 could originally have been MDS. Only a different system's route remains.
            db.jdbc.update("INSERT INTO patientLabRouting VALUES (7,20,'HL7'),(8,20,'MDS'),"
                    + "(7,21,'MDS'),(7,21,'CML'),(7,22,'XYZ')");
            db.start();
            db.jdbc.update("DELETE FROM patientLabRouting WHERE lab_type = 'CML'");
            db.jdbc.update("INSERT INTO patientLabRouting VALUES (7,22,'BCP')");
            db.start();
            assertThat(db.sources()).containsExactly(
                    "UNRESOLVED", "UNRESOLVED", "UNRESOLVED", null, "MDS", "UNRESOLVED", null);
            String counts = "Clinical startup unresolved_lab_links=3 pending_dhir_submissions=0";
            assertThat(log.messages()).containsExactly(counts, counts);
        }
    }

    @Test void shouldReportZeroAndPendingCounts_withoutReadingPatientRoutes() {
        try (var db = new StartupDatabase(); var log = LogCapture.forLogger(COUNTS_LOG)) {
            db.start();
            db.jdbc.update("INSERT INTO DHIRSubmissionLog VALUES ('Pending'), (' pEnDiNg '),"
                    + " (' Submitted '), ('Complete'), ('Error'), (NULL), ('pen ding'), ('pending review')");
            db.jdbc.update("INSERT INTO DHIRSubmissionLog VALUES (?), (?)", "\tPeNdInG\r\n", "\nSubmitted\t");
            db.start();
            assertThat(log.messages()).containsExactly(
                    "Clinical startup unresolved_lab_links=0 pending_dhir_submissions=0",
                    "Clinical startup unresolved_lab_links=0 pending_dhir_submissions=3");
        }
    }

    @Test void shouldRefuseStartupWithoutReportingZero_whenTheSchemaIsIncomplete() {
        try (var db = new StartupDatabase(); var log = LogCapture.forLogger(COUNTS_LOG)) {
            db.jdbc.execute("DROP TABLE DHIRSubmissionLog");
            assertThatThrownBy(db::start).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(log.messages()).isEmpty();
        }
    }

    @Test void shouldPromoteOnlyAnswersWithImportedParents_onceAndAtomically() {
        try (var db = new StartupDatabase()) {
            db.jdbc.execute("CREATE TABLE formRourke2017(ID INT PRIMARY KEY, import_archived_ID INT)");
            db.jdbc.execute("CREATE TABLE formRourke2020(ID INT PRIMARY KEY)");
            db.jdbc.execute("CREATE TABLE form_boolean_value(form_name VARCHAR(50), form_id INT, "
                    + "field_name VARCHAR(50), value BOOLEAN, PRIMARY KEY(form_name, form_id, field_name))");
            db.jdbc.execute("CREATE TABLE property(name VARCHAR(255), value VARCHAR(50), provider_no VARCHAR(6))");
            db.start(); // A dump without the optional table has no answers to load.
            db.jdbc.execute("CREATE TABLE import_archived_form_boolean_value AS SELECT * FROM form_boolean_value");
            db.jdbc.update("INSERT INTO formRourke2017 VALUES (15, 15), (16, NULL)");
            db.jdbc.update("INSERT INTO import_archived_form_boolean_value VALUES "
                    + "('formRourke2017',15,'checked',1),('formRourke2017',15,'unchecked',0),"
                    + "('formRourke2017',15,'absent',NULL),('formrourke2017',15,'other',1),"
                    + "('formRourke2017',16,'no_provenance',1),('formRourke2017',17,'missing',1),"
                    + "('formRourke2020',1,'other_patient',1)");
            db.jdbc.execute("DROP TABLE DHIRSubmissionLog");
            assertThatThrownBy(db::start).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(db.jdbc.queryForList("SELECT * FROM property")).isEmpty();
            assertThat(db.jdbc.queryForList("SELECT * FROM form_boolean_value")).isEmpty();
            db.jdbc.execute("CREATE TABLE DHIRSubmissionLog(status VARCHAR(255))");
            var properties = db.caches.getCache(io.github.carlos_emr.carlos.config.CacheConfig.PROPERTIES);
            properties.put("O19Import.Rourke2017Answers", "stale");
            db.start();
            assertThat(properties.get("O19Import.Rourke2017Answers")).isNull();
            assertThat(db.jdbc.queryForList("SELECT value FROM form_boolean_value ORDER BY field_name", Boolean.class))
                    .containsExactly(null, true, false);
            db.jdbc.update("INSERT INTO formRourke2020 VALUES (1)");
            db.jdbc.update("INSERT INTO formRourke2017 VALUES (17, NULL)");
            db.jdbc.update("DELETE FROM form_boolean_value WHERE field_name = 'checked'");
            db.start();
            assertThat(db.jdbc.queryForList("SELECT field_name FROM form_boolean_value ORDER BY field_name", String.class))
                    .containsExactly("absent", "unchecked");
            assertThat(db.jdbc.queryForObject("SELECT COUNT(*) FROM import_archived_form_boolean_value", Integer.class))
                    .isEqualTo(7);
        }
    }

    /** The operator guide has every import start with the maintenance guard on and a restart. */
    @Test void shouldImportRourkeAnswers_whileTheCdsMaintenanceGuardIsInstalled() {
        try (var db = new StartupDatabase(); var log = LogCapture.forLogger(COUNTS_LOG)) {
            db.guard();
            db.start(); // No OSCAR 19 import here: only the schema check reads the metadata.
            db.jdbc.execute("CREATE TABLE formRourke2017(ID INT PRIMARY KEY, import_archived_ID INT)");
            db.jdbc.execute("CREATE TABLE form_boolean_value(form_name VARCHAR(50), form_id INT, "
                    + "field_name VARCHAR(50), value BOOLEAN, PRIMARY KEY(form_name, form_id, field_name))");
            db.jdbc.execute("CREATE TABLE property(name VARCHAR(255), value VARCHAR(50), provider_no VARCHAR(6))");
            db.jdbc.execute("CREATE TABLE import_archived_form_boolean_value AS SELECT * FROM form_boolean_value");
            db.jdbc.update("INSERT INTO formRourke2017 VALUES (15, 15)");
            db.jdbc.update("INSERT INTO import_archived_form_boolean_value VALUES ('formRourke2017',15,'checked',1)");
            db.start();
            assertThat(db.jdbc.queryForList("SELECT field_name FROM form_boolean_value", String.class))
                    .containsExactly("checked");
            assertThat(db.jdbc.queryForList("SELECT value FROM property", String.class)).containsExactly("done");
            assertThat(log.messages()).hasSize(2);
        }
    }

    /** H2 stand-in for the guard's lock probe (H2 needs a public class): nobody holds the lock. */
    public static Long lockOwner(String name) {
        return null;
    }

    private static final class StartupDatabase implements AutoCloseable {
        private final SingleConnectionDataSource source = new SingleConnectionDataSource("jdbc:h2:mem:;MODE=MariaDB;NON_KEYWORDS=VALUE", true);
        private final JdbcTemplate jdbc = new JdbcTemplate(source);
        private final ContextStartupListener listener = new ContextStartupListener();
        private DataSource startupSource = source;
        private final org.springframework.cache.CacheManager caches =
                new io.github.carlos_emr.carlos.config.TransactionAwareCacheService(
                        new org.springframework.cache.concurrent.ConcurrentMapCacheManager());

        StartupDatabase() {
            jdbc.execute("CREATE TABLE EFormDocs(id INT, fdid INT, document_no INT, doctype CHAR, "
                    + "deleted CHAR, lab_type VARCHAR(10))");
            jdbc.execute("CREATE TABLE DHIRSubmissionLog(status VARCHAR(255))");
        }

        /** Startup sees the same guarded connections as with cds.import.maintenanceGuardEnabled=true. */
        void guard() {
            jdbc.execute("CREATE ALIAS IS_USED_LOCK FOR '" + ClinicalStartupCountsIntegrationTest.class.getName()
                    + ".lockOwner'");
            jdbc.execute("CREATE TABLE cds_import_patient(held BOOLEAN)");
            jdbc.execute("CREATE TABLE cds_import_admission(id VARCHAR(64), maintenance_active BOOLEAN, "
                    + "maintenance_owner_token VARCHAR(64), maintenance_generation BIGINT, maintenance_connection_id BIGINT)");
            jdbc.update("INSERT INTO cds_import_admission VALUES (?, FALSE, NULL, 0, NULL)", CdsJdbcAdmissionState.ROW);
            var state = new CdsJdbcAdmissionState("startup");
            startupSource = new DelegatingDataSource(source) {
                @Override public Connection getConnection() throws SQLException {
                    return CdsJdbcAdmissionGuard.wrap(withoutShareMode(super.getConnection()), state);
                }
            };
        }

        /** H2 has no LOCK IN SHARE MODE; the guard's own admission read is the only user of it here. */
        private static Connection withoutShareMode(Connection h2) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[] {Connection.class},
                    (ignored, method, args) -> {
                        if (method.getName().equals("prepareStatement")) {
                            args[0] = ((String) args[0]).replace("LOCK IN SHARE MODE", "");
                        }
                        try {
                            return method.invoke(h2, args);
                        } catch (InvocationTargetException failure) {
                            throw failure.getCause();
                        }
                    });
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
                var beanFactory = mock(org.springframework.beans.factory.BeanFactory.class);
                spring.when(SpringUtils::getBeanFactory).thenReturn(beanFactory);
                spring.when(() -> SpringUtils.getBean(org.springframework.cache.CacheManager.class)).thenReturn(caches);
                spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(startupSource);
                listener.initializeDefaultData(new DataSourceTransactionManager(startupSource));
            }
        }

        @Override public void close() { source.destroy(); }
    }
}
