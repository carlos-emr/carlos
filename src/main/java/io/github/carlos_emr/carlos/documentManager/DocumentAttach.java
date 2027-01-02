/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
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
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public class DocumentAttach {

    /**
     * Spring collaborators required for transactional attachment verification and persistence.
     *
     * @param consultDocsDao            ConsultDocsDao consultation attachment DAO
     * @param eFormDocsDao              EFormDocsDao eForm attachment DAO
     * @param attachmentSelectionAccess AttachmentSelectionAccess attachment selection policy
     * @param demographicDao            DemographicDao patient lock DAO
     * @param transactionManager        PlatformTransactionManager transaction boundary manager
     * @param consultationRequestDao    ConsultationRequestDao consultation parent DAO
     * @param consultationManager       ConsultationManager visible attachment query manager
     * @param securityInfoManager       SecurityInfoManager privilege evaluator
     * @param eFormDataDao              EFormDataDao eForm parent DAO
     * @param patientLabRoutingDao      PatientLabRoutingDao lab routing DAO
     * @param eReferAttachmentDao       EReferAttachmentDao Ocean attach queue DAO
     * @param eReferAttachmentDataDao   EReferAttachmentDataDao Ocean detach queue DAO
     */
    public record Collaborators(
            ConsultDocsDao consultDocsDao,
            EFormDocsDao eFormDocsDao,
            AttachmentSelectionAccess attachmentSelectionAccess,
            DemographicDao demographicDao,
            PlatformTransactionManager transactionManager,
            ConsultationRequestDao consultationRequestDao,
            ConsultationManager consultationManager,
            SecurityInfoManager securityInfoManager,
            EFormDataDao eFormDataDao,
            PatientLabRoutingDao patientLabRoutingDao,
            EReferAttachmentDao eReferAttachmentDao,
            EReferAttachmentDataDao eReferAttachmentDataDao) {
    }

    private final ConsultDocsDao consultDocsDao;
    private final EFormDocsDao eFormDocsDao;
    private final AttachmentSelectionAccess attachmentSelectionAccess;
    private final DemographicDao demographicDao;
    private final PlatformTransactionManager transactionManager;
    private final ConsultationRequestDao consultationRequestDao;
    private final ConsultationManager consultationManager;
    private final SecurityInfoManager securityInfoManager;
    private final EFormDataDao eFormDataDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final EReferAttachmentDao eReferAttachmentDao;
    private final EReferAttachmentDataDao eReferAttachmentDataDao;

    /*
     * When editOnOcean is set to false, it signifies a normal consult request, performing just attach or detach operations on the consult request form.
     * When editOnOcean is set to true, it signifies that the attach or detach operation is being performed on a consult request created by OceanMD.
     * In this case, it will do two things:
     * 1. Attach or detach attachments from the consult request.
     * 2. Add those new attachments to the 'EreferAttachment' table, so Oscar can sent those attachment to OceanMD.
     * By doing this, the user will not have to manually upload new attachments to e-refer. They will be automatically fetched.
     */
    private Boolean editOnOcean = false;

    private Integer demographicNo;
    private io.github.carlos_emr.carlos.utility.LoggedInInfo loggedInInfo;

    public DocumentAttach(Integer demographicNo, Boolean editOnOcean, Collaborators collaborators) {
        this(null, demographicNo, editOnOcean, collaborators);
    }

    public DocumentAttach(io.github.carlos_emr.carlos.utility.LoggedInInfo loggedInInfo,
                          Integer demographicNo, Boolean editOnOcean, Collaborators collaborators) {
        this.loggedInInfo = loggedInInfo;
        this.demographicNo = demographicNo;
        this.editOnOcean = editOnOcean;
        this.consultDocsDao = collaborators.consultDocsDao();
        this.eFormDocsDao = collaborators.eFormDocsDao();
        this.attachmentSelectionAccess = collaborators.attachmentSelectionAccess();
        this.demographicDao = collaborators.demographicDao();
        this.transactionManager = collaborators.transactionManager();
        this.consultationRequestDao = collaborators.consultationRequestDao();
        this.consultationManager = collaborators.consultationManager();
        this.securityInfoManager = collaborators.securityInfoManager();
        this.eFormDataDao = collaborators.eFormDataDao();
        this.patientLabRoutingDao = collaborators.patientLabRoutingDao();
        this.eReferAttachmentDao = collaborators.eReferAttachmentDao();
        this.eReferAttachmentDataDao = collaborators.eReferAttachmentDataDao();
    }

    private boolean validateSelection(DocumentType type, int patient, Collection<String> selected,
                                      Collection<String> existing) {
        if (loggedInInfo == null) {
            // The deprecated lab helpers validate their caller separately; source/owner validation
            // below still applies. No non-lab caller may bypass the access policy.
            if (type != DocumentType.LAB) throw new SecurityException("Attachment session is required");
            return true;
        }
        return attachmentSelectionAccess.validate(loggedInInfo, type, patient, selected, existing);
    }

    private void lockPatientForEFormSelection(DocumentType type) {
        // Revisions lock the patient, then the form, then its active links. Serialize both
        // attachment writers with that first lock before taking any parent or link lock.
        if (type == DocumentType.EFORM && (demographicNo == null
                || demographicDao.findForUpdate(demographicNo) == null)) {
            throw new IllegalArgumentException("Missing attachment patient");
        }
    }

    public void attachToConsult(String[] attachments, DocumentType documentType, String providerNo, Integer requestId) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            lockPatientForEFormSelection(documentType);
            var owner = consultationRequestDao.lockForAttachmentSync(requestId);
            if (owner == null || owner.getDemographicId() == null
                    || (demographicNo != null && !demographicNo.equals(owner.getDemographicId()))) {
                throw new IllegalArgumentException("Attachment parent does not belong to this patient");
            }
            int patient = owner.getDemographicId();

            if (documentType == DocumentType.LAB) {
                syncConsultLabs(attachments, providerNo, requestId, patient);
            } else {
                syncConsultDocuments(attachments, documentType, providerNo, requestId, patient);
            }
        });
    }

    /**
     * Validates all selections before the consultation save starts. The writer repeats these
     * checks under the parent lock, so this preflight never replaces transactional validation.
     *
     * @param attachments selected IDs, including source-qualified lab IDs
     * @param documentType type being replaced
     * @param requestId stored consultation ID, or null for a new consultation
     * @throws SecurityException when attachment read access is denied
     * @throws IllegalArgumentException when the parent or selection is invalid
     */
    public void verifyConsultAttachments(String[] attachments, DocumentType documentType, Integer requestId) {
        if (demographicNo == null) throw new IllegalArgumentException("Consultation patient is required");
        if (requestId != null) {
            var parent = consultationRequestDao.find(requestId);
            if (parent == null || !demographicNo.equals(parent.getDemographicId())) {
                throw new IllegalArgumentException("Attachment parent does not belong to this patient");
            }
        }
        List<ConsultDocs> rows = requestId == null ? List.of()
                : consultDocsDao.findByRequestIdDocType(requestId, documentType.getType());
        List<String> selected = attachments == null ? List.of() : Arrays.asList(attachments);
        if (documentType == DocumentType.LAB) {
            Set<LabAttachmentReference> existing = new LinkedHashSet<>();
            for (ConsultDocs row : rows) existing.add(LabAttachmentReference.stored(row.getLabType(), row.getDocumentNo()));
            if (validateSelection(documentType, demographicNo, selected,
                    existing.stream().map(LabAttachmentReference::key).toList())) {
                selectedLabs(selected.toArray(String[]::new), demographicNo, existing);
            }
        } else {
            List<String> existing = rows.stream().map(row -> Integer.toString(row.getDocumentNo())).toList();
            validateConsultSelection(documentType, demographicNo, requestId, new ArrayList<>(selected), existing);
        }
    }

    private void syncConsultDocuments(String[] attachments, DocumentType documentType, String providerNo, Integer requestId, int patient) {
        List<String> currentList = new ArrayList<>(new LinkedHashSet<>(Arrays.asList(attachments)));
        List<ConsultDocs> consultDocsList = consultDocsDao.findByRequestIdDocTypeForUpdate(requestId, documentType.getType());
        List<String> oldList = new ArrayList<>();
        for (ConsultDocs consultDoc : consultDocsList) {
            oldList.add(Integer.toString(consultDoc.getDocumentNo()));
        }
        if (!validateConsultSelection(documentType, patient, requestId, currentList, oldList)) return;
        detachFromConsult(currentList, oldList, documentType, requestId);
        attachToConsult(currentList, oldList, documentType, providerNo, requestId);
    }

    /** Re-evaluated under the consultation lock: an omitted picker row is not a detach request. */
    private boolean validateConsultSelection(DocumentType type, int patient, Integer requestId,
            List<String> selected, List<String> existing) {
        if (type == DocumentType.HRM && !io.github.carlos_emr.CarlosProperties.getInstance().isOntarioBillingRegion()
                && !existing.containsAll(selected)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }
        if (requestId == null || existing.isEmpty() || (type != DocumentType.FORM && type != DocumentType.HRM)) {
            // The form posts an attachment whose record is gone until someone removes it there. There is
            // no record left to check, and refusing it would refuse every other change with it.
            Set<String> missing = new LinkedHashSet<>(existing);
            missing.retainAll(selected);
            missing.removeIf(id -> !attachmentSelectionAccess.isMissing(type, patient, id));
            return validateSelection(type, patient, selected.stream().filter(id -> !missing.contains(id)).toList(),
                    existing.stream().filter(id -> !missing.contains(id)).toList());
        }
        // No additions or removals: preserve the stored relationship without parsing every HRM.
        // New selections still pass the normal privilege/ownership checks below.
        if (new LinkedHashSet<>(selected).equals(new LinkedHashSet<>(existing))) return false;
        Set<String> available = availableConsultAttachmentIds(type, patient, requestId);
        List<String> retained = existing.stream().filter(id -> !available.contains(id)).toList();
        // Validate additions and visible selections normally. Unavailable existing rows are retained
        // only; passing them back through ownership checks would prevent unrelated saves.
        if (!validateSelection(type, patient, selected.stream().filter(id -> !retained.contains(id)).toList(),
                existing.stream().filter(id -> !retained.contains(id)).toList())) return false;
        for (String id : retained) if (!selected.contains(id)) selected.add(id);
        return true;
    }

    /** Lists only form or HRM identifiers currently available to this consultation reader. */
    private Set<String> availableConsultAttachmentIds(DocumentType type, int patient, Integer requestId) {
        Set<String> available = new LinkedHashSet<>();
        if (type == DocumentType.FORM) {
            // Avoid resolving forms for denied readers. Selection validation still rejects
            // additions, while the existing unavailable relationships are retained.
            if (securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", Integer.toString(patient))) {
                for (var form : consultationManager.getAttachedForms(loggedInInfo, requestId, patient)) available.add(form.getFormId());
            }
        } else {
            for (var hrm : consultationManager.getAttachedHRMDocuments(loggedInInfo, Integer.toString(patient), requestId.toString())) {
                available.add(String.valueOf(hrm.get("id")));
            }
        }
        return available;
    }

    private void attachToConsult(List<String> currentList, List<String> oldList, DocumentType documentType, String providerNo, Integer requestId) {
        for (String docId : currentList) {
            if (oldList.contains(docId)) {
                continue;
            }
            ConsultDocs consultDoc = new ConsultDocs(requestId, Integer.parseInt(docId), documentType.getType(), providerNo);
            consultDocsDao.persist(consultDoc);

            if (Boolean.TRUE.equals(editOnOcean)) {
                OceanEReferralAttachmentUtil.attachOceanEReferralConsult(
                        docId, demographicNo, documentType.getType(), eReferAttachmentDao);
            }
        }
    }

    private void detachFromConsult(List<String> currentList, List<String> oldList, DocumentType documentType, Integer requestId) {
        for (String docId : oldList) {
            if (currentList.contains(docId)) {
                continue;
            }
            List<ConsultDocs> detachList = consultDocsDao.findByRequestIdDocNoDocType(requestId, Integer.valueOf(docId), documentType.getType());
            for (ConsultDocs consultDoc : detachList) {
                consultDoc.setDeleted("Y");
                consultDocsDao.merge(consultDoc);
            }

            if (Boolean.TRUE.equals(editOnOcean)) {
                OceanEReferralAttachmentUtil.detachOceanEReferralConsult(
                        docId, demographicNo, documentType.getType(), eReferAttachmentDataDao);
            }
        }
    }

    public void attachToEForm(String[] attachments, DocumentType documentType, String providerNo, Integer fdid) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            lockPatientForEFormSelection(documentType);
            var owner = eFormDataDao.lockForAttachmentSync(fdid);
            if (owner == null || owner.getDemographicId() == null
                    || (demographicNo != null && !demographicNo.equals(owner.getDemographicId()))) {
                throw new IllegalArgumentException("Attachment parent does not belong to this patient");
            }
            if (!owner.isCurrent()) {
                throw new IllegalArgumentException("The eForm was retired. Reload the current form before editing attachments.");
            }
            int patient = owner.getDemographicId();

            if (documentType == DocumentType.LAB) {
                syncEFormLabs(attachments, providerNo, fdid, patient);
            } else {
                syncEFormDocuments(attachments, documentType, providerNo, fdid, patient);
            }
        });
    }

    private void syncEFormDocuments(String[] attachments, DocumentType documentType, String providerNo, Integer fdid, int patient) {
        List<String> currentList = new ArrayList<>(new LinkedHashSet<>(Arrays.asList(attachments)));
        List<EFormDocs> eFormDocsList = eFormDocsDao.findByFdidIdDocTypeForUpdate(fdid, documentType.getType());
        List<String> oldList = new ArrayList<>();
        for (EFormDocs eFormDoc : eFormDocsList) {
            oldList.add(Integer.toString(eFormDoc.getDocumentNo()));
        }
        if (!validateSelection(documentType, patient, currentList, oldList)) return;
        detachFromEForm(currentList, oldList, documentType, fdid);
        attachToEForm(currentList, oldList, documentType, providerNo, fdid);
    }

    private void attachToEForm(List<String> currentList, List<String> oldList, DocumentType documentType, String providerNo, Integer fdid) {
        for (String docId : currentList) {
            if (oldList.contains(docId)) {
                continue;
            }
            EFormDocs eFormDocs = new EFormDocs(fdid, Integer.parseInt(docId), documentType.getType(), providerNo);
            eFormDocsDao.persist(eFormDocs);
        }
    }

    private void detachFromEForm(List<String> currentList, List<String> oldList, DocumentType documentType, Integer fdid) {
        for (String docId : oldList) {
            if (currentList.contains(docId)) {
                continue;
            }
            List<EFormDocs> detachList = eFormDocsDao.findByFdidIdDocNoDocType(fdid, Integer.valueOf(docId), documentType.getType());
            for (EFormDocs eFormDoc : detachList) {
                eFormDoc.setDeleted("Y");
                eFormDocsDao.merge(eFormDoc);
            }
        }
    }
    private Set<LabAttachmentReference> selectedLabs(String[] values, int patient,
                                                     Set<LabAttachmentReference> existing) {
        Set<LabAttachmentReference> selected = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && value.startsWith(LabAttachmentReference.UNRESOLVED + ":")) {
                LabAttachmentReference unresolved = LabAttachmentReference.parse(value);
                if (!existing.contains(unresolved)) {
                    throw new IllegalArgumentException("Unknown unresolved lab attachment");
                }
                selected.add(unresolved);
            } else {
                LabAttachmentReference reference = LabAttachmentReference.resolve(value, patient, patientLabRoutingDao);
                if (Boolean.TRUE.equals(editOnOcean) && !"HL7".equals(reference.source())) {
                    throw new DocumentAttachmentManager.OceanLabSourceException();
                }
                selected.add(reference);
            }
        }
        return selected;
    }

    private void syncConsultLabs(String[] values, String providerNo, int requestId, int patient) {
        List<ConsultDocs> rows = consultDocsDao.findByRequestIdDocTypeForUpdate(requestId, DocumentType.LAB.getType());
        Set<LabAttachmentReference> existing = new LinkedHashSet<>();
        for (ConsultDocs row : rows) existing.add(LabAttachmentReference.stored(row.getLabType(), row.getDocumentNo()));
        if (!validateSelection(DocumentType.LAB, patient, Arrays.asList(values),
                existing.stream().map(LabAttachmentReference::key).toList())) return;
        Set<LabAttachmentReference> wanted = selectedLabs(values, patient, existing);
        // Resolve and validate the complete selection before any detach, persist or Ocean write.
        for (ConsultDocs row : rows) {
            LabAttachmentReference ref = LabAttachmentReference.stored(row.getLabType(), row.getDocumentNo());
            if (!wanted.contains(ref)) {
                row.setDeleted(ConsultDocs.DELETED);
                consultDocsDao.merge(row);
                if (Boolean.TRUE.equals(editOnOcean) && "HL7".equals(ref.source())) {
                    OceanEReferralAttachmentUtil.detachOceanEReferralConsult(
                            "" + ref.id(), patient, DocumentType.LAB.getType(), eReferAttachmentDataDao);
                }
            }
        }
        for (LabAttachmentReference ref : wanted) {
            if (existing.contains(ref)) continue;
            ConsultDocs row = new ConsultDocs(requestId, ref.id(), DocumentType.LAB.getType(), providerNo);
            row.setLabType(ref.storageSource());
            consultDocsDao.persist(row);
            if (Boolean.TRUE.equals(editOnOcean)) {
                OceanEReferralAttachmentUtil.attachOceanEReferralConsult(
                        "" + ref.id(), patient, DocumentType.LAB.getType(), eReferAttachmentDao);
            }
        }
    }

    /**
     * The picker submits source and number, so a repeated unresolved key cannot identify
     * an individual attachment. Only an in-place edit can leave all matching rows untouched.
     * Call under the link locks after checking access, before copying or deleting any row.
     */
    static void requireDistinctUnresolvedLinks(List<EFormDocs> rows, Set<LabAttachmentReference> unchanged) {
        Set<Integer> seen = new HashSet<>();
        for (EFormDocs row : rows) {
            var ref = LabAttachmentReference.stored(row.getLabType(), row.getDocumentNo());
            if (LabAttachmentReference.UNRESOLVED.equals(ref.source()) && !unchanged.contains(ref) && !seen.add(ref.id())) {
                throw new DocumentAttachmentManager.AmbiguousLabLinksException();
            }
        }
    }

    private void syncEFormLabs(String[] values, String providerNo, int fdid, int patient) {
        List<EFormDocs> rows = eFormDocsDao.findByFdidIdDocTypeForUpdate(fdid, DocumentType.LAB.getType());
        Set<LabAttachmentReference> existing = new LinkedHashSet<>();
        for (EFormDocs row : rows) existing.add(LabAttachmentReference.stored(row.getLabType(), row.getDocumentNo()));
        if (!validateSelection(DocumentType.LAB, patient, Arrays.asList(values),
                existing.stream().map(LabAttachmentReference::key).toList())) return;
        Set<LabAttachmentReference> wanted = selectedLabs(values, patient, existing);
        requireDistinctUnresolvedLinks(rows, wanted);
        for (EFormDocs row : rows) {
            LabAttachmentReference ref = LabAttachmentReference.stored(row.getLabType(), row.getDocumentNo());
            if (!wanted.contains(ref)) {
                row.setDeleted("Y");
                eFormDocsDao.merge(row);
            }
        }
        for (LabAttachmentReference ref : wanted) {
            if (existing.contains(ref)) continue;
            EFormDocs row = new EFormDocs(fdid, ref.id(), DocumentType.LAB.getType(), providerNo);
            row.setLabType(ref.storageSource());
            eFormDocsDao.persist(row);
        }
    }

}
