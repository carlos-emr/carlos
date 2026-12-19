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
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

@Tag("integration")
@Isolated("Captures the clinical startup logger")
class ClinicalStartupCountsIntegrationTest {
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
            db.jdbc.update("INSERT INTO DHIRSubmissionLog VALUES ('Pending'), ('Complete')");
            db.start();
            assertThat(log.messages()).containsExactly(
                    "Clinical startup unresolved_lab_links=0 pending_dhir_submissions=0",
                    "Clinical startup unresolved_lab_links=0 pending_dhir_submissions=1");
        }
    }

    @Test void shouldRefuseStartupWithoutReportingZero_whenTheSchemaIsIncomplete() {
        try (var db = new StartupDatabase(); var log = LogCapture.forLogger(COUNTS_LOG)) {
            db.jdbc.execute("DROP TABLE DHIRSubmissionLog");
            assertThatThrownBy(db::start).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(log.messages()).isEmpty();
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
}
