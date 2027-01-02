/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.AttachmentSelectionAccess;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.documentManager.UnavailableHrmAttachmentService;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Materializes an authorized saved consultation's edit form and attachment panels in one database snapshot. */
@Service
public class ConsultationEditSnapshotLoader {
    private final ConsultationRequestDao consultations;
    private final ConsultationRequestExtDao extensions;
    private final ConsultDocsDao attachments;
    private final SecurityInfoManager security;
    private final ConsultationManager manager;
    private final UnavailableHrmAttachmentService unavailableHrms;
    private final AttachmentOwnershipService ownership;
    private final AttachmentSelectionAccess selections;
    private final ConsultationFormValuesLoader formValues;
    private final ConsultationRequestDetailsFactory detailsFactory;

    @SuppressWarnings("java:S107")
    ConsultationEditSnapshotLoader(ConsultationRequestDao consultations, ConsultationRequestExtDao extensions,
            ConsultDocsDao attachments, SecurityInfoManager security, ConsultationManager manager,
            UnavailableHrmAttachmentService unavailableHrms, AttachmentOwnershipService ownership,
            AttachmentSelectionAccess selections, ConsultationFormValuesLoader formValues,
            ConsultationRequestDetailsFactory detailsFactory) {
        this.consultations = consultations;
        this.extensions = extensions;
        this.attachments = attachments;
        this.security = security;
        this.manager = manager;
        this.unavailableHrms = unavailableHrms;
        this.ownership = ownership;
        this.selections = selections;
        this.formValues = formValues;
        this.detailsFactory = detailsFactory;
    }

    /**
     * Saved form values, their version, and the corresponding permission-filtered attachment panels.
     * The unavailable documents and eForms are stored attachments, by record number, that no print can
     * include; the value is a name to show, or blank when there is none this patient's chart may show.
     */
    public record Snapshot(int patient, EctConsultationFormRequestUtil details, EctConsultationFormRequest2Form form,
            List<EDoc> documents, List<LabResultData> labs, List<ConsultDocs> stored, List<ConsultDocs> storedHrms,
            List<EctFormData.PatientForm> forms, List<EFormData> eForms, List<HashMap<String, ?>> hrms, String unavailableHrmSelection,
            Map<Integer, String> unavailableDocuments, Map<Integer, String> unavailableEForms) { }

