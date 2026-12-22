/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.PartialDate;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * The queries of this package on MariaDB. The system property names a database with the BC schema, for example
 * {@code jdbc:mariadb://127.0.0.1:3306/fake_bc?user=root}. Everything is rolled back. Never name a database with real charts.
 */
@Tag("integration")
@DisplayName("Chart loaders on MariaDB")
@EnabledIfSystemProperty(named = ChartLoadersIntegrationTest.PROPERTY, matches = "jdbc:mariadb:.+")
class ChartLoadersIntegrationTest {
    static final String PROPERTY = "native.forms.operation.test.url";
    private static final int PATIENT = 987_654_401;
    private static final int OTHER = 987_654_402;

    private SingleConnectionDataSource source;
    private JdbcTemplate sql;
    private ChartDetailLoader details;

    @BeforeEach
    void open() throws Exception {
        var connection = DriverManager.getConnection(System.getProperty(PROPERTY));
        connection.setAutoCommit(false);
        source = new SingleConnectionDataSource(connection, true);
        sql = new JdbcTemplate(source);
        details = new ChartDetailLoader(source);
    }

    @AfterEach
    void rollBack() throws Exception {
        source.getConnection().rollback();
        source.destroy();
    }

    @Test
    void shouldReadNewestPrecision_ofEachDate() {
        for (var row : List.of(new Object[] {901, "YYYY"}, new Object[] {901, "YYYY-MM"}, new Object[] {902, "YYYY"}, new Object[] {902, null})) {
            sql.update("INSERT INTO partial_date (table_name, table_id, field_name, format) VALUES (?, ?, ?, ?)", PartialDate.DRUGS, row[0], PartialDate.DRUGS_STARTDATE, row[1]);
        }
        sql.update("INSERT INTO partial_date (table_name, table_id, field_name, format) VALUES (?, 903, ?, 'YYYY')", PartialDate.ALLERGIES, PartialDate.ALLERGIES_STARTDATE);

        var found = details.partialDates(PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE, List.of(901, 902, 903));

        assertThat(found).containsEntry(901, "YYYY-MM").containsEntry(902, null).doesNotContainKey(903);
        assertThat(details.partialDates(PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE, List.of())).isEmpty();
    }

    private void reason(int drug, String system, String code, String comments, int archived) {
        sql.update("INSERT INTO drugReason (drugId, codingSystem, code, comments, primaryReasonFlag, archivedFlag, demographicNo, providerNo) VALUES (?, ?, ?, ?, 1, ?, ?, '101')",
                drug, system, code, comments, archived, PATIENT);
    }

    @Test
    void shouldNameReasons_inTheWordsOfTheClinic() {
        sql.update("INSERT INTO icd9 (icd9, description) VALUES ('FAK1', 'FAKE LISTED DIAGNOSIS'), ('FAK2', 'FAKE OTHER DIAGNOSIS')");
        sql.update("INSERT INTO Icd9Synonym (dxCode, patientFriendly) VALUES ('FAK1', 'FAKE plain words')");
        reason(801, "icd9", "FAK1", "FAKE note", 0);
        reason(801, "ICD9", "FAK2", null, 0);
        reason(801, "icd9", "FAK1", "FAKE old", 1);
        reason(802, "icd9", "FAK9", null, 0);
        reason(802, "SnomedCore", "123", " ", 0);
        reason(803, "icd9", "", "FAKE only text", 0);

        assertThat(details.medicationReasons(List.of(801, 802, 803, 804))).containsExactlyInAnyOrderEntriesOf(Map.of(
                801, "FAKE plain words FAKE note\nFAKE OTHER DIAGNOSIS", 802, "icd9 FAK9\nSnomedCore 123", 803, "FAKE only text"));
    }

    private void report(int message, int patient, String identifier, String status, String time, String value) {
        if (patient > 0) sql.update("INSERT INTO patientLabRouting (demographic_no, lab_no, lab_type, created) VALUES (?, ?, 'BCP', NOW())", patient, message);
        if (identifier == null) return;
        sql.update("INSERT INTO hl7_pid (message_id) VALUES (?)", message);
        sql.update("INSERT INTO hl7_obr (pid_id, requested_date_time, observation_date_time, specimen_received_date_time, results_report_status_change) "
                + "VALUES (LAST_INSERT_ID(), '2026-01-01', '2026-01-01', '2026-01-01', '2026-01-01')");
        sql.update("INSERT INTO hl7_obx (obr_id, observation_identifier, observation_result_status, observation_date_time, observation_results, units) "
                + "VALUES (LAST_INSERT_ID(), ?, ?, ?, ?, 'ratio')", identifier, status, time, value);
    }

    @Test
    void shouldReadFinalResults_ofThisPatientOnly() {
        report(987_001, PATIENT, "6301-6^INR^LN", "F", "2026-01-02 08:15:00", "2.4");
        report(987_002, PATIENT, "inr", "F", "2026-01-01 08:00:00", "2.1");
        report(987_003, PATIENT, "X^INR", "P", "2026-01-03 08:00:00", "2.2");
        report(987_004, PATIENT, "X^INR RATIO", "F", "2026-01-03 08:00:00", "2.3");
        report(987_005, PATIENT, "INR^PT", "F", "2026-01-03 08:00:00", "2.3");
        report(987_006, OTHER, "X^INR", "F", "2026-01-03 08:00:00", "2.9");
        report(987_007, PATIENT, "X^INR", "F", null, "2.6");

        var found = new ReportedLabResults(source).read(PATIENT, List.of("inr"));

        assertThat(found).extracting(ReportedLabResults.Reported::value).containsExactly("2.6", "2.1", "2.4");
        assertThat(found).extracting(ReportedLabResults.Reported::shared).containsOnly(false);
        assertThat(found.getLast()).returns(LocalDateTime.parse("2026-01-02T08:15"), ReportedLabResults.Reported::time)
                .returns("INR", ReportedLabResults.Reported::code).returns("987001", ReportedLabResults.Reported::report).returns("ratio", ReportedLabResults.Reported::unit);
        assertThat(found.getFirst().time()).isNull();
        assertThat(new ReportedLabResults(source).read(PATIENT, List.of("pt", "INR"))).hasSize(4);
        assertThat(new ReportedLabResults(source).read(PATIENT, List.of())).isEmpty();
    }

    @Test
    void shouldMarkReport_thatIsAlsoInAnotherChart() {
        report(987_001, PATIENT, "X^INR", "F", "2026-01-02 08:15:00", "2.4");
        report(987_001, OTHER, null, null, null, null);
        report(987_002, PATIENT, "X^INR", "F", "2026-01-03 08:15:00", "2.5");
        sql.update("INSERT INTO hl7_pid (message_id) VALUES (987002)");
        report(987_003, PATIENT, "X^INR", "F", "2026-01-04 08:15:00", "2.6");
        report(987_003, PATIENT, null, null, null, null);

        assertThat(new ReportedLabResults(source).read(PATIENT, List.of("INR"))).extracting(ReportedLabResults.Reported::shared).containsExactly(true, true, false);
    }

    @Test
    void shouldReadNothing_whereTheTablesDoNotExist() throws Exception {
        source.getConnection().setCatalog("information_schema");
        assertThat(new ReportedLabResults(source).read(PATIENT, List.of("INR"))).isEmpty();
    }
}
