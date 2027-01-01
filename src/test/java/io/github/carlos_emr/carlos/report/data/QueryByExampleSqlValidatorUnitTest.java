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
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;

import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

@Tag("unit")
@Tag("report")
@Tag("security")
class QueryByExampleSqlValidatorUnitTest {
    private static final Set<String> EXPECTED_SECURITY_SENSITIVE_TABLES = Set.of(
            "appdefinition",
            "appointmentsearch",
            "appuser",
            "casemgmt_note_lock",
            "clinical_program_referral",
            "forminvoice",
            "labmeasurementfilingqueue",
            "legacyidentifierreview",
            "mobile_authorization",
            "mobile_client",
            "mobile_device",
            "mobile_proof",
            "mobile_revocation",
            "native_form_answer",
            "native_form_binding",
            "native_form_delivery",
            "native_form_draft",
            "native_form_instance",
            "native_form_ledger",
            "native_form_note",
            "native_form_release",
            "native_form_revision",
            "native_form_source",
            "rx_submission_receipt",
            "cds_export_attempt",
            "cds_export_event",
            "cds_export_held_patient",
            "cds_export_run",
            "cds_import_admission",
            "cds_import_checkpoint",
            "cds_import_dependency",
            "cds_import_diagnostic",
            "cds_import_event",
            "cds_import_field",
            "cds_import_file",
            "cds_import_file_reference",
            "cds_import_identity",
            "cds_import_lineage",
            "cds_import_patient",
            "cds_import_preparation",
            "cds_import_review",
            "cds_import_run",
            "cds_import_unit",
            "cds_import_upload",
            "cds_laboratory_result",
            "cms_context_log",
            "cms_context_session",
            "dhdr_config",
            "dhdr_consent_override",
            "dhdr_transaction_log",
            "dhdr_viewlet_attempt",
            "emailattachment",
            "emailconfig",
            "emaillog",
            "ereferral_audit_log",
            "ereferral_communication",
            "ereferral_config",
            "ereferral_credential_vault",
            "ereferral_message_log",
            "ereferral_questionnaire_response",
            "ereferral_request",
            "fax_config",
            "fhir_smart_audit_log",
            "fhir_smart_authorization",
            "fhir_smart_client",
            "fhir_smart_config",
            "fhir_smart_jti_replay",
            "fhir_smart_launch_context",
            "fhir_smart_signing_key",
            "hrm_alert_event",
            "hrm_poll_item",
            "hrm_poll_lock",
            "hrm_poll_run",
            "hrm_sftp_config",
            "oceansetting",
            "o19_imported_signature_owner",
            "olis_alert_event",
            "olis_config",
            "olis_consent_override_log",
            "olis_poll_lock",
            "olis_poll_run",
            "olis_provider_poll_state",
            "olis_request_nomenclature",
            "olis_result_nomenclature",
            "olis_transaction_log",
            "oneid_account_link",
            "oneid_account_link_history",
            "oneid_auth_attempt",
            "oneid_browser_grant",
            "oneid_consumed_token_jti",
            "oneid_gateway_transaction_log",
            "oneid_notification_outbox",
            "oneid_profile_config",
            "oneid_security_audit",
            "oneid_security_epoch",
            "oneid_token_cleanup_queue",
            "oneid_uao_authority",
            "oscarcommlocations",
            "oscarjob",
            "oscarkeys",
            "pagemonitor",
            "phone_number_original",
            "professionalspecialists",
            "property",
            "publickeys",
            "report_date",
            "security",
            "securityarchive",
            "securitytoken",
            "serviceaccesstoken",
            "serviceclient",
            "serviceoauthnonce",
            "servicerequesttoken",
            "studylogin");

    private final Properties properties = properties("oscar_mcmaster?useUnicode=true");

    @Test
    @DisplayName("allows one SELECT using application tables, joins, and subqueries")
    void shouldAllowReadOnlyApplicationSelects_whenSchemaIsConfigured() {
        assertThatCode(() -> QueryByExampleSqlValidator.validate(
                "select d.demographic_no from demographic d join provider p on p.provider_no=d.provider_no "
                        + "where exists (select 1 from appointment a where a.demographic_no=d.demographic_no)",
                properties)).doesNotThrowAnyException();
        assertThatCode(() -> QueryByExampleSqlValidator.validate(
                "select * from `oscar_mcmaster`.`demographic`", properties)).doesNotThrowAnyException();
        assertThatCode(() -> QueryByExampleSqlValidator.validate(
                "select count(*), date_format(date_of_birth, '%Y') from demographic", properties))
                .doesNotThrowAnyException();
        assertThatCode(() -> QueryByExampleSqlValidator.validate(
                "select row_number() over (order by demographic_no) from demographic", properties))
                .doesNotThrowAnyException();
        assertThatCode(() -> QueryByExampleSqlValidator.validate(
                "select `into` from demographic", properties)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("does not treat prohibited function names inside string literals as invocations")
    void shouldAllowBlockedFunctionNameInsideLiteral_whenFunctionTextIsQuoted() {
        assertThatCode(() -> QueryByExampleSqlValidator.validate("select 'sleep(1)'", properties))
                .doesNotThrowAnyException();
        assertThatCode(() -> QueryByExampleSqlValidator.validate(
                "select 'update delete create drop' as instruction", properties))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("structurally rejects set-operation SELECTs")
    void shouldRejectSetOperationSelects_whenMultipleQueriesAreCombined() {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "select demographic_no from demographic union select provider_no from provider", properties))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Only one SELECT statement is allowed");
    }

    @Test
    @DisplayName("fails closed when the application schema is not configured")
    void shouldRejectMissingApplicationSchema_whenSchemaIsUnavailable() {
        Properties missing = new Properties();
        Properties blank = properties("   ?useUnicode=true");

        assertThatThrownBy(() -> QueryByExampleSqlValidator.applicationSchema(missing))
                .isInstanceOf(QueryByExampleValidationException.class);
        assertThatThrownBy(() -> QueryByExampleSqlValidator.applicationSchema(blank))
                .isInstanceOf(QueryByExampleValidationException.class);
    }

    @Test
    @DisplayName("rejects over-limit SQL before parsing")
    void shouldRejectOverLimitSql_whenSubmissionIsTooLarge() {
        String sql = "select '" + "x".repeat(QueryByExampleSqlValidator.MAX_SQL_CHARACTERS) + "'";

        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(sql, properties))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("SQL query exceeds the allowed length");
    }

