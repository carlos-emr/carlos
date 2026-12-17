/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.RxStatus;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.Supplier;

/** Read-only, request-local chart extract. No model calls, persisted artifacts, or clinical inference. */
public final class ChartClinicalSummaryProvider implements ClinicalSummaryArtifactProvider {
    private final SecurityInfoManager security;
    private final DemographicManager demographics;
    private final CaseManagementManager notes;
    private final RxManager prescriptions;
    private final AllergyDao allergies;
    private final Supplier<SupplementalClinicalSummarySources> supplemental;

    /**
     * Production path: the Struts action builds this with no arguments, so this is the one place the beans are
     * looked up (the legacy no-argument-constructor form CLAUDE.md allows). The supplemental readers are built
     * when a chart is loaded, as before, so a request that fails early looks up nothing more.
     */
    public ChartClinicalSummaryProvider() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(DemographicManager.class),
                SpringUtils.getBean(CaseManagementManager.class), SpringUtils.getBean(RxManager.class),
                SpringUtils.getBean(AllergyDao.class), null);
    }

    /** Test and composition constructor; a null {@code supplemental} means the Spring-backed readers. */
    ChartClinicalSummaryProvider(SecurityInfoManager security, DemographicManager demographics, CaseManagementManager notes,
            RxManager prescriptions, AllergyDao allergies, SupplementalClinicalSummarySources supplemental) {
        this.security = security;
        this.demographics = demographics;
        this.notes = notes;
        this.prescriptions = prescriptions;
        this.allergies = allergies;
        this.supplemental = supplemental == null
                ? () -> new SupplementalClinicalSummarySources(security, SupplementalClinicalSummarySources.Beans.fromSpring())
                : () -> supplemental;
    }

    @Override
    public ClinicalSummaryArtifact load(LoggedInInfo user, ClinicalSummaryRequest request) {
        if (request == null || request.demographicNo() == null || request.demographicNo() <= 0
                || !request.equals(ClinicalSummaryRequest.chart(request.demographicNo(), request.program()))) {
            throw new IllegalArgumentException("Explicit demographic scope required");
        }
        int demographicNo = request.demographicNo();
        if (user == null || !security.hasPrivilege(user, "_eChart", "r", demographicNo)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        if (!security.hasPrivilege(user, "_demographic", "r", demographicNo)
                || !security.isAllowedAccessToPatientRecord(user, demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        CarlosProperties properties = CarlosProperties.getInstance();
        if (!"true".equals(properties.getProperty("program_domain.show_echart", "false"))
                && !notes.isClientInProgramDomain(user.getLoggedInProviderNo(), String.valueOf(demographicNo))
                && !notes.isClientReferredInProgramDomain(user.getLoggedInProviderNo(), String.valueOf(demographicNo))) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        Demographic patient = demographics.getDemographic(user, Integer.valueOf(demographicNo));
        if (patient == null) {
            throw new NoSuchElementException("Patient record unavailable");
        }
        requirePatient(demographicNo, patient.getDemographicNo());
        // A chart-level row: no document, so contentId stays empty and the patient is the key.
        LogAction.addLogSynchronous(user, "ClinicalSummary.read", LogConst.CON_AI_CLINICAL_SUMMARY, null,
                demographicNo, "demographicNo=" + demographicNo);

        ObjectNode artifact = new ObjectMapper().createObjectNode();
        String patientId = "demographic-" + demographicNo;
        artifact.put("schema_version", 1).put("artifact_id", "chart-" + demographicNo)
                .put("generated_at", Instant.now().toString()).put("workflow", "patient-overview")
                .put("model", "CARLOS chart extract; no model inference");
        artifact.putObject("patient_context").put("id", patientId)
                .put("label", value(patient.getDisplayName())).put("synthetic", false);
        String generationFixture = SyntheticSummaryScope.fixtureId(patient);
        if (!generationFixture.isEmpty()) {
            ((ObjectNode) artifact.get("patient_context")).put("generation_fixture", generationFixture);
        }
        for (String key : List.of("sources", "claims", "fact_ledger", "sections", "coverage", "validation")) {
            artifact.putArray(key);
        }
        addSource(artifact, patientId, "identity", "Patient identity", "Current record",
                "Demographic number: " + demographicNo + "\nName: " + value(patient.getDisplayName()), false);
        warning(artifact, "chart_scope", "Chart evidence includes available clinical modules and all eligible note history. Read-access restrictions, unreadable material and unsupported formats are reported below. Missing information is not a negative clinical finding. This extract is not model inference.");

        ArrayNode medicationClaims = section(artifact, "medications", "Recorded prescription history");
        if (security.hasPrivilege(user, "_rx", "r", demographicNo)) {
            for (Drug drug : prescriptions.getDrugs(user, demographicNo, RxStatus.ALL)) {
                requirePatient(demographicNo, drug.getDemographicId());
                if (drug.isDeleted()) {
                    continue;
                }
                String text = "Medication: " + value(drug.getDrugName())
                        + "\nInstructions: " + value(drug.getSpecial())
                        + "\nPrescription date: " + date(drug.getRxDate())
                        + "\nRecorded end date: " + date(drug.getEndDate())
                        + "\nDiscontinued flag: " + drug.isDiscontinued()
                        + "\nPast medication flag: " + drug.isPastMed()
                        + "\nArchived record: " + drug.isArchived();
                addRecord(artifact, patientId, "rx-" + drug.getId(), "Prescription record",
                        date(drug.getRxDate()), text, text, "Medication", medicationClaims);
            }
            warning(artifact, "prescription_status", "Prescriptions, including archived history, are recorded orders, not confirmation of current use. Review dates, instructions and status flags against the chart.");
        } else {
            warning(artifact, "medications_unavailable", "Medication records are not included because medication read access is unavailable.");
        }

        ArrayNode allergyClaims = section(artifact, "allergies", "Recorded allergy history");
        if (security.hasPrivilege(user, "_allergy", "r", demographicNo)) {
            for (Allergy allergy : allergies.findAllergies(demographicNo)) {
                requirePatient(demographicNo, allergy.getDemographicNo());
                String text = "Allergy: " + value(allergy.getDescription())
                        + "\nRecorded reaction: " + value(allergy.getReaction())
                        + "\nRecorded severity: " + value(allergy.getSeverityOfReactionDesc())
                        + "\nArchived record: " + allergy.getArchived();
                addRecord(artifact, patientId, "allergy-" + allergy.getId(), "Allergy record",
                        date(allergy.getEntryDate()), text, text, "Allergy", allergyClaims);
            }
        } else {
            warning(artifact, "allergies_unavailable", "Allergy records are not included because allergy read access is unavailable.");
        }

        ArrayNode noteClaims = section(artifact, "notes", "Signed encounter note history");
        // The program comes from the request, resolved by the caller from the chart window's context (#3630 reviewer 2).
        // The session's "case_program_id" is no longer set on the eChart path and, being session-wide, could name
        // another patient's program, so it is not read here.
        Object program = request.program();
        // Never fall back to unfiltered notes when the chart's server-side program context is missing.
        if (program == null || !program.toString().matches("[1-9][0-9]{0,8}")) {
            warning(artifact, "notes_unavailable", "Notes are not included: an authorized chart program context is required. Open this overview from the patient's eChart.");
        } else {
            List<CaseManagementNote> candidates = notes.getNotes(String.valueOf(demographicNo));
            for (CaseManagementNote note : candidates) {
                requirePatient(String.valueOf(demographicNo), note.getDemographic_no());
            }
            List<CaseManagementNote> eligible = candidates.stream()
                    .filter(note -> note.isSigned() && !note.isArchived() && !note.isLocked())
                    .filter(note -> note.getNote() != null && !note.getNote().isBlank())
                    .filter(note -> note.getReporter_caisi_role() != null
                            && note.getReporter_caisi_role().matches("[1-9][0-9]{0,8}"))
                    .toList();
            for (CaseManagementNote note : notes.filterNotes(user, user.getLoggedInProviderNo(), eligible, program.toString())) {
                requirePatient(String.valueOf(demographicNo), note.getDemographic_no());
                String body = note.getNote();
                addRecord(artifact, patientId, "note-" + note.getId(), "Signed encounter note",
                        date(note.getObservation_date()), body, body, "Encounter note", noteClaims);
            }
            warning(artifact, "note_scope", "Notes are filtered using CARLOS program, role and configured facility access. Unsigned, archived, locked, blank or unclassified-role notes are omitted. All eligible latest note revisions are included without a count or text-length cutoff.");
        }
        supplemental.get().append(user, demographicNo, artifact);
        return new ClinicalSummaryArtifact(artifact);
    }

    static ArrayNode section(ObjectNode artifact, String id, String title) {
        return ((ArrayNode) artifact.get("sections")).addObject().put("id", id).put("title", title).putArray("claim_ids");
    }

    static void addRecord(ObjectNode artifact, String patientId, String id, String title,
            String date, String sourceText, String claimText, String category, ArrayNode section) {
        addSource(artifact, patientId, id, title, date, sourceText, true);
        ((ArrayNode) artifact.get("claims")).addObject().put("id", "claim-" + id)
                .put("text", claimText).putArray("source_ids").add(id);
        ((ArrayNode) artifact.get("fact_ledger")).addObject().put("id", "fact-" + id)
                .put("category", category).put("text", claimText).putArray("source_ids").add(id);
        section.add("claim-" + id);
    }

    static void addSource(ObjectNode artifact, String patientId, String id, String title,
            String date, String text, boolean cited) {
        ((ArrayNode) artifact.get("sources")).addObject().put("id", id).put("patient_id", patientId)
                .put("title", title + " (" + id + ")").put("date", date).put("text", text);
        ((ArrayNode) artifact.get("coverage")).addObject().put("source_id", id)
                .put("status", cited ? "cited" : "reviewed_not_cited")
                .put("reason", cited ? "Recorded source content reproduced without model inference."
                        : "Patient identity only; no clinical claim.");
    }

    static void warning(ObjectNode artifact, String code, String message) {
        ((ArrayNode) artifact.get("validation")).addObject().put("severity", "warning")
                .put("code", code).put("message", message).putArray("source_ids");
    }

    static void requirePatient(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new SecurityException("Chart source patient mismatch");
        }
    }

    static String value(String value) {
        return value == null || value.isBlank() ? "Not recorded" : value;
    }

    static String date(Date date) {
        return date == null ? "Not recorded" : new java.text.SimpleDateFormat("yyyy-MM-dd").format(date);
    }
}