    /**
     * Loads the chart, module-authorized consultation and the panels used to render this editor. The
     * same stored fields, extensions and active relationships determine the version sent on Update.
     *
     * @param info LoggedInInfo the current provider
     * @param requestId String the saved consultation ID
     * @param suppliedPatient String the optional chart ID from the request
     * @param form EctConsultationFormRequest2Form the form from the current request, or null for a new view
     * @param session HttpSession the provider's session for the unavailable-HRM selection
     * @return Snapshot the values visible in one repeatable-read transaction
     * @throws SecurityException if consultation read or patient-record access is denied
     * @throws java.util.NoSuchElementException if the consultation is missing
     * @throws IllegalArgumentException if the identifiers or stored owner are invalid
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, propagation = Propagation.REQUIRES_NEW)
    public Snapshot load(LoggedInInfo info, String requestId, String suppliedPatient,
            EctConsultationFormRequest2Form form, HttpSession session) {
        int patient = new ConsultationFormPatientResolver(consultations, security).resolve(info, requestId, suppliedPatient);
        if (!security.hasPrivilege(info, "_con", SecurityInfoManager.READ, (String) null)) {
            throw new SecurityException("missing required sec object (_con)");
        }
        int consultationId = Integer.parseInt(requestId);
        var stored = consultations.getConsultation(consultationId);
        var extras = extensions.getConsultationRequestExts(consultationId);
        var active = attachments.findByRequestId(consultationId);
        var details = detailsFactory.create();
        details.loadStoredRequest(info, requestId, stored, extras);
        details.editVersion = ConsultationEditVersion.of(stored, extras, active);
        if (form == null) form = new EctConsultationFormRequest2Form();
        formValues.fillStoredValues(info, form, stored, extras);

        var storedForms = active.stream().filter(row -> ConsultDocs.DOCTYPE_FORM.equals(row.getDocType())).toList();
        var storedHrms = active.stream().filter(row -> ConsultDocs.DOCTYPE_HRM.equals(row.getDocType())).toList();
        String demo = Integer.toString(patient);
        List<EDoc> listedDocuments = EDocUtil.listDocs(info, demo, requestId, EDocUtil.ATTACHED);
        List<EDoc> documents = ownership.retainOwned(DocumentType.DOC, patient, listedDocuments, EDoc::getDocId);
        List<EFormData> eForms = ownership.retainOwned(DocumentType.EFORM, patient, manager.getAttachedEForms(requestId),
                eForm -> String.valueOf(eForm.getId()));
        Map<Integer, String> unavailableDocuments = unavailable(active, ConsultDocs.DOCTYPE_DOC,
                documents.stream().map(EDoc::getDocId).toList());
        for (EDoc listed : listedDocuments) {
            // Name a deleted document of this patient, so staff can tell what they remove; never another patient's.
            Integer number = Integer.valueOf(listed.getDocId());
            if (unavailableDocuments.containsKey(number) && selections.isMissing(DocumentType.DOC, patient, listed.getDocId())) {
                unavailableDocuments.put(number, listed.getDescription());
            }
        }
        return new Snapshot(patient, details, form, documents,
                sortLabVersions(new CommonLabResultData().populateLabResultsData(info, demo, requestId, CommonLabResultData.ATTACHED),
                        Hl7textResultsData::getMatchingLabs),
                active, storedHrms, manager.getAttachedForms(info, consultationId, patient, storedForms),
                eForms, manager.getAttachedHRMDocuments(info, demo, requestId, storedHrms),
                unavailableHrms.prepare(info, consultationId, storedHrms, session), unavailableDocuments,
                unavailable(active, ConsultDocs.DOCTYPE_EFORM, eForms.stream().map(eForm -> String.valueOf(eForm.getId())).toList()));
    }

    private static Map<Integer, String> unavailable(List<ConsultDocs> stored, String type, List<String> available) {
        Map<Integer, String> missing = new LinkedHashMap<>();
        for (ConsultDocs row : stored) {
            if (type.equals(row.getDocType()) && !available.contains(Integer.toString(row.getDocumentNo()))) {
                missing.put(row.getDocumentNo(), "");
            }
        }
        return missing;
    }

    static List<LabResultData> sortLabVersions(List<LabResultData> attachedLabs, Function<String, String> matchingLabs) {
        Collections.sort(attachedLabs);
        // A CML/MDS/BCP result can have the same segment id as an HL7 version.
        var hl7BySegment = new HashMap<String, LabResultData>();
        for (var lab : attachedLabs) {
            if (LabResultData.HL7TEXT.equals(lab.getLabType())) hl7BySegment.putIfAbsent(lab.getSegmentID(), lab);
        }
        List<LabResultData> ordered = new ArrayList<>();
        for (var lab : attachedLabs) {
            if (ordered.contains(lab)) continue;
            String[] versions = !lab.isAttachmentUnavailable() && LabResultData.HL7TEXT.equals(lab.getLabType())
                    ? matchingLabs.apply(lab.getSegmentID()).split(",") : new String[]{lab.getSegmentID()};
            if (versions.length == 1) {
                ordered.add(lab);
                continue;
            }
            for (int i = versions.length - 1; i >= 0; i--) {
                LabResultData version = hl7BySegment.get(versions[i]);
                if (version == null) continue;
                if (i < versions.length - 1) version.setDescription("v" + (i + 1));
                ordered.add(version);
            }
        }
        return ordered;
    }
}