    @ParameterizedTest(name = "rejects: {0}")
    @MethodSource("unsafeQueries")
    @DisplayName("rejects unsafe or out-of-scope SQL")
    void shouldRejectUnsafeQueries(String sql) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(sql, properties))
                .isInstanceOf(QueryByExampleValidationException.class);
    }

    @ParameterizedTest(name = "rejects sensitive table: {0}")
    @MethodSource("securitySensitiveTables")
    @DisplayName("rejects restricted tables holding credentials, keys, sessions or integration settings")
    void shouldRejectSecuritySensitiveTables(String table) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate("select * from " + table, properties))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Queries may not read restricted tables holding credentials, keys, sessions or integration settings");
    }

    @Test
    @DisplayName("keeps the sensitive-table fixture synchronized with the validator policy")
    void shouldMatchSensitiveTableFixture_whenValidatorPolicyChanges() {
        assertThat(QueryByExampleSqlValidator.SECURITY_SENSITIVE_TABLES)
                .containsExactlyInAnyOrderElementsOf(EXPECTED_SECURITY_SENSITIVE_TABLES);
    }

    @Test
    @DisplayName("rejects sensitive tables through qualified, quoted, and nested references")
    void shouldRejectSecuritySensitiveTables_whenReferenceIsObscured() {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "select * from `oscar_mcmaster`.`Security`", properties))
                .isInstanceOf(QueryByExampleValidationException.class);
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "select * from demographic where exists (select 1 from ServiceAccessToken)", properties))
                .isInstanceOf(QueryByExampleValidationException.class);
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "with tokens as (select * from SecurityToken) select * from tokens", properties))
                .isInstanceOf(QueryByExampleValidationException.class);
    }

    @Test
    void shouldExpandImportedStarsInNativeOrder_withoutChangingBindingsOrOtherTables() throws Exception {
        String sql = "SELECT d.*, `v`.*, 'v.*', ? FROM demographic d JOIN carlos.CVCImmunization `v` ON d.demographic_no = v.id";
        String expected = "SELECT d.*, `v`.id, `v`.versionId, `v`.snomedConceptId, `v`.displayName, `v`.picklistName, "
                + "`v`.generic, `v`.prevalence, `v`.parentConceptId, `v`.ispa, 'v.*', ? "
                + "FROM demographic d JOIN carlos.CVCImmunization `v` ON d.demographic_no = v.id";
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql())
                .isEqualTo(expected);
        assertThat(QueryByExampleSqlValidator.validate("SELECT CVCImmunization.* FROM CVCImmunization",
                properties("carlos")).sql()).startsWith("SELECT CVCImmunization.id, CVCImmunization.versionId, ")
                .doesNotContain("*", "import_archived_");
    }

    @Test
    void shouldUseVisibleColumnsInPhysicalOrder_whenTheClinicExtendsTheLiveMappingTable() throws Exception {
        var connection = mock(Connection.class);
        var metadata = columns("id", "oscarName", "clinic`label", "import_archived_old", "cvcSnomedId",
                "IMPORT_ARCHIVED_vendor", "preferCVC");
        when(connection.prepareStatement(anyString())).thenReturn(metadata);

        var query = QueryByExampleSqlValidator.validate("SELECT * FROM CVCMapping", properties);
        assertThat(query.forReport(connection).sql()).isEqualTo(
                "SELECT `id`, `oscarName`, `clinic``label`, `cvcSnomedId`, `preferCVC` FROM CVCMapping");

        var lookup = ArgumentCaptor.forClass(String.class);
        verify(connection).prepareStatement(lookup.capture());
        assertThat(lookup.getValue()).containsIgnoringCase("information_schema.COLUMNS")
                .containsIgnoringCase("INVISIBLE").containsIgnoringCase("ORDER BY ORDINAL_POSITION")
                .containsIgnoringCase("PRIVILEGES").contains("?").doesNotContain("CVCMapping");
        verify(metadata).setQueryTimeout(RptByExampleData.QUERY_TIMEOUT_SECONDS);
        verify(metadata).setString(1, "CVCMapping");
        verify(metadata).setString(2, "CVCMapping");
        verify(metadata).close();
    }

    @Test
    void shouldLookUpEachPhysicalTableOnce_whenATemplateUsesTwoAliasesForTheSameTable() throws Exception {
        var connection = mock(Connection.class);
        var metadata = columns("id", "clinic label", "oscarName", "cvcSnomedId", "preferCVC");
        when(connection.prepareStatement(anyString())).thenReturn(metadata);
        String from = " FROM carlos.`CVCMapping` m JOIN CVCMapping n ON n.id = m.id WHERE m.oscarName = ?";
        var query = QueryByExampleSqlValidator.validateTemplateStatement(
                "SELECT m.*, n.*, 'n.*'" + from, properties("carlos"));

        assertThat(query.forReport(connection).sql()).isEqualTo(
                "SELECT m.`id`, m.`clinic label`, m.`oscarName`, m.`cvcSnomedId`, m.`preferCVC`, "
                        + "n.`id`, n.`clinic label`, n.`oscarName`, n.`cvcSnomedId`, n.`preferCVC`, 'n.*'" + from);
        verify(metadata).setString(1, "CVCMapping");
        verify(metadata).executeQuery();
    }

    @Test
    void shouldDistinguishACommonTableExpressionFromThePhysicalTable_whenBothUseTheSameName() throws Exception {
        var connection = mock(Connection.class);
        String local = "WITH CVCMapping AS (SELECT demographic_no AS patient FROM demographic) "
                + "SELECT * FROM CVCMapping";
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(local, properties("carlos"))
                .forReport(connection).sql()).isEqualTo(local);
        verifyNoInteractions(connection);

        var metadata = columns("id", "oscarName", "clinicType", "cvcSnomedId", "preferCVC");
        when(connection.prepareStatement(anyString())).thenReturn(metadata);
        String from = " FROM CVCMapping c JOIN carlos.CVCMapping m ON c.patient = m.id";
        String prefix = "WITH CVCMapping AS (SELECT demographic_no AS patient FROM demographic) SELECT ";
        var report = QueryByExampleSqlValidator.validateTemplateStatement(prefix + "*" + from, properties("carlos"));
        assertThat(report.forReport(connection).sql()).isEqualTo(prefix
                + "`c`.*, `m`.`id`, `m`.`oscarName`, `m`.`clinicType`, `m`.`cvcSnomedId`, `m`.`preferCVC`" + from);
        verify(metadata).executeQuery();
    }

    @Test
    void shouldPreserveTheOtherTableStar_whenExpandingLiveColumnsAcrossAnOrdinaryJoin() throws Exception {
        var connection = mock(Connection.class);
        var metadata = columns("id", "fdid", "document_no", "doctype", "lab team", "deleted", "attach_date",
                "provider_no", "lab_type", "import_archived_lab_type");
        when(connection.prepareStatement(anyString())).thenReturn(metadata);
        String from = " FROM demographic d LEFT JOIN EFormDocs l ON l.fdid = d.demographic_no";
        var query = QueryByExampleSqlValidator.validate("SELECT *" + from, properties);

        assertThat(query.forReport(connection).sql()).isEqualTo(
                "SELECT `d`.*, `l`.`id`, `l`.`fdid`, `l`.`document_no`, `l`.`doctype`, `l`.`lab team`, "
                        + "`l`.`deleted`, `l`.`attach_date`, `l`.`provider_no`, `l`.`lab_type`" + from);
        verify(metadata).setString(1, "EFormDocs");
    }

    @Test
    void shouldSkipMetadata_whenThereIsNoImportedTableWildcardToReplace() throws Exception {
        var connection = mock(Connection.class);
        // An import adds nothing to clinical_program, and the note password keeps casemgmt_note from being read whole.
        String program = "SELECT p.*, m.oscarName FROM clinical_program p JOIN CVCMapping m ON m.id = p.id";
        for (String sql : List.of(program, "SELECT * FROM casemgmt_note", "SELECT last_name FROM demographic")) {
            assertThat(QueryByExampleSqlValidator.validate(sql, properties).forReport(connection).sql()).isEqualTo(sql);
        }
        for (String sql : List.of(program, "SELECT COUNT(*) FROM EFormDocs", "SELECT COUNT(*) FROM demographic")) {
            assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties)
                    .forReport(connection).sql()).isEqualTo(sql);
        }
        verifyNoInteractions(connection);
    }

    @Test
    void shouldStopInsteadOfUsingThePackagedProjection_whenMetadataFails() throws Exception {
        var connection = mock(Connection.class);
        var metadata = mock(PreparedStatement.class);
        when(connection.prepareStatement(anyString())).thenReturn(metadata);
        var failure = new SQLException("Metadata unavailable");
        when(metadata.executeQuery()).thenThrow(failure);
        var query = QueryByExampleSqlValidator.validateTemplateStatement("SELECT * FROM CVCMapping", properties);

        assertThatThrownBy(() -> query.forReport(connection)).isSameAs(failure);
        verify(metadata).close();
    }

    @Test
    void shouldRefuseAPartialProjection_whenARequiredNativeFieldIsMissing() throws Exception {
        var connection = mock(Connection.class);
        var metadata = columns("id", "oscarName", "cvcSnomedId", "import_archived_preferCVC");
        when(connection.prepareStatement(anyString())).thenReturn(metadata);
        var query = QueryByExampleSqlValidator.validate("SELECT * FROM CVCMapping", properties);

        assertThatThrownBy(() -> query.forReport(connection)).isInstanceOf(QueryByExampleValidationException.class)
                .hasMessageContaining("Incomplete reporting columns for CVCMapping");
    }

    @Test
    void shouldEnforceTheGrowthLimit_whenTheLiveTableIsWiderThanThePackagedSchema() throws Exception {
        var connection = mock(Connection.class);
        var names = new ArrayList<>(List.of("id", "oscarName", "cvcSnomedId", "preferCVC"));
        for (int n = 0; n < 1000; n++) names.add("clinic_" + "x".repeat(50) + n);
        when(connection.prepareStatement(anyString())).thenAnswer(call -> columns(names.toArray(String[]::new)));

        // One very wide table fits, whatever a clinic has added to it.
        assertThat(QueryByExampleSqlValidator.validate("SELECT * FROM CVCMapping", properties)
                .forReport(connection).sql()).hasSizeGreaterThan(60_000).endsWith("999` FROM CVCMapping");
        var query = QueryByExampleSqlValidator.validate("SELECT m.*, m.*, m.* FROM CVCMapping m", properties);
        assertThatThrownBy(() -> query.forReport(connection)).isInstanceOf(QueryByExampleValidationException.class)
                .hasMessageContaining("length limit");
    }

    /** The reporting connection of a database where an import has added columns to the tables that {@code live} names. */
    private static Connection importedDatabase(Map<String, String[]> live) throws SQLException {
        var connection = mock(Connection.class);
        when(connection.prepareStatement(anyString())).thenAnswer(prepare -> {
            String sql = prepare.getArgument(0);
            var statement = mock(PreparedStatement.class);
            if (sql.startsWith("SELECT * FROM `")) {
                String table = sql.substring("SELECT * FROM `".length(), sql.indexOf("` LIMIT 0"));
                if (live.containsKey(table)) {
                    when(statement.executeQuery()).thenThrow(new SQLException("SELECT command denied", "42000", 1143));
                } else {
                    when(statement.executeQuery()).thenReturn(mock(ResultSet.class));
                }
                return statement;
            }
            var name = ArgumentCaptor.forClass(String.class);
            doNothing().when(statement).setString(eq(1), name.capture());
            when(statement.executeQuery()).thenAnswer(run -> columns(live.get(name.getValue())).executeQuery());
            return statement;
        });
        return connection;
    }

    private static final String[] PATIENT = {"demographic_no", "last_name", "import_archived_note", "clinic`s own"};

    @Test
    @DisplayName("writes out the granted columns of any table once the database refuses its star")
    void shouldWriteOutTheGrantedColumns_whenAnImportHasAddedAColumn() throws Exception {
        var connection = importedDatabase(Map.of("demographic", PATIENT));
        String patient = "%1$s`demographic_no`, %1$s`last_name`, %1$s`clinic``s own`";
        for (String[] pair : new String[][] {
                {"SELECT * FROM demographic WHERE sex = ?",
                        "SELECT " + patient.formatted("") + " FROM demographic WHERE sex = ?"},
                {"SELECT DISTINCT D.*, 'd.*', a.notes FROM demographic d JOIN appointment a USING (demographic_no)",
                        "SELECT DISTINCT " + patient.formatted("D.")
                                + ", 'd.*', a.notes FROM demographic d JOIN appointment a USING (demographic_no)"},
                {"SELECT * FROM appointment a, demographic d, (SELECT 1 AS n) x",
                        "SELECT `a`.*, " + patient.formatted("`d`.")
                                + ", `x`.* FROM appointment a, demographic d, (SELECT 1 AS n) x"},
                {"SELECT x.* FROM (SELECT * FROM carlos.demographic) x",
                        "SELECT x.* FROM (SELECT " + patient.formatted("") + " FROM carlos.demographic) x"}}) {
            assertThat(QueryByExampleSqlValidator.validate(pair[0], properties("carlos"))
                    .forReport(connection).sql()).isEqualTo(pair[1]);
            assertThat(QueryByExampleSqlValidator.validateTemplateStatement(pair[0], properties("carlos"))
                    .forReport(connection).sql()).isEqualTo(pair[1]);
        }
    }

    @Test
    @DisplayName("writes out the star of the provider tables without their hidden comments")
    void shouldLeaveOutTheComments_whenAReportTakesEveryColumnOfAProviderTable() throws Exception {
        for (String table : List.of("provider", "providerArchive")) {
            var connection = importedDatabase(Map.of(table, new String[] {"provider_no", "comments", "last_name"}));
            String sql = "SELECT p.*, d.sex FROM demographic d JOIN " + table + " p ON p.provider_no = d.provider_no";
            String columns = sql.replace("p.*", "p.`provider_no`, p.`last_name`");
            assertThat(QueryByExampleSqlValidator.validate(sql, properties).forReport(connection).sql())
                    .isEqualTo(columns);
            assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties).forReport(connection).sql())
                    .isEqualTo(columns);
            assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(
                    "SELECT comments FROM " + table, properties)).hasMessage("Queries may not read hidden columns");
        }
    }

    @Test
    @DisplayName("asks once whether the database allows the star, and then runs the query as written")
    void shouldKeepTheStar_whenNoImportHasAddedAColumn() throws Exception {
        String sql = "SELECT *, d.* FROM Demographic d JOIN Demographic e ON e.demographic_no = d.demographic_no";
        var connection = importedDatabase(Map.of());
        assertThat(QueryByExampleSqlValidator.validate(sql, properties).forReport(connection).sql()).isEqualTo(sql);

        // The probe uses the name in the shipped list, never the text of the query.
        verify(connection).prepareStatement("SELECT * FROM `demographic` LIMIT 0");
        verifyNoMoreInteractions(connection);
    }

    @Test
    @DisplayName("reports a failure of the question itself instead of guessing the answer")
    void shouldStop_whenTheDatabaseCannotSayWhetherTheStarIsAllowed() throws Exception {
        var connection = mock(Connection.class);
        var probe = mock(PreparedStatement.class);
        when(connection.prepareStatement(anyString())).thenReturn(probe);
        var failure = new SQLException("Connection lost", "08S01", 0);
        when(probe.executeQuery()).thenThrow(failure);
        var query = QueryByExampleSqlValidator.validateTemplateStatement("SELECT * FROM demographic", properties);

        assertThatThrownBy(() -> query.forReport(connection)).isSameAs(failure);
        verify(probe).setQueryTimeout(RptByExampleData.QUERY_TIMEOUT_SECONDS);
        verify(probe).close();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT * FROM demographic d JOIN appointment a USING (demographic_no)",
            "SELECT * FROM demographic d NATURAL JOIN appointment a",
            "SELECT * FROM demographic d JOIN appointment d ON 1 = 1",
            "SELECT * FROM demographic d CROSS JOIN (SELECT 1 AS n)",
            "SELECT * FROM (demographic d JOIN appointment a ON a.demographic_no = d.demographic_no) g",
            "SELECT * FROM demographic"
    })
    @DisplayName("leaves a star for the database to refuse when no column list means the same")
    void shouldLeaveTheStar_whenItsColumnsCannotBeWrittenOut(String sql) throws Exception {
        // The last query stands for an account whose columns cannot be read. An empty list is never written.
        var connection = importedDatabase(Map.of("demographic", sql.endsWith("demographic") ? new String[0] : PATIENT));
        assertThat(QueryByExampleSqlValidator.validate(sql, properties).forReport(connection).sql()).isEqualTo(sql);
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties).forReport(connection).sql())
                .isEqualTo(sql);
    }

    @Test
    @DisplayName("does not take a WITH name for the table of that name, whose columns CARLOS knows")
    void shouldLeaveTheStar_whenACommonTableExpressionIsNamedLikeAKnownTable() throws Exception {
        String sql = "WITH rbt_groups AS (SELECT 1 AS demographic_no) "
                + "SELECT * FROM rbt_groups JOIN demographic USING (demographic_no)";
        var connection = importedDatabase(Map.of("demographic", PATIENT));
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties).forReport(connection).sql())
                .isEqualTo(sql);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT n.note_id FROM casemgmt_note n JOIN (SELECT '1234' AS password) x USING (password)",
            "SELECT n.note_id FROM carlos.casemgmt_note n LEFT JOIN (SELECT 1 AS note_id, '1' AS password) x "
                    + "USING (note_id, `PASSWORD`)",
            "SELECT f.id FROM Facility f JOIN (SELECT 'x' AS import_archived_code) x USING (import_archived_code)",
            "SELECT d.last_name FROM demographic d WHERE EXISTS (SELECT 1 FROM (casemgmt_note n "
                    + "JOIN (SELECT '1234' AS password) x USING (password)))"
    })
    @DisplayName("refuses to match a hidden column by name, which the database would allow")
    void shouldRefuseTheQuery_whenAJoinMatchesAHiddenColumn(String sql) {
        assertRefusedByBoth(sql, "Queries may not read hidden columns");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT n.note_id FROM casemgmt_note n NATURAL JOIN (SELECT '1234' AS password) x",
            "SELECT n.note_id FROM casemgmt_note n NATURAL LEFT JOIN (SELECT '1234' AS password) x",
            "SELECT n.note_id FROM (SELECT 1 AS id, '1234' AS password) x NATURAL JOIN casemgmt_note n",
            "SELECT 1 FROM (casemgmt_note n NATURAL JOIN (SELECT '1234' AS password) x)",
            "SELECT 1 FROM demographic d JOIN (casemgmt_note n NATURAL JOIN (SELECT '1' AS password) x) ON 1 = 1",
            "SELECT d.last_name FROM demographic d WHERE EXISTS "
                    + "(SELECT 1 FROM casemgmt_note n NATURAL JOIN (SELECT '1234' AS password) x)"
    })
    @DisplayName("refuses NATURAL JOIN with a list of guesses, which the database would allow")
    void shouldRefuseTheQuery_whenANaturalJoinCanTestAHiddenColumn(String sql) {
        assertRefusedByBoth(sql, "NATURAL JOIN can only join tables. Use JOIN with ON");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "WITH x AS (SELECT '1234' AS password) SELECT n.note_id FROM casemgmt_note n NATURAL JOIN x",
            "SELECT n.note_id FROM casemgmt_note n NATURAL JOIN (SELECT 'password' UNION ALL SELECT '1234') x",
            "SELECT n.note_id FROM casemgmt_note n NATURAL JOIN (VALUES ('password'), ('1234')) x"
    })
    @DisplayName("refuses NATURAL JOIN with the lists of guesses that only a template may write")
    void shouldRefuseTheTemplate_whenANaturalJoinCanTestAHiddenColumn(String sql) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("NATURAL JOIN can only join tables. Use JOIN with ON");
    }

    @Test
    @DisplayName("keeps joins by name between tables and on columns that reports may read")
    void shouldKeepTheJoin_whenItMatchesOnlyReadableColumns() throws Exception {
        for (String sql : List.of("SELECT d.last_name FROM demographic d NATURAL JOIN appointment a",
                "SELECT n.note FROM casemgmt_note n JOIN demographic d USING (demographic_no)",
                "SELECT x.n FROM demographic d JOIN (SELECT demographic_no, COUNT(*) AS n FROM appointment "
                        + "GROUP BY demographic_no) x USING (demographic_no)")) {
            assertThat(QueryByExampleSqlValidator.validate(sql, properties).sql()).isEqualTo(sql);
            assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties).sql()).isEqualTo(sql);
        }
    }

    private static PreparedStatement columns(String... names) throws SQLException {
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        var index = new AtomicInteger(-1);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenAnswer(call -> index.incrementAndGet() < names.length);
        when(rows.getString(1)).thenAnswer(call -> names[index.get()]);
        return statement;
    }

    @Test
    void shouldProjectOnlyNativeFields_whenAForkAddsVaccineMappingAndLabColumns() throws Exception {
        String join = " FROM `CVCMapping` m JOIN carlos.EFormDocs `l` ON m.id = l.id";
        String sql = "SELECT m.*, `l`.*" + join;
        String expected = "SELECT m.id, m.oscarName, m.cvcSnomedId, m.preferCVC, "
                + "`l`.id, `l`.fdid, `l`.document_no, `l`.doctype, `l`.deleted, `l`.attach_date, "
                + "`l`.provider_no, `l`.lab_type" + join;
        assertThat(QueryByExampleSqlValidator.validate(sql, properties("carlos")).sql()).isEqualTo(expected);
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql())
                .isEqualTo(expected);
    }

    @Test
    void shouldKeepTheCommonTableExpressionColumns_whenItShadowsAnImportedTable() throws Exception {
        String sql = "WITH CVCMapping AS (SELECT id FROM CVCMapping) SELECT * FROM CVCMapping";
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql())
                .isEqualTo(sql);
    }

    @Test
    void shouldExpandOnlyThePhysicalTable_whenJoinedToASameNamedCommonTableExpression() throws Exception {
        String with = "WITH CVCMapping AS (SELECT 1 AS id) ";
        String join = " FROM CVCMapping c JOIN carlos.CVCMapping m ON m.id = c.id";
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(
                with + "SELECT c.*, m.*" + join, properties("carlos")).sql())
                .isEqualTo(with + "SELECT c.*, m.id, m.oscarName, m.cvcSnomedId, m.preferCVC" + join);
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(
                with + "SELECT *" + join, properties("carlos")).sql())
                .isEqualTo(with + "SELECT `c`.*, `m`.id, `m`.oscarName, `m`.cvcSnomedId, `m`.preferCVC" + join);
    }

    @Test
    void shouldRetainJoinOrderAndQualifiers_whenAReportSelectsAnUnqualifiedStar() throws Exception {
        String from = " FROM demographic d LEFT JOIN carlos.EFormDocs AS `lab links`"
                + " ON d.demographic_no = `lab links`.fdid INNER JOIN CVCMapping ON CVCMapping.id = `lab links`.id";
        String expected = "SELECT `d`.*, `lab links`.id, `lab links`.fdid, `lab links`.document_no, "
                + "`lab links`.doctype, `lab links`.deleted, `lab links`.attach_date, `lab links`.provider_no, "
                + "`lab links`.lab_type, `CVCMapping`.id, `CVCMapping`.oscarName, `CVCMapping`.cvcSnomedId, "
                + "`CVCMapping`.preferCVC" + from;
        assertThat(QueryByExampleSqlValidator.validate("SELECT *" + from, properties("carlos")).sql())
                .isEqualTo(expected);
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement("SELECT *" + from + " WHERE d.sex = ?",
                properties("carlos")).sql()).isEqualTo(expected + " WHERE d.sex = ?");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT * FROM CVCMapping NATURAL JOIN EFormDocs",
            "SELECT * FROM demographic d JOIN (CVCMapping m JOIN EFormDocs l USING (id)) ON d.demographic_no=l.fdid",
            "SELECT * FROM EFormDocs l CROSS JOIN (SELECT id FROM CVCMapping)",
            "SELECT * FROM EFormDocs l JOIN CVCMapping l ON l.id = 1"
    })
    void shouldRequireAnExplicitProjection_whenJoinColumnsOrSourcesAreAmbiguous(String sql) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class).hasMessageContaining("Qualify the wildcard");
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", " $$ ", " ' ", "\n\n\n", "\n/\n", "\ngo\n"})
    void shouldRefuseARestrictedTable_whenItFollowsTextTheParserMightStopAt(String between) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "SELECT password, user_name" + between + "FROM security", properties))
                .isInstanceOf(QueryByExampleValidationException.class);
    }

    @Test
    void shouldTraverseGroupedJoins_withoutExpandingDerivedTablesOrCoalescedStars() throws Exception {
        String derived = " FROM CVCMapping m JOIN (SELECT id FROM EFormDocs) l ON l.id = m.id";
        assertThat(QueryByExampleSqlValidator.validate("SELECT *" + derived, properties("carlos")).sql())
                .isEqualTo("SELECT `m`.id, `m`.oscarName, `m`.cvcSnomedId, `m`.preferCVC, `l`.*" + derived);
        String group = " FROM (CVCMapping m LEFT JOIN (provider p JOIN demographic d ON p.provider_no = d.provider_no)"
                + " ON m.id = d.demographic_no)";
        assertThat(QueryByExampleSqlValidator.validate("SELECT *" + group, properties("carlos")).sql())
                .isEqualTo("SELECT `m`.id, `m`.oscarName, `m`.cvcSnomedId, `m`.preferCVC, `p`.*, `d`.*" + group);
        String coalesced = " FROM (CVCMapping m JOIN EFormDocs l USING (id))";
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement("SELECT m.*" + coalesced, properties("carlos")).sql())
                .isEqualTo("SELECT m.id, m.oscarName, m.cvcSnomedId, m.preferCVC" + coalesced);
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate("SELECT g.*" + group + " g", properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class).hasMessageContaining("aliased table group");
    }

    @Test
    void shouldPreferTheExactAlias_whenJoinedAliasesDifferOnlyByCase() throws Exception {
        String join = " FROM CVCImmunization v JOIN erefer_attachment V ON V.id=v.id";
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement("SELECT V.*" + join, properties("carlos")).sql())
                .isEqualTo("SELECT V.id, V.demographic_no, V.created, V.archived" + join);
        String ordinary = "SELECT V.* FROM CVCImmunization v JOIN demographic V ON V.demographic_no=v.id";
        assertThat(QueryByExampleSqlValidator.validate(ordinary, properties("carlos")).sql()).isEqualTo(ordinary);
        String nested = "SELECT v.* FROM CVCImmunization v JOIN (demographic d JOIN provider p "
                + "ON d.provider_no=p.provider_no) ON v.id=d.demographic_no";
        assertThat(QueryByExampleSqlValidator.validate(nested, properties("carlos")).sql())
                .startsWith("SELECT v.id, v.versionId, ");
        String derived = "SELECT V.* FROM CVCImmunization v JOIN (SELECT 1 AS id) V ON V.id=v.id";
        assertThat(QueryByExampleSqlValidator.validate(derived, properties("carlos")).sql()).isEqualTo(derived);
        // A parsed, unnamed derived source cannot own a qualified star.
        String anonymous = " FROM CVCMapping m CROSS JOIN (SELECT 1 AS n)";
        assertThat(QueryByExampleSqlValidator.validate("SELECT m.*" + anonymous, properties("carlos")).sql())
                .isEqualTo("SELECT m.id, m.oscarName, m.cvcSnomedId, m.preferCVC" + anonymous);
        assertThat(QueryByExampleSqlValidator.validate("SELECT V.* FROM erefer_attachment v", properties("carlos")).sql())
                .isEqualTo("SELECT V.id, V.demographic_no, V.created, V.archived FROM erefer_attachment v");
    }

    @Test
    void shouldKeepDistinctUnicodeAliases_whenMatchingAnAsciiQualifier() throws Exception {
        // A dotless i is a separate alias, even when the server folds ASCII table names.
        String join = " FROM CVCImmunization `ı` JOIN erefer_attachment i ON i.id=`ı`.id";
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement("SELECT I.*" + join, properties("carlos")).sql())
                .isEqualTo("SELECT I.id, I.demographic_no, I.created, I.archived" + join);
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement("SELECT `ı`.*" + join, properties("carlos")).sql())
                .startsWith("SELECT `ı`.id, `ı`.versionId, ");
    }

    @Test
    void shouldExpandOnlyTheMatchingBlocks_whenTheTemplateUsesNestedAndSetQueries() throws Exception {
        String sql = "SELECT * FROM (SELECT * FROM erefer_attachment WHERE id = ?) x "
                + "UNION ALL SELECT * FROM erefer_attachment WHERE id = ?";
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql())
                .isEqualTo("SELECT * FROM (SELECT id, demographic_no, created, archived FROM erefer_attachment "
                        + "WHERE id = ?) x UNION ALL SELECT id, demographic_no, created, archived "
                        + "FROM erefer_attachment WHERE id = ?");
    }

    @Test
    void shouldExplainTheColumns_whenAJoinWildcardCanCoalesceColumns() {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(
                "SELECT * FROM CVCImmunization c JOIN CVCMapping m USING (id)", properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessageContaining("CVCImmunization (id, versionId, snomedConceptId, displayName, picklistName, "
                        + "generic, prevalence, parentConceptId, ispa)");
    }

    @Test
    void shouldAllowTheFullInputLimit_whenTheValidatorSuppliesTheColumnList() throws Exception {
        String prefix = "SELECT m.* FROM CVCMapping m WHERE m.oscarName = '";
        String sql = prefix + "x".repeat(QueryByExampleSqlValidator.MAX_SQL_CHARACTERS - prefix.length() - 1) + "'";
        String expected = sql.replace("m.*", "m.id, m.oscarName, m.cvcSnomedId, m.preferCVC");
        assertThat(sql).hasSize(QueryByExampleSqlValidator.MAX_SQL_CHARACTERS);
        assertThat(QueryByExampleSqlValidator.validate(sql, properties("carlos")).sql()).isEqualTo(expected);
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql())
                .isEqualTo(expected);
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql + " ", properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class).hasMessage("SQL query exceeds the allowed length");
    }

    @Test
    void shouldRejectUnsupportedAndOversizedStarExpansions_whenPreparingAReport() {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "SELECT * AS fields FROM CVCImmunization", properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class).hasMessageContaining("Name the report columns");
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "SELECT " + "r.*, ".repeat(60) + "1 FROM formRourke2017 r", properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class).hasMessageContaining("length limit");
    }

    private static Stream<String> unsafeQueries() {
        return Stream.of(
                "show tables",
                "describe demographic",
                "explain select * from demographic",
                "update demographic set last_name='x'",
                "select * from demographic; select * from provider",
                "(select demographic_no from demographic union select provider_no from provider)",
                "select * from demographic -- comment",
                "select * from other_database.demographic",
                "select * from o\u017Fcar_mcmaster.demographic",
                "select sleep(1)",
                "select benchmark(1000, md5('x'))",
                "select repeat('x', 2147483647)",
                "select space(2147483647)",
                "select lpad('x', 2147483647, 'x')",
                "select rpad('x', 2147483647, 'x')",
                "select get_lock('qbe', 1)",
                "select release_lock('qbe')",
                "select is_free_lock('qbe')",
                "select load_file('/etc/passwd')",
                "select custom_reporting_udf(demographic_no) from demographic",
                "select oscar_mcmaster.custom_reporting_udf(demographic_no) from demographic",
                "select custom_reporting_udf(demographic_no) over () from demographic",
                "select @query_by_example_variable",
                "select @@version",
                "select next value for report_sequence",
                "select * from demographic for update",
                "select '\\\\' as value from demographic for update",
                "select * from demographic for share",
                "select demographic_no into @number from demographic");
    }

    private static Stream<Arguments> securitySensitiveTables() {
        return EXPECTED_SECURITY_SENSITIVE_TABLES.stream()
                .map(Arguments::of);
    }

    private static Properties properties(String databaseName) {
        Properties properties = new Properties();
        properties.setProperty("db_name", databaseName);
        return properties;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT d.* FROM demographic d WHERE EXISTS (SELECT a.Id FROM consultationRequestsArchive a)",
            "SELECT d.*, c.displayName FROM demographic d JOIN CVCImmunization c ON c.id = d.demographic_no",
            "SELECT COUNT(*) FROM DHIRSubmissionLog",
            "SELECT * FROM form_boolean_value",
            "SELECT sex, COUNT(demographic_no) FROM demographic GROUP BY sex ORDER BY sex LIMIT 10 OFFSET 5",
            "SELECT d.demographic_no FROM demographic d JOIN demographic other USING (demographic_no)",
            "SELECT demographic_no, SUM(demographic_no) OVER report_window FROM demographic "
                    + "WINDOW report_window AS (PARTITION BY sex ORDER BY demographic_no "
                    + "ROWS BETWEEN 1 PRECEDING AND CURRENT ROW)"
    })
    void shouldPreserveSupportedReadOnlySelects_whenValidatingATemplate(String sql) throws Exception {
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql()).isEqualTo(sql);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "SELECT 1 FROM unclassified_reporting_fixture",
            "SELECT import_archived_clinicField FROM consultationRequestsArchive",
            "SELECT c.IMPORT_ARCHIVED_route FROM CVCImmunization c",
            "SELECT d.*, c.import_archived_route FROM demographic d JOIN CVCImmunization c ON c.id = d.demographic_no",
            "SELECT 1 FROM demographic GROUP BY synthetic_forbidden_function(sex)",
            "SELECT 1 FROM demographic ORDER BY synthetic_forbidden_function(sex)",
            "SELECT GROUP_CONCAT(synthetic_forbidden_function(last_name)) FROM demographic",
            "SELECT ROW_NUMBER() OVER (PARTITION BY synthetic_forbidden_function(sex)) FROM demographic",
            "SELECT last_name FROM demographic UNION SELECT last_name FROM provider"
                    + " ORDER BY synthetic_forbidden_function(last_name)"
    })
    void shouldRefuseUnapprovedReferences_whenValidatingATemplate(String sql) {
        java.util.Properties settings = new java.util.Properties();
        settings.setProperty("db_name", "carlos");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> QueryByExampleSqlValidator.validateTemplateStatement(sql, settings))
                .isInstanceOf(QueryByExampleValidationException.class);
    }

    @org.junit.jupiter.api.Test
    void shouldKeepTheSameFunctionRule_whenQueryByExampleGroupsRows() {
        java.util.Properties settings = new java.util.Properties();
        settings.setProperty("db_name", "carlos");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "SELECT 1 FROM demographic GROUP BY synthetic_forbidden_function(sex)", settings))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("The query uses a function outside the allowed set");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "WITH patients AS (SELECT demographic_no, sex FROM demographic) SELECT sex, COUNT(*) FROM patients GROUP BY sex",
            "WITH patients AS (SELECT demographic_no FROM demographic), seen AS (SELECT p.demographic_no FROM patients p"
                    + " JOIN appointment a ON a.demographic_no = p.demographic_no) SELECT COUNT(*) FROM seen",
            "WITH `patients` AS (SELECT demographic_no FROM demographic) SELECT demographic_no FROM patients",
            // Double quotes name an identifier under ANSI_QUOTES; in any other mode the database refuses it.
            "WITH \"patients\" AS (SELECT demographic_no FROM demographic) SELECT demographic_no FROM \"patients\"",
            "WITH p AS (SELECT demographic_no FROM demographic) SELECT demographic_no FROM p",
            "WITH patients AS (SELECT demographic_no FROM demographic) SELECT demographic_no FROM demographic"
                    + " WHERE demographic_no IN (SELECT demographic_no FROM patients)",
            "WITH patients AS (SELECT demographic_no FROM demographic) SELECT demographic_no FROM patients"
                    + " UNION SELECT demographic_no FROM patients",
            "WITH RECURSIVE months (n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM months WHERE n < 12)"
                    + " SELECT n FROM months",
            "SELECT t.n FROM (WITH numbers AS (SELECT demographic_no AS n FROM demographic) SELECT n FROM numbers) t",
            "WITH demographic AS (SELECT provider_no FROM provider) SELECT provider_no FROM demographic",
            // MariaDB runs a WITH clause before VALUES too.
            "WITH patients AS (SELECT demographic_no FROM demographic) VALUES ((SELECT COUNT(*) FROM patients))"
    })
    @DisplayName("accepts a template whose WITH clause reads only reportable tables (#6942)")
    void shouldAcceptTheTemplate_whenItsCommonTableExpressionsReadReportableTables(String sql) throws Exception {
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql()).isEqualTo(sql);
    }

    @Test
    @DisplayName("still refuses a Query by Example statement that begins with a WITH clause")
    void shouldRefuseTheQuery_whenItBeginsWithACommonTableExpression() {
        // Report by Template accepts WITH (#6942); Query by Example keeps its single plain SELECT.
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "with patients as (select demographic_no from demographic) select demographic_no from patients",
                properties))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Only SELECT statements are allowed");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // The restricted table is read in the expression's own query.
            "WITH tokens AS (SELECT * FROM securitytoken) SELECT * FROM tokens",
            // An expression named like the table it reads: without RECURSIVE, that name in its own
            // query is the table.
            "WITH security AS (SELECT * FROM security) SELECT * FROM security",
            "WITH security AS (SELECT user_name FROM security) SELECT user_name FROM security",
            // A later expression is not in scope in an earlier one's query: there, the name is the table.
            "WITH earlier AS (SELECT * FROM security), security AS (SELECT 1 AS x) SELECT * FROM earlier",
            // A qualified name is always a table.
            "WITH security AS (SELECT 1 AS x) SELECT * FROM carlos.security",
            // A name in other letter case is read as a table, not as the expression.
            "WITH securitytoken AS (SELECT 1 AS x) SELECT * FROM SecurityToken",
            // An expression defined in a subquery is not in scope outside it.
            "SELECT * FROM (WITH security AS (SELECT 1 AS x) SELECT x FROM security) t, security",
            // An expression defined in one branch's subquery is not in scope in another subquery.
            "SELECT (SELECT COUNT(*) FROM (WITH security AS (SELECT 1 AS x) SELECT x FROM security) a),"
                    + " (SELECT COUNT(*) FROM security) FROM demographic"
    })
    @DisplayName("checks a table read inside or beside a WITH clause where the database reads it")
    void shouldRefuseTheTemplate_whenACommonTableExpressionHidesARestrictedTable(String sql) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Queries may not read restricted tables holding credentials, keys, sessions or integration settings");
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // A name that is no expression in scope and no reportable table is refused, not skipped.
            "WITH patients AS (SELECT demographic_no FROM demographic) SELECT * FROM Patients",
            "WITH patients AS (SELECT demographic_no FROM patients) SELECT demographic_no FROM patients",
            "WITH early AS (SELECT n FROM later), later AS (SELECT demographic_no AS n FROM demographic)"
                    + " SELECT n FROM early"
    })
    @DisplayName("refuses a name the WITH clause does not define where it is used")
    void shouldRefuseTheTemplate_whenANameIsReadOutsideItsCommonTableExpressionScope(String sql) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Queries may only read tables the reporting account is granted");
    }

    @Test
    @DisplayName("keeps the hidden-column rule for a table read through a WITH clause")
    void shouldRefuseHiddenColumns_whenTheyAreReadThroughACommonTableExpression() {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(
                "WITH notes AS (SELECT note_id, password FROM casemgmt_note) SELECT note_id FROM notes",
                properties("carlos")))
                .hasMessage("Queries may not read hidden columns");
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(
                "WITH notes AS (SELECT * FROM casemgmt_note) SELECT note_id FROM notes", properties("carlos")))
                .hasMessage("Name the columns to read from a table that has hidden columns");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT GROUP_CONCAT(last_name) FROM demographic",
            "SELECT group_concat(DISTINCT last_name, first_name ORDER BY first_name SEPARATOR ';') FROM demographic"
    })
    void shouldPreserveReportGroupConcat_whenUsingReadOnlyExpressions(String sql) throws Exception {
        assertThat(QueryByExampleSqlValidator.validate(sql, properties("carlos")).sql()).isEqualTo(sql);
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql()).isEqualTo(sql);
        assertThat(QueryByExampleSqlValidator.isKnownReadOnlyBuiltin("GROUP_CONCAT")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT carlos.GROUP_CONCAT(last_name) FROM demographic",
            "SELECT `GROUP_CONCAT`(last_name) FROM demographic",
            "SELECT GROUP_CONCAT(synthetic_forbidden_function(last_name)) FROM demographic",
            "SELECT GROUP_CONCAT(last_name ORDER BY synthetic_forbidden_function(first_name)) FROM demographic",
            "SELECT GROUP_CONCAT(last_name SEPARATOR first_name) FROM demographic",
            "SELECT GROUP_CONCAT(last_name SEPARATOR synthetic_forbidden_function(first_name)) FROM demographic",
            "SELECT GROUP_CONCAT(last_name ORDER BY first_name LIMIT 10) FROM demographic"
    })
    void shouldRefuseGroupConcat_whenOutsideTheSupportedReportSyntax(String sql) {
        assertRefusedByBoth(sql, "The query uses a function outside the allowed set");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // MariaDB runs a WITH clause before VALUES: its expressions are checked as on a SELECT.
            "WITH demographic AS (SELECT password FROM security) VALUES ((SELECT last_name FROM demographic LIMIT 1))",
            "SELECT t.x FROM (WITH demographic AS (SELECT password FROM security)"
                    + " VALUES ((SELECT last_name FROM demographic LIMIT 1))) t (x)",
            // MariaDB runs VALUES with an ORDER BY, and a subquery there reads a table like any other.
            "VALUES (1) ORDER BY (SELECT COUNT(*) FROM security)"
    })
    @DisplayName("checks the WITH clause and the ORDER BY of a VALUES list like those of a SELECT")
    void shouldRefuseTheQuery_whenAValuesListReadsARestrictedTable(String sql) {
        assertRefusedByBoth(sql,
                "Queries may not read restricted tables holding credentials, keys, sessions or integration settings");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT t.x FROM (VALUES (1) ORDER BY (SELECT COUNT(*) FROM security)) t (x)",
            "SELECT * FROM (FROM security |> AGGREGATE COUNT(*)) t",
            "SELECT * FROM (FROM demographic |> AGGREGATE COUNT(*)) t"
    })
    @DisplayName("reports the parse failure before checking tables in unsupported derived queries")
    void shouldReportParseFailure_whenTheParserRejectsTheDerivedQuery(String sql) {
        assertRefusedByBoth(sql, "The query could not be parsed as a single SELECT");
    }

    @Test
    @DisplayName("refuses pipe syntax even when the parser accepts it in a WITH clause")
    void shouldRefuseTheQuery_whenItHoldsAPipeSyntaxQuery() {
        assertRefusedByBoth("WITH tokens AS (FROM securitytoken |> AGGREGATE COUNT(*)) SELECT * FROM tokens",
                "The query could not be fully analyzed");
    }

    @ParameterizedTest
    @MethodSource("sameWords")
    @DisplayName("accepts a parsed statement that differs from the text only in how it is written")
    void shouldAcceptTheQuery_whenTheParsedStatementHasTheSameWords(String sql, String parsed) {
        assertThatCode(() -> QueryByExampleSqlValidator.requireSameWords(sql, writtenAs(() -> parsed)))
                .doesNotThrowAnyException();
    }

    private static Stream<Arguments> sameWords() {
        return Stream.of(
                Arguments.of("select a,b\nfrom t where c>=1 ;", "SELECT a, b FROM t WHERE c >= 1"),
                Arguments.of("SELECT count( * ) AS `Dr. Name`, 'It''s' FROM t",
                        "SELECT COUNT(*) AS `Dr. Name`, 'It''s' FROM t"),
                Arguments.of("SELECT ALL a FROM t", "SELECT a FROM t"),
                Arguments.of("SELECT {ts '2026-01-02 10:00:00'}", "SELECT {ts '2026-01-02 10:00:00.0'}"));
    }

    @ParameterizedTest
    @MethodSource("otherWords")
    @DisplayName("refuses a parsed statement that lacks or changes a word of the text")
    void shouldRefuseTheQuery_whenTheParsedStatementHasOtherWords(String sql, String parsed) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.requireSameWords(sql, writtenAs(() -> parsed)))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("The query could not be fully analyzed");
    }

    private static Stream<Arguments> otherWords() {
        return Stream.of(
                Arguments.of("SELECT a, f() FROM t", "SELECT a FROM t"),
                Arguments.of("SELECT a FROM t JOIN other_table", "SELECT a FROM t"),
                Arguments.of("SELECT CONVERT(f(), CHAR) FROM t", "SELECT CONVERT(f, CHAR) FROM t"),
                Arguments.of("SELECT `Dr. Name` FROM t", "SELECT `Dr`.` Name` FROM t"),
                Arguments.of("SELECT 'A  b' FROM t", "SELECT 'A b' FROM t"),
                Arguments.of("SELECT 'A' FROM t", "SELECT 'a' FROM t"),
                Arguments.of("SELECT '1.0' FROM t", "SELECT '1' FROM t"),
                Arguments.of("SELECT COUNT(ALL a) FROM t", "SELECT COUNT(a) FROM t"));
    }

    @Test
    @DisplayName("refuses a statement the parser cannot write back as SQL")
    void shouldRefuseTheQuery_whenTheParsedStatementCannotBeWrittenOut() {
        Select tooLong = writtenAs(() -> {
            throw new StackOverflowError();
        });
        Select incomplete = writtenAs(() -> {
            throw new NullPointerException();
        });
        for (Select parsed : List.of(tooLong, incomplete)) {
            assertThatThrownBy(() -> QueryByExampleSqlValidator.requireSameWords("SELECT a FROM t", parsed))
                    .isInstanceOf(QueryByExampleValidationException.class)
                    .hasMessage("The query could not be fully analyzed");
        }
    }

    private static Select writtenAs(Supplier<String> text) {
        return new PlainSelect() {
            @Override
            public String toString() {
                return text.get();
            }
        };
    }

    @Test
    @DisplayName("refuses a join whose NATURAL the parser leaves out, and accepts the spelling it keeps")
    void shouldRefuseTheQuery_whenTheParserLeavesOutAWord() {
        // With a parser failure as the cause, the dashboard would check a simplified copy and then run this query.
        assertRefusedByBoth("SELECT d.last_name FROM demographic d NATURAL INNER JOIN appointment a",
                "The query could not be fully analyzed");
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(
                "SELECT d.last_name FROM demographic d NATURAL INNER JOIN appointment a", properties("carlos")))
                .hasNoCause();
        assertThatCode(() -> QueryByExampleSqlValidator.validateTemplateStatement(
                "SELECT d.last_name FROM demographic d NATURAL JOIN appointment a", properties("carlos")))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT last_name AS `Dr. Name`, sex AS 'No. 1.5' FROM demographic ORDER BY `Dr. Name`, `No. 1.5`",
            "SELECT last_name \"Nom du médecin\", COUNT( * )  FROM demographic GROUP BY \"10.0.0.1\" ;",
            "select count(*),upper( last_name ), 1+1, now() from demographic",
            "SELECT CONVERT(NOW(), CHAR), CONVERT(last_name USING utf8mb4) FROM demographic",
            "SELECT CONVERT(CONVERT(last_name, BINARY) USING utf8mb4) FROM demographic"
    })
    @DisplayName("runs the text as written, so MariaDB gives every column the same heading")
    void shouldKeepTheText_forEveryColumnHeading(String sql) throws Exception {
        assertThat(QueryByExampleSqlValidator.validate(sql, properties("carlos")).sql()).isEqualTo(sql);
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql()).isEqualTo(sql);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT CONVERT(synthetic_forbidden_function(1), CHAR) FROM demographic",
            "SELECT CONVERT(synthetic_forbidden_function(), CHAR) FROM demographic",
            "SELECT CONVERT(CONVERT(synthetic_forbidden_function(1), CHAR) USING utf8mb4) FROM demographic",
            "SELECT TRY_CONVERT(synthetic_forbidden_function(1), CHAR) FROM demographic",
            "SELECT SAFE_CONVERT(synthetic_forbidden_function(1), CHAR) FROM demographic"
    })
    @DisplayName("checks the function called inside a conversion")
    void shouldRefuseTheFunction_whenAConversionHoldsTheCall(String sql) {
        assertRefusedByBoth(sql, "The query uses a function outside the allowed set");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT note_id FROM casemgmt_note WHERE %s IS UNKNOWN",
            "SELECT note_id FROM casemgmt_note WHERE note LIKE 'x' ESCAPE %s",
            "SELECT JSON_OBJECTAGG(note_id, %s) FROM casemgmt_note",
            "SELECT JSON_ARRAYAGG(note_id ORDER BY %s) FROM casemgmt_note",
            "SELECT HIGH_PRIORITY %s FROM casemgmt_note"
    })
    @DisplayName("checks the parts of a query that the parser's own table finder skips")
    void shouldCheckTheExpression_whereTheLibraryDoesNotLook(String query) throws Exception {
        assertRefusedByBoth(query.formatted("synthetic_forbidden_function(1)"),
                "The query uses a function outside the allowed set");
        assertRefusedByBoth(query.formatted("@@datadir"), "Session and system variables are not allowed");
        assertRefusedByBoth(query.formatted("(SELECT user_name FROM security LIMIT 1)"),
                "Queries may not read restricted tables holding credentials, keys, sessions or integration settings");
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(
                query.formatted("password"), properties("carlos")))
                .hasMessage("Queries may not read hidden columns");
        for (String harmless : List.of("note", "'!'", "UPPER(note)", "(SELECT MAX(last_name) FROM provider)")) {
            String sql = query.formatted(harmless);
            assertThat(QueryByExampleSqlValidator.validate(sql, properties("carlos")).sql()).isEqualTo(sql);
            assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql())
                    .isEqualTo(sql);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT JSON_OBJECTAGG(%s, note_id) FROM casemgmt_note",
            "SELECT note_id FROM casemgmt_note WHERE MATCH(%s) AGAINST ('x')",
            "SELECT 1 FROM (casemgmt_note a JOIN casemgmt_note b USING (%s))"
    })
    @DisplayName("refuses a hidden column where only a column name can stand")
    void shouldRefuseTheHiddenColumn_whereTheLibraryDoesNotLook(String query) throws Exception {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(
                query.formatted("password"), properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Queries may not read hidden columns");
        String sql = query.formatted("note");
        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql()).isEqualTo(sql);
    }

    private static void assertRefusedByBoth(String sql, String message) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage(message);
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage(message);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT * FROM (TABLE security) t",
            "SELECT * FROM (TABLE demographic) AS t",
            "SELECT d.demographic_no FROM demographic d JOIN (table security) s ON 1 = 1",
            "SELECT * FROM ((TABLE security)) t"
    })
    @DisplayName("refuses a TABLE statement in a FROM list, which the parser reads as a table named TABLE")
    void shouldRefuseTheQuery_whenAFromListHoldsATableStatement(String sql) {
        // MySQL runs (TABLE security) t as a derived table that reads security. The parser reads a
        // table named TABLE with the alias security, so no check would see the table it reads.
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("The query could not be fully analyzed");
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("The query could not be fully analyzed");
    }

    @Test
    @DisplayName("reads a quoted or qualified name table as a table, not as a TABLE statement")
    void shouldCheckATableNamedTable_whenItsNameIsQuotedOrQualified() throws Exception {
        for (String sql : new String[] {"SELECT * FROM `table`", "SELECT * FROM carlos.table"}) {
            assertThat(QueryByExampleSqlValidator.validate(sql, properties("carlos")).sql()).isEqualTo(sql);
            assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                    .isInstanceOf(QueryByExampleValidationException.class)
                    .hasMessage("Queries may only read tables the reporting account is granted");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "TABLE security",
            "SELECT d.demographic_no FROM demographic d, LATERAL (SELECT COUNT(*) AS n FROM security) s"
    })
    @DisplayName("checks the table a TABLE statement or a LATERAL subquery reads")
    void shouldRefuseTheQuery_whenATableStatementOrLateralSubqueryReadsARestrictedTable(String sql) {
        String restricted = "Queries may not read restricted tables holding credentials, keys, sessions or integration settings";
        // Report by Template and Query by Example each refuse it; one call per assertion, so each names its entry point.
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage(restricted);
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage(restricted);
    }

    @Test
    @DisplayName("checks a subquery in a GROUPING SETS list")
    void shouldRefuseTheQuery_whenAGroupingSetReadsARestrictedTable() {
        String sql = "SELECT sex FROM demographic GROUP BY GROUPING SETS ((sex), ((SELECT user_name FROM security LIMIT 1)))";

        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Queries may not read restricted tables holding credentials, keys, sessions or integration settings");
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Queries may not read restricted tables holding credentials, keys, sessions or integration settings");
    }

    @Test
    @DisplayName("accepts a LATERAL subquery that reads a reportable table")
    void shouldAcceptTheTemplate_whenALateralSubqueryReadsAReportableTable() throws Exception {
        String sql = "SELECT d.demographic_no FROM demographic d, LATERAL (SELECT COUNT(*) AS n FROM appointment) s";

        assertThat(QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")).sql()).isEqualTo(sql);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "WITH gone AS (DELETE FROM demographic RETURNING demographic_no) SELECT demographic_no FROM gone",
            "WITH changed AS (UPDATE demographic SET last_name = 'FAKE' RETURNING demographic_no)"
                    + " SELECT demographic_no FROM changed"
    })
    @DisplayName("refuses a WITH clause whose expression changes rows instead of reading them")
    void shouldRefuseTheTemplate_whenACommonTableExpressionIsNotASelect(String sql) {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validateTemplateStatement(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Only SELECT statements are allowed");
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(sql, properties("carlos")))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessage("Only SELECT statements are allowed");
    }

    @org.junit.jupiter.api.Test
    void shouldRequireExplicitColumnsAcrossTheStatement_whenAnyTableHasHiddenColumns() {
        java.util.Properties settings = new java.util.Properties();
        settings.setProperty("db_name", "carlos");
        String sql = "SELECT d.* FROM demographic d WHERE EXISTS (SELECT n.note_id FROM casemgmt_note n"
                + " WHERE n.demographic_no = d.demographic_no)";
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> QueryByExampleSqlValidator.validateTemplateStatement(sql, settings))
                .hasMessage("Name the columns to read from a table that has hidden columns");
    }
}
