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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao;
import io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceCatalogue;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceCatalogue.Disposition;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsFormSources;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The one reviewed grouping registry agrees with the source catalogue and the pinned contract. */
@Tag("unit")
@Tag("cds-export")
class CdsExportDataSummaryRegistryUnitTest {
    private static final Set<String> CDS_REPORT_CLASSES =
            Set.of(
                    "Diagnostic Imaging Report",
                    "Diagnostic Test Report",
                    "Cardio Respiratory Report",
                    "Medical Records Report",
                    "Consultant Report",
                    "Lab Report",
                    "Other Letter");

    private static final Set<String> KEYLESS =
            Set.of("mdsNTE", "mdsOBR", "mdsOBX", "mdsPID", "mdsPV1", "mdsZMC", "mdsZMN", "mdsZRG");

    @Test
    void shouldRejectAPinnedParent_whenItsChildWouldUseAnotherSnapshot() {
        var link = new CdsFormSources.Join("frozen", List.of("parent_id"), List.of("id"), null, null);
        var child = new CdsFormSources.Child("details", List.of(link), null, null, null);
        assertThatThrownBy(() -> new CdsFormSources(1, "frozen", List.of("frozen"), List.of(child),
                Map.of(), Map.of(), "created", "edited")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectAmbiguousOrUnsafeColumns_whenReadingThePhysicalInventory() {
        var link = new CdsFormSources.Join("visits", List.of("parent_id"), List.of("id"), "kind", "one");
        assertThatThrownBy(() -> new CdsFormSources.Child("notes", List.of(link, link), null, null, "patient"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CdsFormSources.Child("notes", List.of(link), "created, extra", null, "patient"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CdsFormSources(1, "visits", List.of("visits"), List.of(),
                Map.of(), Map.of("unreviewed", List.of("key")), "created", "edited"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldDetermineChildTables_fromAllRegisteredFormLinks() {
        for (var root : CdsExportDataSummaryRegistry.FORMS) {
            assertThat(CdsExportDataSummaryRegistry.formRoot(root)).isTrue();
            var children = CdsExportDataSummaryRegistry.formChildren(root);
            for (var table : CdsExportDataSummaryRegistry.tables()) {
                var rule = CdsExportDataSummaryRegistry.rule(table);
                assertThat(children.contains(table)).isEqualTo(rule.links().stream().anyMatch(link -> root.equals(link.parent())));
            }
        }
    }

    @Test
    void shouldRegisterExactlyTheDocumentTables_ofTheSourceCatalogue() {
        var catalogue = CdsExportSourceCatalogue.current();
        assertThat(CdsExportDataSummaryRegistry.tables())
                .containsExactlyInAnyOrderElementsOf(catalogue.tables(Disposition.DOCUMENT));
        // Personal Invoice joins the existing patient-owned, revisioned encounter forms, and so do
        // the revisions, answers and notes of the native forms.
        // 97 records of current features (including clinical_program_referral and the archived
        // consultation request versions and their extensions), 23 legacy tables of older releases
        // and admissions with a narrative.
        assertThat(catalogue.tables(Disposition.DOCUMENT)).hasSize(128);
        assertThat(catalogue.tables(Disposition.LISTED)).hasSize(37);
        assertThat(catalogue.required(Set.of(CdsCategory.REPORTS)))
                .containsAll(catalogue.tables(Disposition.DOCUMENT));
        // LaboratoryResults captures the legacy-format laboratory report tables too, for a job
        // that selects it without Reports (owner decision 2026-11-14); no other category
        // captures a data-summary table.
        for (var category : CdsCategory.values())
            if (category != CdsCategory.REPORTS && category != CdsCategory.LABORATORY_RESULTS)
                assertThat(catalogue.required(Set.of(category)))
                        .doesNotContainAnyElementsOf(catalogue.tables(Disposition.DOCUMENT));
        var laboratory = new java.util.TreeSet<>(catalogue.required(Set.of(CdsCategory.LABORATORY_RESULTS)));
        laboratory.retainAll(catalogue.tables(Disposition.DOCUMENT));
        assertThat(laboratory).hasSize(19);
        for (String table : laboratory)
            assertThat(CdsExportLegacyLaboratoryReports.KINDS)
                    .as(table)
                    .contains(CdsExportDataSummaryRegistry.rule(table).kind());
        assertThatThrownBy(() -> CdsExportDataSummaryRegistry.rule("allergies"))
                .hasMessage("CDS_EXPORT_DATA_SUMMARY_TABLE_UNREGISTERED");
    }

    @Test
    void shouldCoverImportedInvoicesAndBothAntenatalChildren_inBothProvinceContracts() {
        var catalogue = CdsExportSourceCatalogue.current();
        for (var profile : catalogue.profiles()) {
            assertThat(profile.tables()).as(profile.name()).containsKeys(
                    "formInvoice", "formBCAR2020", "formBCAR2020Data", "formBCAR2020Text");
        }
        // The package may be absent, the Flyway history tables may not. Never silently
        // treat a lost table as a valid provincial difference while reading a chart.
        var validator = new CdsExportSourceSchemaValidator();
        for (String table : List.of("formInvoice", "formBCAR2020", "formBCAR2020Data", "formBCAR2020Text")) {
            var absent = new CdsExportTableSchemaDto(table, CdsExportDataSummaryReadDao.ABSENT,
                    List.of(), List.of());
            var expected = columns(catalogue, table);
            assertThatThrownBy(() -> validator.verify(table, absent, expected))
                    .isInstanceOf(java.io.IOException.class)
                    .hasMessage("CDS_EXPORT_SOURCE_SCHEMA_REQUIRES_REVIEW");
        }
        assertThat(catalogue.patientScopes().get("formInvoice")).containsExactly("demographic_no");
        var invoice = CdsExportDataSummaryRegistry.rule("formInvoice");
        assertThat(invoice.root()).isTrue();
        assertThat(invoice.revisioned()).isTrue();
        var plan = CdsExportDataSummaryReadDao.plan("formInvoice");
        assertThat(plan.keys()).containsExactly("ID");
        assertThat(plan.columns()).hasSize(21).contains("amountBilled", "date_service", "signature");
        for (String table : List.of("formBCAR2020Data", "formBCAR2020Text")) {
            assertThat(CdsExportDataSummaryRegistry.rule(table).links())
                    .extracting(CdsExportDataSummaryRegistry.Link::parent)
                    .containsExactly("formBCAR2020");
        }
    }

    @Test
    void shouldRejectAnIncompleteDiscriminator_forNotesOnAFormRevision() {
        var child = List.of("demographic_no", "form_id");
        var parent = List.of("demographic_no", "ID");
        assertThatThrownBy(() -> new CdsExportDataSummaryRegistry.Link(
                        "formRourke2017", child, parent, "form_class", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_EXPORT_DATA_SUMMARY_LINK_INVALID");
        assertThatThrownBy(() -> new CdsExportDataSummaryRegistry.Link(
                        "formRourke2017", child, parent, null, "Rourke2017"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_EXPORT_DATA_SUMMARY_LINK_INVALID");
    }

    @Test
    void shouldRejectEmptyOrMismatchedKeys_whenLinkingAnswersToAFormRevision() {
        assertThatThrownBy(() -> new CdsExportDataSummaryRegistry.Link(
                        "formBCAR2020", List.of(), List.of(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_EXPORT_DATA_SUMMARY_LINK_INVALID");
        var childKeys = List.of("form_id", "page_no");
        var parentKeys = List.of("id");
        assertThatThrownBy(() -> new CdsExportDataSummaryRegistry.Link(
                        "formBCAR2020", childKeys, parentKeys, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_EXPORT_DATA_SUMMARY_LINK_INVALID");
    }

    @Test
    void shouldRejectRevisionGrouping_forNonRevisionedRootsAndChildRows() {
        assertInvalidGrouping(CdsExportDataSummaryRegistry.rule("formInvoice"), false, "invoiceRef");
        assertInvalidGrouping(CdsExportDataSummaryRegistry.rule("formBCAR2020Data"), true, "form_id");
    }

    private static void assertInvalidGrouping(CdsExportDataSummaryRegistry.Rule base, boolean revisioned, String group) {
        var table = base.table();
        var kind = base.kind();
        var links = base.links();
        var event = base.event();
        var binaries = base.binaries();
        assertThatThrownBy(() -> new CdsExportDataSummaryRegistry.Rule(
                        table, kind, revisioned, links, event, binaries, group))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_EXPORT_DATA_SUMMARY_RULE_INVALID");
    }

    @Test
    void shouldReadEveryDocumentTable_throughAPatientScopeAndARowIdentity() {
        for (String table : CdsExportDataSummaryRegistry.tables()) {
            assertThat(CdsExportDataSummaryReadDao.linked(table)).as(table).isTrue();
            var plan = CdsExportDataSummaryReadDao.plan(table);
            // Only the reviewed keyless MDS segments are read by position; they are never roots.
            assertThat(plan.keyless()).as(table).isEqualTo(KEYLESS.contains(table));
            if (plan.keyless())
                assertThat(CdsExportDataSummaryRegistry.rule(table).root()).as(table).isFalse();
            var physical = CdsExportSourceCatalogue.current().physical(table).orElseThrow();
            assertThat(plan.columns())
                    .as(table)
                    .containsExactlyElementsOf(
                            physical.columns().stream()
                                    .map(CdsExportTableSchemaDto.Column::name)
                                    .toList());
            // Every record root has one integer identity, so its record identity is stable.
            if (CdsExportDataSummaryRegistry.rule(table).root())
                assertThat(plan.numericIdentity()).as(table).isTrue();
        }
        assertThat(CdsExportDataSummaryReadDao.plan("native_form_note").keys())
                .containsExactly("form_class", "demographic_no", "form_id", "note_key");
        assertThat(CdsExportDataSummaryReadDao.plan("form_boolean_value").keys())
                .containsExactly("form_name", "form_id", "field_name");
        assertThat(CdsExportDataSummaryReadDao.plan("formBCAR2020Data").keys())
                .containsExactly("form_id", "page_no", "field");
        assertThat(CdsExportDataSummaryReadDao.plan("client_image").binary())
                .containsExactly("contents");
        assertThatThrownBy(() -> CdsExportDataSummaryReadDao.plan("drugs"))
                .hasMessage("CDS_EXPORT_DATA_SUMMARY_TABLE_UNKNOWN");
    }

    @Test
    void shouldNameOnlyColumnsOfThePinnedContract_inEveryLinkDateAndBinaryRule() {
        var catalogue = CdsExportSourceCatalogue.current();
        for (String table : CdsExportDataSummaryRegistry.tables()) {
            var rule = CdsExportDataSummaryRegistry.rule(table);
            var columns = columns(catalogue, table);
            if (rule.event() != null) {
                assertThat(columns).as(table).contains(rule.event().dateColumn());
                if (rule.event().timeColumn() != null)
                    assertThat(columns).as(table).contains(rule.event().timeColumn());
            }
            var plan = CdsExportDataSummaryReadDao.plan(table);
            assertThat(plan.binary()).as(table).containsAll(rule.binaries().keySet());
            var order = List.copyOf(CdsExportDataSummaryRegistry.tables());
            for (var link : rule.links()) {
                // A parent is a root or a child registered earlier, so the planner has placed every
                // parent row before it places this table's rows.
                assertThat(order.indexOf(link.parent())).as(table).isBetween(0, order.indexOf(table) - 1);
                assertThat(columns).as(table).containsAll(link.childColumns());
                if (link.constantColumn() != null)
                    assertThat(columns).as(table).contains(link.constantColumn());
                assertThat(columns(catalogue, link.parent()))
                        .as(link.parent())
                        .containsAll(link.parentColumns());
            }
            if (rule.revisioned())
                assertThat(rule.kind())
                        .isIn(
                                CdsExportDataSummaryRegistry.Kind.ENCOUNTER_FORM,
                                CdsExportDataSummaryRegistry.Kind.LEGACY_ENCOUNTER,
                                CdsExportDataSummaryRegistry.Kind.IMMUNIZATION_SCHEDULE,
                                CdsExportDataSummaryRegistry.Kind.CONSULTATION_REQUEST_VERSION);
            // A revision group is a stored column of the root (the archived versions of a request).
            if (rule.revisionGroup() != null)
                assertThat(columns).as(table).contains(rule.revisionGroup());
        }
    }

    @Test
    void shouldGroupEveryLegacyTable_intoTheRecordItsChartShows() {
        var catalogue = CdsExportSourceCatalogue.current();
        for (String table : List.of("eChart", "immunizations"))
            assertThat(CdsExportDataSummaryRegistry.rule(table).revisioned()).as(table).isTrue();
        assertThat(CdsExportDataSummaryRegistry.rule("relationships").root()).isTrue();
        // A relationship belongs to the chart that shows it; the related patient's chart shows
        // its own inverse row.
        assertThat(catalogue.patientScopes().get("relationships")).containsExactly("demographic_no");
        for (String table : List.of("mdsPID", "mdsPV1", "mdsOBR", "mdsOBX", "mdsNTE", "mdsZMC", "mdsZMN", "mdsZRG"))
            assertThat(CdsExportDataSummaryRegistry.rule(table).links())
                    .extracting(CdsExportDataSummaryRegistry.Link::parent)
                    .as(table)
                    .containsExactly("mdsMSH");
        assertThat(CdsExportDataSummaryRegistry.rule("hl7_obx").links().getFirst().parent()).isEqualTo("hl7_obr");
        assertThat(CdsExportDataSummaryRegistry.rule("hl7_obr").links().getFirst().parent()).isEqualTo("hl7_pid");
        assertThat(CdsExportDataSummaryRegistry.rule("hl7_pid").links().getFirst().parent()).isEqualTo("hl7_message");
        assertThat(CdsExportDataSummaryRegistry.rule("labTestResults").links().getFirst().parent())
                .isEqualTo("labPatientPhysicianInfo");
        // The legacy copies of the patient number decide nothing: a report's chart is its route.
        for (String table : List.of("mdsMSH", "hl7_link", "labPatientPhysicianInfo", "hl7_message"))
            assertThat(catalogue.patientScopes()).as(table).doesNotContainKey(table);
        for (String table : CdsExportDataSummaryRegistry.tables())
            assertThat(CdsExportDataSummaryReadDao.linked(table)).as(table).isTrue();
        // Admissions are records only when they hold a narrative or a discharge reason.
        assertThat(catalogue.tables().get("admission")).isEqualTo(Disposition.DOCUMENT);
        assertThat(catalogue.clinicalRemainders().get("admission"))
                .containsExactly("admission_notes", "discharge_notes", "radioDischargeReason");
        assertThat(CdsExportDataSummaryRegistry.rule("admission").kind())
                .isEqualTo(CdsExportDataSummaryRegistry.Kind.PROGRAM_ADMISSION);
        assertThat(CdsExportDataSummaryRegistry.Kind.MDS_LAB_REPORT.reportClass()).isEqualTo("Lab Report");
        assertThat(catalogue.tables(Disposition.REQUIRE_EMPTY))
                .doesNotContainAnyElementsOf(CdsExportDataSummaryRegistry.tables());
    }

    @Test
    void shouldNeverReadAKeylessSegmentByByteRange_forTheReviewedMdsSegments() {
        // A keyless legacy segment is read whole and inline; a value never needs a byte range.
        var plan = CdsExportDataSummaryReadDao.plan("mdsOBX");
        assertThat(plan.keys()).isEmpty();
        assertThat(plan.numericIdentity()).isFalse();
        assertThat(plan.binary()).isEmpty();
        assertThatThrownBy(
                        () ->
                                new CdsExportDataSummaryReadDao()
                                        .chunk(plan, 1, List.of(1L), "observationValue", 0, 1))
                .hasMessage("CDS_EXPORT_NATIVE_SOURCE_INVALID");
    }

    @Test
    void shouldGiveEveryKind_aCdsReportClassAndASubClassWithinSixtyCharacters() {
        for (var kind : CdsExportDataSummaryRegistry.Kind.values()) {
            assertThat(CDS_REPORT_CLASSES).contains(kind.reportClass());
            assertThat(kind.label()).isNotBlank();
        }
        for (String table : CdsExportDataSummaryRegistry.tables()) {
            var rule = CdsExportDataSummaryRegistry.rule(table);
            var revision =
                    new CdsExportDataSummaryPlanner.Group(
                            rule.kind(), table, "1", java.util.List.of(), 20_000, 20_000, null, false);
            var detached =
                    new CdsExportDataSummaryPlanner.Group(
                            rule.kind(), table, "1", java.util.List.of(), 0, 0, null, true);
            assertThat(revision.subClass().length()).as(table).isLessThanOrEqualTo(60);
            assertThat(detached.subClass().length()).as(table).isLessThanOrEqualTo(60);
        }
    }

    @Test
    void shouldRefuseNoRowCount_forADataSummaryTable() throws Exception {
        var reader =
                new CdsExportDataSummarySourceReader(
                        org.mockito.Mockito.mock(CdsExportDataSummaryReadDao.class),
                        CdsExportDataSummaryReadDao.plan("formRourke2009"));
        // Past the former 100,000 rows, the former 400,000 fields (1,227 columns a row) and any
        // field bound a caller states: none of them holds a chart any more.
        reader.requireCapacity(100_001, 100_000_000);
        reader.requireCapacity(400, 100_000_000);
        reader.requireCapacity(5_000_000, 1);
        assertThatThrownBy(() -> reader.requireCapacity(-1, 100_000_000))
                .hasMessage("CDS_EXPORT_CAPTURE_COUNT_INVALID");
        assertThat(reader.categories()).containsExactly(CdsCategory.REPORTS);
    }

    private static Set<String> columns(CdsExportSourceCatalogue.Snapshot catalogue, String table) {
        var result = new HashSet<String>();
        catalogue.physical(table).orElseThrow().columns().forEach(column -> result.add(column.name()));
        return result;
    }
}
