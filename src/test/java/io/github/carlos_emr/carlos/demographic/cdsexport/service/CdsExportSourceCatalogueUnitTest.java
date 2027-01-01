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

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.demographic.cds.contract.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.command.CdsExportCommand;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.transaction.PlatformTransactionManager;

@Tag("unit")
@Tag("cds-export")
class CdsExportSourceCatalogueUnitTest {
    private final CdsExportSourceCatalogueDao source = mock(CdsExportSourceCatalogueDao.class);
    private final CdsExportSourceCatalogueReader reader =
            new CdsExportSourceCatalogueReader(source);

    private CdsExportCommand command(Set<CdsCategory> categories) {
        return new CdsExportCommand(
                "test",
                "999998",
                null,
                CdsLogicalProfile.ONTARIO_MD_5_2,
                CdsExportCommand.Selection.SELECTED_PATIENTS,
                List.of(),
                List.of(27),
                categories,
                "recipient",
                "audit");
    }

    @Test
    void shouldBindEveryRuling_toTheExactShippedOntarioAndBcPhysicalContracts() throws Exception {
        var catalogue = CdsExportSourceCatalogue.current();
        assertThat(catalogue.tables()).hasSize(583);
        assertThat(catalogue.profiles())
                .extracting(profile -> profile.tables().size())
                .containsExactly(533, 524);
        assertThat(catalogue.tables().get("LegacyIdentifierReview"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.OPERATIONAL);
        assertThat(catalogue.tables().get("form_hsfo2_visit"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.LISTED);
        for (var profile : catalogue.profiles()) {
            assertThat(profile.tables().get("form_hsfo2_visit").columns())
                    .filteredOn(column -> column.name().equals("A1C"))
                    .singleElement()
                    .satisfies(column -> assertThat(column.type()).isEqualTo("double"));
        }
        for (String table : List.of("mobile_authorization", "mobile_client", "mobile_device", "mobile_proof",
                "mobile_revocation", "oneid_profile_config", "oneid_browser_grant",
                "dhdr_config", "dhdr_transaction_log", "cms_context_session",
                "hrm_sftp_config", "hrm_poll_lock", "hrm_poll_run", "hrm_poll_item", "hrm_alert_event",
                "olis_config", "olis_provider_poll_state", "olis_poll_lock", "olis_poll_run",
                "olis_transaction_log", "olis_consent_override_log", "olis_alert_event",
                "fhir_smart_config", "fhir_smart_audit_log",
                "fhir_smart_client", "fhir_smart_launch_context", "fhir_smart_authorization",
                "fhir_smart_jti_replay", "fhir_smart_signing_key",
                "ereferral_config", "ereferral_credential_vault", "ereferral_message_log", "ereferral_audit_log")) {
            assertThat(catalogue.tables().get(table)).isEqualTo(CdsExportSourceCatalogue.Disposition.OPERATIONAL);
        }
        // The referral, its messages and its questionnaire answers are chart content.
        for (String table : List.of("ereferral_request", "ereferral_communication", "ereferral_questionnaire_response")) {
            assertThat(catalogue.tables().get(table)).isEqualTo(CdsExportSourceCatalogue.Disposition.DOCUMENT);
            assertThat(catalogue.required(Set.of(CdsCategory.REPORTS))).contains(table);
        }
        assertThat(catalogue.patientScopes().get("ereferral_request")).containsExactly("demographic_no");
        // A saved revision holds the clinical content of a form; the other tables of the store only serve it.
        for (String table : List.of("native_form_revision", "native_form_answer")) {
            assertThat(catalogue.tables().get(table)).isEqualTo(CdsExportSourceCatalogue.Disposition.DOCUMENT);
            assertThat(catalogue.required(Set.of(CdsCategory.REPORTS))).contains(table);
            assertThat(catalogue.patientScopes().get(table)).containsExactly("demographic_no");
        }
        for (String table : List.of("native_form_instance", "native_form_draft", "native_form_delivery", "native_form_binding")) {
            assertThat(catalogue.tables().get(table)).isEqualTo(CdsExportSourceCatalogue.Disposition.OPERATIONAL);
        }
        for (String table : List.of("native_form_source", "native_form_release")) {
            assertThat(catalogue.tables().get(table)).isEqualTo(CdsExportSourceCatalogue.Disposition.REFERENCE);
        }
        for (String table : List.of("olis_request_nomenclature", "olis_result_nomenclature")) {
            assertThat(catalogue.tables().get(table)).isEqualTo(CdsExportSourceCatalogue.Disposition.REFERENCE);
        }
        assertThat(catalogue.tables())
                .containsEntry("formInvoice", CdsExportSourceCatalogue.Disposition.DOCUMENT)
                .containsEntry("native_form_ledger", CdsExportSourceCatalogue.Disposition.OPERATIONAL)
                .containsEntry("native_form_note", CdsExportSourceCatalogue.Disposition.DOCUMENT)
                .containsEntry("AppointmentSearch", CdsExportSourceCatalogue.Disposition.OPERATIONAL)
                .containsEntry("chartspace_layout", CdsExportSourceCatalogue.Disposition.OPERATIONAL)
                .containsEntry("phone_number_original", CdsExportSourceCatalogue.Disposition.OPERATIONAL)
                .containsEntry("program_info", CdsExportSourceCatalogue.Disposition.REFERENCE);
        assertThat(catalogue.tables().get("labMeasurementFilingQueue"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.OPERATIONAL);
        assertThat(catalogue.tables().get("eChart"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.DOCUMENT);
        assertThat(catalogue.tables().get("allergies"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.MAPPED_SOURCE);
        assertThat(catalogue.tables().get("provider_facility"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.OPERATIONAL);
        assertThat(catalogue.tables().get("billing_filename_import"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.OPERATIONAL);
        assertThat(
                        new CdsExportSourceSchemaValidator()
                                .verify(catalogue.scope(), Set.of("catalogueSha256")))
                .matches("[0-9a-f]{64}");
        assertThatThrownBy(() -> catalogue.tables().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> catalogue.profiles().getFirst().tables().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void
            shouldKeepTheReaderRecipeIndependentOfTheCurrentlyRegisteredBeanList_forSourceCatalogueContract() {
        var catalogue = CdsExportSourceCatalogue.current();
        var installed = new ArrayList<CdsExportNativeSourceReader>();
        installed.add(reader);
        for (String table : catalogue.required(Set.of(CdsCategory.DEMOGRAPHICS))) {
            var candidate = mock(CdsExportNativeSourceReader.class);
            when(candidate.table()).thenReturn(table);
            when(candidate.categories()).thenReturn(Set.of(CdsCategory.DEMOGRAPHICS));
            when(candidate.supportedCategories()).thenReturn(Set.of(CdsCategory.DEMOGRAPHICS));
            when(candidate.forRequest(any())).thenReturn(candidate);
            when(candidate.requiredTables()).thenReturn(Set.of());
            installed.add(candidate);
        }
        var service =
                new CdsExportNativeCaptureService(
                        installed,
                        mock(CdsExportStagingFactory.class),
                        mock(CdsExportRunDao.class),
                        mock(PlatformTransactionManager.class));
        var required = service.requiredTables(command(Set.of(CdsCategory.DEMOGRAPHICS)));
        assertThat(required)
                .contains("clinical_source_catalogue", "demographic", "provider", "demographiccust")
                .doesNotContain("drugs", "cds_laboratory_result");
        installed.removeIf(candidate -> candidate.table().equals("demographiccust"));
        var incomplete =
                new CdsExportNativeCaptureService(
                        installed,
                        mock(CdsExportStagingFactory.class),
                        mock(CdsExportRunDao.class),
                        mock(PlatformTransactionManager.class));
        assertThatThrownBy(
                        () -> incomplete.requiredTables(command(Set.of(CdsCategory.DEMOGRAPHICS))))
                .hasMessage("CDS_EXPORT_CAPTURE_DEPENDENCY_MISSING");
        verifyNoInteractions(source);
    }

    @Test
    void shouldScopeUnmappedPatientRecords_withoutApprovingTheirClinicalContent() {
        var catalogue = CdsExportSourceCatalogue.current();
        // Encounter forms are now exported as data summaries (decision 6) and keep their scope.
        assertThat(catalogue.patientScopes().get("form2MinWalk")).containsExactly("demographic_no");
        assertThat(catalogue.patientScopes().get("formInvoice")).containsExactly("demographic_no");
        assertThat(catalogue.patientScopes().get("native_form_note")).containsExactly("demographic_no");
        assertThat(catalogue.patientScopes()).doesNotContainKey("native_form_ledger");
        assertThat(catalogue.required(Set.of(CdsCategory.REPORTS)))
                .contains("formInvoice", "native_form_note")
                .doesNotContain("native_form_ledger");
        assertThat(catalogue.tables().get("form2MinWalk"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.DOCUMENT);
        // The Disease Registry is now exported as ProblemList; the legacy pre-prevention
        // immunization schedule is exported as a data summary.
        assertThat(catalogue.patientScopes().get("dxresearch")).isNull();
        assertThat(catalogue.tables().get("dxresearch"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.MAPPED_SOURCE);
        assertThat(catalogue.patientScopes().get("immunizations")).containsExactly("demographic_no");
        assertThat(catalogue.tables().get("immunizations"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.DOCUMENT);
        assertThat(catalogue.tables().get("CdsHospitalisationDays"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.LISTED);
        // A relationship row belongs to the chart that shows it, not to the related patient's.
        assertThat(catalogue.patientScopes().get("relationships")).containsExactly("demographic_no");
        // An admission narrative or discharge reason travels as a data summary instead of
        // holding the chart; only those rows are records.
        assertThat(catalogue.tables().get("admission"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.DOCUMENT);
        assertThat(catalogue.clinicalRemainders().get("admission"))
                .containsExactly("admission_notes", "discharge_notes", "radioDischargeReason");
        // The discharge reason column's default '0' is no reason; every other remainder only
        // needs a non-empty value.
        assertThat(CdsExportSourceCatalogue.remainderPresent("admission", "radioDischargeReason"))
                .isEqualTo(
                        "(COALESCE(OCTET_LENGTH(d.`radioDischargeReason`),0)>0 and"
                                + " d.`radioDischargeReason`<>'0')");
        assertThat(CdsExportSourceCatalogue.remainderPresent("admission", "discharge_notes"))
                .isEqualTo("COALESCE(OCTET_LENGTH(d.`discharge_notes`),0)>0");
        assertThatThrownBy(() -> CdsExportSourceCatalogue.remainderPresent("admission", "a`b"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(catalogue.tables(CdsExportSourceCatalogue.Disposition.ACCESS_CONTROL)).isEmpty();
        assertThatThrownBy(() -> catalogue.patientScopes().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> catalogue.patientScopes().get("relationships").clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldRuleEverySupersededDemographicSnapshot_underTheOneApprovedAuditArrangement() {
        // D6: every CARLOS save of a patient writes demographicArchive plus a demographicExtArchive
        // row per edited extension key (DemographicUpdate2Action), and a changed alert or note
        // archives demographiccust (DemographicManagerImpl.createUpdateDemographicCust). The
        // patient-row half was accepted as audited history while these two halves refused the
        // chart; all three now share the superseded-snapshot ruling.
        var catalogue = CdsExportSourceCatalogue.current();
        assertThat(catalogue.tables().get("demographicArchive"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.MAPPED_SOURCE);
        for (String table : List.of("demographicExtArchive", "demographiccustArchive")) {
            assertThat(catalogue.tables().get(table))
                    .isEqualTo(CdsExportSourceCatalogue.Disposition.OPERATIONAL);
            assertThat(catalogue.patientScopes()).doesNotContainKey(table);
        }
    }

    @Test
    void shouldExportTheDiseaseRegistryAndEpisodes_insteadOfHoldingEveryChartThatHasThem() {
        // Before: both were REQUIRE_EMPTY with a direct patient scope, so any patient with a
        // Disease Registry entry or an episode was held from export.
        var catalogue = CdsExportSourceCatalogue.current();
        for (String table : List.of("dxresearch", "Episode")) {
            assertThat(catalogue.tables().get(table))
                    .isEqualTo(CdsExportSourceCatalogue.Disposition.MAPPED_SOURCE);
            assertThat(catalogue.patientScopes()).doesNotContainKey(table);
        }
        assertThat(catalogue.required(Set.of(CdsCategory.PROBLEM_LIST)))
                .contains(
                        "dxresearch",
                        "dxresearch_precision",
                        "Episode",
                        "diagnosis_code_reference");
        // The code tables are read only for a patient's own codes and stay reference data.
        for (String table : List.of("icd9", "icd10", "ichppccode", "diagnosticcode"))
            assertThat(catalogue.tables().get(table))
                    .isEqualTo(CdsExportSourceCatalogue.Disposition.REFERENCE);
        assertThat(catalogue.required(Set.of(CdsCategory.PAST_HEALTH)))
                .doesNotContain("dxresearch", "Episode");
    }

    @Test
    void shouldCaptureMedicationReasonsWithTheirPrescriptions_insteadOfRulingThemReferenceData() {
        // P3: drugReason holds per-patient indications but was ruled REFERENCE, so the
        // medication's ProblemCode was never produced and nothing accounted for the rows.
        var catalogue = CdsExportSourceCatalogue.current();
        assertThat(catalogue.tables().get("drugReason"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.MAPPED_SOURCE);
        assertThat(catalogue.patientScopes()).doesNotContainKey("drugReason");
        assertThat(catalogue.required(Set.of(CdsCategory.MEDICATIONS_AND_TREATMENTS)))
                .contains("drugs", "drugReason");
        assertThat(catalogue.required(Set.of(CdsCategory.ALLERGIES_AND_ADVERSE_REACTIONS)))
                .doesNotContain("drugReason");
    }

    @Test
    void shouldExportNoteLinksWithTheirNotes_andNoLongerHoldGroupNoteRecipients()
            throws Exception {
        // Before: both were REQUIRE_EMPTY, so every chart with a document, e-mail, tickler or
        // eForm note (casemgmt_note_link) or a shared CAISI group note (GroupNoteLink) was held.
        var catalogue = CdsExportSourceCatalogue.current();
        assertThat(catalogue.tables().get("casemgmt_note_link"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.MAPPED_SOURCE);
        for (var category : CdsExportNoteSourceReader.CATEGORIES)
            assertThat(catalogue.required(Set.of(category)))
                    .contains("casemgmt_note", "casemgmt_note_link");
        assertThat(catalogue.required(Set.of(CdsCategory.REPORTS)))
                .doesNotContain("casemgmt_note_link");
        assertThat(catalogue.tables().get("GroupNoteLink"))
                .isEqualTo(CdsExportSourceCatalogue.Disposition.OPERATIONAL);
        assertThat(catalogue.patientScopes())
                .doesNotContainKeys("GroupNoteLink", "casemgmt_note_link");
        try (var input = getClass().getResourceAsStream("/cds-export/source-catalogue.json")) {
            var notes =
                    new com.fasterxml.jackson.databind.ObjectMapper()
                            .readTree(input)
                            .path("rulingNotes");
            assertThat(notes.path("GroupNoteLink").asText())
                    .contains("GROUP_NOTE_RECIPIENT_LINK");
            assertThat(notes.path("casemgmt_note_link").asText()).contains("source context");
        }
    }

    @Test
    void shouldRefuseTheUnclassifiedSourcePresence_atBothIndependentCountAndValueBoundaries() {
        doThrow(
                        new CdsExportReviewException(
                                CdsExportReviewException.Reason.CLINICAL_SOURCE_UNREVIEWED))
                .when(source)
                .requireUnclassifiedSourcesEmpty(eq(27), any(Runnable.class));
        assertThatThrownBy(() -> reader.count(27))
                .hasMessage("CDS_EXPORT_CLINICAL_SOURCE_UNREVIEWED");
        assertThatThrownBy(() -> reader.capture(27, null))
                .hasMessage("CDS_EXPORT_CLINICAL_SOURCE_UNREVIEWED");
        verify(source, times(2)).requireUnclassifiedSourcesEmpty(eq(27), any(Runnable.class));
    }

    @Test
    void shouldFreezeEachRequestProjection_withoutChangingTheInstalledSingletonScope() {
        var selected = reader.forRequest(command(Set.of(CdsCategory.DEMOGRAPHICS)));
        assertThat(selected.categories()).containsExactly(CdsCategory.DEMOGRAPHICS);
        assertThat(reader.categories()).hasSize(16);
        assertThat(selected.requiredTables()).contains("demographic").doesNotContain("appointment");
        assertThat(reader.requiredTables())
                .contains(
                        "appointment",
                        "cds_laboratory_result",
                        "measurements",
                        "native_document_files");
        verifyNoInteractions(source);
    }
}
