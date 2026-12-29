/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDaoImpl;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.LabRequestReportLink;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.form.engine.FormJpa;
import io.github.carlos_emr.carlos.form.engine.operation.BilledServiceLoader.Billed;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * The queries of this package on MariaDB. The system property names a database that CARLOS has migrated for one province, for
 * example {@code jdbc:mariadb://127.0.0.1:3306/fake_bc?user=root}. Everything is rolled back. Never name a database with real charts.
 *
 * <p>Every test has to run in at least one province, so the class needs one run on each:</p>
 * <ul>
 *   <li>only Ontario: {@code shouldFindFluShots_ofOldAndNewClaims}</li>
 *   <li>only British Columbia: {@code shouldReadResultsWithTheirStatus_ofThisPatientOnly}, {@code shouldMarkReport_thatIsAlsoInAnotherChart}</li>
 *   <li>both: all others. {@code shouldReadBilledServices_ofEveryBillingModule} also reads the claims of its province.</li>
 * </ul>
 * <p>The history of the migrations tells the province, not the relations: when one is missing where it has to be, the test fails.</p>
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
    private FormJpa jpa;
    private ChartQueries queries;
    private ChartDetailLoader details;

    @BeforeEach
    void open() throws Exception {
        var connection = DriverManager.getConnection(System.getProperty(PROPERTY));
        connection.setAutoCommit(false);
        source = new SingleConnectionDataSource(connection, true);
        sql = new JdbcTemplate(source);
        jpa = new FormJpa(source, PartialDate.class, MeasurementsDeleted.class, DrugReason.class);
        queries = OperationFixture.queries(jpa.em);
        details = new ChartDetailLoader(queries);
    }

    private boolean isOntario() {
        var script = sql.queryForObject("SELECT script FROM flyway_schema_history WHERE version = '1.0.1' AND success = 1", String.class);
        return switch (script) {
            case "V1.0.1__on_schema.sql" -> true;
            case "V1.0.1__bc_schema.sql" -> false;
            default -> throw new IllegalStateException("Unknown province: " + script);
        };
    }

    @AfterEach
    void rollBack() throws Exception {
        jpa.close();
        source.getConnection().rollback();
        source.destroy();
    }

    @Test
    void shouldReadNewestPrecision_ofEachDate() {
        for (var row : List.of(new Object[] {901, "YYYY"}, new Object[] {901, "YYYY-MM"}, new Object[] {902, "YYYY"}, new Object[] {902, null})) {
            sql.update("INSERT INTO partial_date (table_name, table_id, field_name, format) VALUES (?, ?, ?, ?)", PartialDate.DRUGS, row[0], PartialDate.DRUGS_STARTDATE, row[1]);
        }
        // The number of a row says nothing without its table, and the day of writing is another date of the same medication.
        for (int number : new int[] {901, 903}) {
            sql.update("INSERT INTO partial_date (table_name, table_id, field_name, format) VALUES (?, ?, ?, 'YYYY')", PartialDate.ALLERGIES, number, PartialDate.DRUGS_STARTDATE);
            sql.update("INSERT INTO partial_date (table_name, table_id, field_name, format) VALUES (?, ?, ?, 'YYYY')", PartialDate.DRUGS, number, PartialDate.DRUGS_WRITTENDATE);
        }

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
        // The same code in another system is another diagnosis.
        reason(805, "SnomedCore", "FAK1", null, 0);

        assertThat(details.medicationReasons(List.of(801, 802, 803, 804, 805))).containsExactlyInAnyOrderEntriesOf(Map.of(
                801, "FAKE plain words FAKE note\nFAKE OTHER DIAGNOSIS", 802, "icd9 FAK9\nSnomedCore 123", 803, "FAKE only text", 805, "SnomedCore FAK1"));
    }

    @Test
    void shouldFindRemovedReading_whoeverEnteredIt() {
        sql.update("INSERT INTO measurementsDeleted (type, demographicNo, providerNo, dataField, measuringInstruction, comments, dateObserved, dateEntered, dateDeleted, originalId) "
                + "VALUES ('WT', ?, '202', '80', 'in kg', 'FAKE note', '2026-03-01', '2026-03-01 10:15:00', '2026-03-02 08:00:00', 1)", PATIENT);

        assertThat(details.isRemoved(reading(PATIENT, "80", "FAKE note", 1))).isTrue();
        assertThat(details.isRemoved(reading(OTHER, "80", "FAKE note", 1))).isFalse();
        assertThat(details.isRemoved(reading(PATIENT, "80.0", "FAKE note", 1))).isFalse();
        assertThat(details.isRemoved(reading(PATIENT, "80", "fake NOTE", 1))).isFalse();
        assertThat(details.isRemoved(reading(PATIENT, "80", "FAKE note", 2))).isFalse();
    }

    private static Measurement reading(int patient, String value, String comments, int day) {
        var reading = new Measurement();
        reading.setDemographicId(patient);
        reading.setProviderNo("101");
        reading.setType("WT");
        reading.setMeasuringInstruction("in kg");
        reading.setDataField(value);
        reading.setComments(comments);
        reading.setDateObserved(Row.stored(LocalDate.of(2026, 3, day)));
        return reading;
    }

    /** @param type kind of laboratory. Each kind has its own numbers */
    private static void route(JdbcTemplate sql, int report, String type, int patient) {
        sql.update("INSERT INTO patientLabRouting (demographic_no, lab_no, lab_type, created) VALUES (?, ?, ?, NOW())", patient, report, type);
    }

    private void report(int message, int patient, String identifier, String status, String time, String value) {
        route(sql, message, "BCP", patient);
        if (identifier == null) return;
        sql.update("INSERT INTO hl7_pid (message_id) VALUES (?)", message);
        sql.update("INSERT INTO hl7_obr (pid_id, requested_date_time, observation_date_time, specimen_received_date_time, results_report_status_change) "
                + "VALUES (LAST_INSERT_ID(), '2026-01-01', '2026-01-01', '2026-01-01', '2026-01-01')");
        sql.update("INSERT INTO hl7_obx (obr_id, observation_identifier, observation_result_status, observation_date_time, observation_results, units) "
                + "VALUES (LAST_INSERT_ID(), ?, ?, ?, ?, 'ratio')", identifier, status, time, value);
    }

    @Test
    void shouldReadResultsWithTheirStatus_ofThisPatientOnly() {
        assumeFalse(isOntario(), "Only British Columbia has these reports");
        report(987_001, PATIENT, "6301-6^INR^LN", "F", "2026-01-02 08:15:00", "2.4");
        report(987_002, PATIENT, "inr", "F", "2026-01-01 08:00:00", "2.1");
        report(987_003, PATIENT, "X^INR", "P", "2026-01-03 08:00:00", "2.2");
        report(987_004, PATIENT, "X^INR RATIO", "F", "2026-01-03 08:00:00", "2.3");
        report(987_005, PATIENT, "INR^PT", "F", "2026-01-03 08:00:00", "2.3");
        report(987_006, OTHER, "X^INR", "F", "2026-01-03 08:00:00", "2.9");
        report(987_007, PATIENT, "X^INR", "F", null, "2.6");
        report(987_008, PATIENT, "X^INR", "C", "2026-01-04 08:00:00", "2.9 corrected");
        report(987_009, PATIENT, "X^INR", "", "2026-01-05 08:00:00", "3.1");
        // This patient has a report with the same number from a laboratory of another kind.
        report(987_010, OTHER, "X^INR", "F", "2026-01-06 08:00:00", "9.1");
        for (var type : List.of("HL7", "CML", "MDS")) route(sql, 987_010, type, PATIENT);

        var found = new ReportedLabResults(queries).read(PATIENT, List.of("inr"));

        // The operation decides what a status means, so nothing is left out here.
        assertThat(found).extracting(ReportedLabResults.Reported::value).containsExactly("2.6", "2.1", "2.4", "2.2", "2.9 corrected", "3.1");
        assertThat(found).extracting(ReportedLabResults.Reported::status).containsExactly("F", "F", "F", "P", "C", "");
        assertThat(found).extracting(ReportedLabResults.Reported::shared).containsOnly(false);
        assertThat(found.get(2)).returns(LocalDateTime.parse("2026-01-02T08:15"), ReportedLabResults.Reported::time)
                .returns("INR", ReportedLabResults.Reported::code).returns("987001", ReportedLabResults.Reported::report).returns("ratio", ReportedLabResults.Reported::unit);
        assertThat(found.getFirst().time()).isNull();
        assertThat(new ReportedLabResults(queries).read(PATIENT, List.of("pt", "INR"))).hasSize(7);
        assertThat(new ReportedLabResults(queries).read(PATIENT, List.of())).isEmpty();
    }

    /** Neither the numbers nor the order of arrival tell which report the laboratory sent last. */
    @Test
    void shouldTellWhenReportsWereSent_whereTheLaboratorySaysIt() {
        var stored = new ReportedLabResults(queries);
        // The last one is not in this format. One is stored in lines, so that the part which is read ends between four letters that belong together.
        for (var message : List.of("MSH|^~\\&|FAKE|LAB|FAKE|FAKE|20260118093015-0500||ORU^R01", "MSH|^~\\&|FAKE|LAB|||202601180930||ORU^R01", "MSH|^~\\&|FAKE|LAB|||20260118||ORU^R01",
                "MSH|^~\\&|FAKE|LAB|||20261818093015", "MSH|^~\\&|FAKE", "FAKE", "", "*")) {
            var bytes = (message + "\r" + "x".repeat(message.length() > 40 ? 5000 : 0)).getBytes(StandardCharsets.UTF_8);
            var encoder = message.contains("|202601180930|") ? Base64.getMimeEncoder(72, new byte[] {'\n'}) : Base64.getEncoder();
            sql.update("INSERT INTO hl7TextMessage (fileUploadCheck_id, message, type, serviceName, created) VALUES (0, ?, 'FAKE', 'FAKE', NOW())", message.equals("*") ? "FAKE*" : encoder.encodeToString(bytes));
        }
        int first = Objects.requireNonNull(sql.queryForObject("SELECT MAX(lab_id) FROM hl7TextMessage", Integer.class)) - 7;
        var all = IntStream.range(first, first + 8).mapToObj(Integer::toString).collect(Collectors.toSet());

        assertThat(stored.messages(all)).containsExactlyInAnyOrderEntriesOf(Map.of(
                Integer.toString(first), ResultVersions.SentTime.of(java.time.OffsetDateTime.parse("2026-01-18T09:30:15-05:00")),
                Integer.toString(first + 1), ResultVersions.SentTime.of(LocalDateTime.parse("2026-01-18T09:30"))));
        assertThat(stored.messages(Set.of())).isEmpty();
        assertThat(stored.messages(Set.of("FAKE"))).isEmpty();
        if (isOntario()) return;

        // The first message shares its number with a report of the other kind.
        sql.update("INSERT INTO hl7_msh (message_id, date_time_of_message) VALUES (987001, '2026-01-18 09:30:15'), (987002, NULL), (987003, '2026-01-17 08:00:00'), (?, '2026-01-16 07:00:00')", first);
        assertThat(stored.reports(Set.of(Integer.toString(first)))).containsExactlyEntriesOf(Map.of(Integer.toString(first), ResultVersions.SentTime.of(LocalDateTime.parse("2026-01-16T07:00"))));
        assertThat(stored.messages(Set.of(Integer.toString(first)))).containsExactlyEntriesOf(Map.of(Integer.toString(first), ResultVersions.SentTime.of(java.time.OffsetDateTime.parse("2026-01-18T09:30:15-05:00"))));
        assertThat(stored.reports(Set.of("987001", "987002", "987004"))).containsExactlyEntriesOf(Map.of("987001", ResultVersions.SentTime.of(LocalDateTime.parse("2026-01-18T09:30:15"))));
    }

    @Test
    void shouldMarkReport_thatIsAlsoInAnotherChart() {
        assumeFalse(isOntario(), "Only British Columbia has these reports");
        report(987_001, PATIENT, "X^INR", "F", "2026-01-02 08:15:00", "2.4");
        report(987_001, OTHER, null, null, null, null);
        report(987_002, PATIENT, "X^INR", "F", "2026-01-03 08:15:00", "2.5");
        sql.update("INSERT INTO hl7_pid (message_id) VALUES (987002)");
        report(987_003, PATIENT, "X^INR", "F", "2026-01-04 08:15:00", "2.6");
        report(987_003, PATIENT, null, null, null, null);
        // Somebody else has a report with the same number, but from a laboratory of another kind.
        report(987_004, PATIENT, "X^INR", "F", "2026-01-05 08:15:00", "2.7");
        for (var type : List.of("HL7", "CML", "MDS")) route(sql, 987_004, type, OTHER);

        assertThat(new ReportedLabResults(queries).read(PATIENT, List.of("INR"))).extracting(ReportedLabResults.Reported::value, ReportedLabResults.Reported::shared)
                .containsExactly(tuple("2.4", true), tuple("2.5", true), tuple("2.6", false), tuple("2.7", false));
    }

    /** A number is only unique together with the kind of laboratory, and in a link together with the name of each table. */
    @Test
    void shouldListAndLinkReports_ofThisPatientOnly() throws Exception {
        var fixture = new OperationFixture();
        var record = new RecordRef("example", 9);
        var context = new OperationContext(fixture.user, "example", PATIENT, null, OperationFixture.TODAY, ZoneId.systemDefault(), record, OperationFixture.RECEIPT);
        try (var chart = new MappedChart(Hl7TextInfo.class, PatientLabRouting.class, LabRequestReportLink.class)) {
            for (int report = 987_401; report <= 987_405; report++) {
                chart.sql.update("INSERT INTO hl7TextInfo (lab_no, discipline, obr_date, report_status, final_result_count) VALUES (?, 'FAKE', '2026-01-05 08:00:00', 'F', 1)", report);
            }
            for (int own : new int[] {987_401, 987_402, 987_403}) route(chart.sql, own, "HL7", PATIENT);
            // The number 987404 is a report of somebody else, and this patient has one of another kind with this number.
            route(chart.sql, 987_404, "HL7", OTHER);
            for (var type : List.of("BCP", "CML", "MDS")) route(chart.sql, 987_404, type, PATIENT);
            route(chart.sql, 987_405, "HL7", OTHER);
            for (var link : List.of(new Object[] {"fakeOther", 3, "fakeReports", 987_401}, new Object[] {"example", 9, "hl7TextMessage", 987_401}, new Object[] {"fakeOther", 9, "hl7TextMessage", 987_402},
                    new Object[] {"example", 9, "fakeReports", 987_403})) {
                chart.sql.update("INSERT INTO labRequestReportLink (request_table, request_id, report_table, report_id) VALUES (?, ?, ?, ?)", link);
            }
            var links = chart.connect(new LabRequestReportLinkDaoImpl());
            var linked = new LinkedReportOperation(fixture.security, chart.connect(new Hl7TextInfoDaoImpl()), links, mock(RecordDirectory.class));
            var link = new RequisitionLinkOperation(fixture.security, chart.connect(new PatientLabRoutingDaoImpl()), links, mock(RecordDirectory.class));

            assertThat(linked.execute(context, Map.of("kind", "labReport")).rows()).extracting(row -> row.get("id"), row -> row.get("linked"))
                    .containsExactly(tuple("987403", false), tuple("987402", false), tuple("987401", true));
            assertThat(OperationFixture.inTransaction(() -> link.execute(context, Map.of("report", "987401", "requested", OperationFixture.TODAY))).rows()).containsExactly(Map.of("id", "987401"));
            for (var foreign : List.of("987404", "987405")) {
                OperationFixture.assertRefused(() -> OperationFixture.inTransaction(() -> link.execute(context, Map.of("report", foreign, "requested", OperationFixture.TODAY))), "reportMissing");
            }
            OperationFixture.assertRefused(() -> OperationFixture.inTransaction(() -> link.execute(context, Map.of("report", "987402", "requested", OperationFixture.TODAY))), "reportLinked");
        }
    }

    @Test
    void shouldReadNothing_whereTheTablesDoNotExist() throws Exception {
        source.getConnection().setCatalog("information_schema");
        assertThat(new ReportedLabResults(queries).read(PATIENT, List.of("INR"))).isEmpty();
    }

    @Test
    void shouldReadBilledServices_ofEveryBillingModule() {
        sql.update("INSERT INTO billing (billing_no, demographic_no, billing_date, status) VALUES (987101, ?, '2020-11-03', 'O'), (987102, ?, '2021-11-03', 'D'), (987103, ?, NULL, 'O'), "
                + "(987104, ?, '2022-11-03', 'O')", PATIENT, PATIENT, PATIENT, OTHER);
        sql.update("INSERT INTO billingdetail (billing_no, service_code, status) VALUES (987101, 'FAK1A', 'O'), (987101, 'FAK2A', 'D'), (987102, 'FAK1A', 'O'), (987103, 'FAK1A', NULL), (987104, 'FAK1A', 'O')");
        var expected = new ArrayList<>(List.of(new Billed("FAK1A", LocalDate.of(2020, 11, 3)), new Billed("FAK1A", null)));
        if (!isOntario()) {
            sql.update("INSERT INTO billingmaster (billing_no, demographic_no, billing_code, service_date, billingstatus) VALUES (987101, ?, 'FAK2A', '20230405', 'S'), "
                    + "(987101, ?, 'FAK2A', '20230406', 'D'), (987101, ?, 'FAK3A', '20230407', 'S'), (987101, ?, 'FAK1A', '00000000', 'S')", PATIENT, PATIENT, PATIENT, PATIENT);
            expected.addAll(List.of(new Billed("FAK2A", LocalDate.of(2023, 4, 5)), new Billed("FAK1A", null)));
        }
        if (isOntario()) {
            sql.update("INSERT INTO billing_on_cheader1 (id, header_id, demographic_no, provider_no, billing_date, status) VALUES (987201, 0, ?, '101', '2024-10-01', 'B'), (987202, 0, ?, '101', '2024-10-02', 'D')",
                    PATIENT, PATIENT);
            sql.update("INSERT INTO billing_on_item (ch1_id, service_code, service_date, status) VALUES (987201, 'FAK1A', '2024-09-30', 'B'), (987201, 'FAK2A', NULL, 'B'), (987201, 'FAK1A', '2024-09-29', 'D'), "
                    + "(987202, 'FAK1A', '2024-10-02', 'B')");
            expected.addAll(List.of(new Billed("FAK1A", LocalDate.of(2024, 9, 30)), new Billed("FAK2A", LocalDate.of(2024, 10, 1))));
        }

        assertThat(expected).as("the schema of a province").hasSizeGreaterThan(2);
        assertThat(new BilledServiceLoader(queries).read(PATIENT, List.of("FAK1A", "FAK2A"))).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(new BilledServiceLoader(queries).read(PATIENT, List.of())).isEmpty();
    }

    private void oldClaim(int number, int patient, String code, String date, String status) {
        sql.update("INSERT INTO billing (billing_no, demographic_no, billing_date, status) VALUES (?, ?, ?, ?)", number, patient, date, status);
        sql.update("INSERT INTO billingdetail (billing_no, service_code, status) VALUES (?, ?, ?)", number, code, status);
    }

    /** The claim has a later day than its item: the day of the service counts. */
    private void newClaim(int number, int patient, String code, String date, String status, String itemStatus) {
        sql.update("INSERT INTO billing_on_cheader1 (id, header_id, demographic_no, provider_no, billing_date, status) VALUES (?, 0, ?, '101', DATE_ADD(?, INTERVAL 2 DAY), ?)", number, patient, date, status);
        sql.update("INSERT INTO billing_on_item (ch1_id, service_code, service_date, status) VALUES (?, ?, ?, ?)", number, code, date, itemStatus);
    }

    private List<Object> fluShots() throws Exception {
        var fixture = new OperationFixture();
        var context = new OperationContext(fixture.user, "example", PATIENT, null, OperationFixture.TODAY, ZoneId.systemDefault(), null, null);
        return new BillingServicesOperation(fixture.security, new BilledServiceLoader(queries)).execute(context, Map.of("codes", List.of("G590A", "G591A")))
                .rows().stream().map(row -> row.get("date")).toList();
    }

    /** The original page reads only the old relations. The page for flu shots still writes there, every other claim of Ontario is in the new ones. */
    @Test
    void shouldFindFluShots_ofOldAndNewClaims() throws Exception {
        assumeTrue(isOntario(), "Only Ontario has the new claims");
        newClaim(987_301, OTHER, "G590A", "2026-12-01", "B", "B");
        newClaim(987_302, PATIENT, "A007A", "2026-12-02", "B", "B");
        assertThat(fluShots()).as("nothing billed for this patient").isEmpty();

        oldClaim(987_303, PATIENT, "G590A", "2025-10-01", "O");
        assertThat(fluShots()).as("only old").containsExactly(LocalDate.of(2025, 10, 1));

        newClaim(987_304, PATIENT, "G590A", "2026-11-01", "D", "B");
        newClaim(987_305, PATIENT, "G591A", "2026-11-02", "B", "D");
        oldClaim(987_306, PATIENT, "G591A", "2026-11-03", "D");
        assertThat(fluShots()).as("deleted claims and items").containsExactly(LocalDate.of(2025, 10, 1));

        newClaim(987_307, PATIENT, "G591A", "2026-10-20", "B", "B");
        assertThat(fluShots()).as("both, the later one first").containsExactly(LocalDate.of(2026, 10, 20), LocalDate.of(2025, 10, 1));

        sql.update("UPDATE billing SET status = 'D' WHERE billing_no = 987303");
        assertThat(fluShots()).as("only new").containsExactly(LocalDate.of(2026, 10, 20));
    }
}
