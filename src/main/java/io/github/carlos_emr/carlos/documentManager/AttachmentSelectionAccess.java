// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collection;
import java.util.HashSet;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;

/** Validates attachment selections while the caller holds the attachment parent's lock. */
@Service
public class AttachmentSelectionAccess {
    private final SecurityInfoManager security;
    private final DocumentDao documents;
    private final EFormDataDao eforms;
    private final HRMDocumentToDemographicDao hrms;
    private final FormsManager forms;

    public AttachmentSelectionAccess(SecurityInfoManager security,
            @Qualifier("documentDao") DocumentDao documents,
            EFormDataDao eforms, HRMDocumentToDemographicDao hrms, FormsManager forms) {
        this.security = security;
        this.documents = documents;
        this.eforms = eforms;
        this.hrms = hrms;
        this.forms = forms;
    }

    /** Returns false for an unchanged restricted selection, which must be preserved verbatim. */
    public boolean validate(LoggedInInfo info, DocumentType type, int patient,
                            Collection<String> selected, Collection<String> existing) {
        if (!selected.isEmpty() && !security.isAllowedAccessToPatientRecord(info, patient)) {
            throw new SecurityException("Attachment patient access denied");
        }
        String privilege = privilege(type);
        if (!security.hasPrivilege(info, privilege, SecurityInfoManager.READ, String.valueOf(patient))) {
            if (new HashSet<>(selected).equals(new HashSet<>(existing))) return false;
            throw new SecurityException("missing required sec object (" + privilege + ")");
        }
        // LAB source and ownership are checked together by the caller before any writes.
        if (type == DocumentType.LAB) return true;
        for (String value : selected) {
            if (value == null || !value.matches("[1-9][0-9]{0,9}")) {
                throw new IllegalArgumentException("Attachment requires a positive ID");
            }
            int id = Integer.parseInt(value);
            boolean owned = switch (type) {
                case DOC -> documents.findCtlDocsAndDocsByDocNo(id).stream()
                        .anyMatch(row -> isLiveDemographicLink(row, patient)
                                && io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink
                                        .isWithinReadersPrograms(info, (Document) row[0]));
                case EFORM -> {
                    // The write-side validation runs inside DocumentAttach's transaction.
                    // Serialize additions with PUT so it either moves this link or the stale
                    // selection is refused. A previously linked soft deletion can be retained.
                    boolean retained = existing.contains(value);
                    var form = retained ? eforms.find(id) : eforms.lockForAttachmentSync(id);
                    yield form != null && Integer.valueOf(patient).equals(form.getDemographicId())
                            && (retained || form.isCurrent());
                }
                case HRM -> hrms.findByHrmDocumentId(id).stream().anyMatch(link ->
                        String.valueOf(patient).equals(String.valueOf(link.getDemographicNo())));
                case FORM -> isAttachableForm(info, patient, value, existing);
                default -> false;
            };
            if (!owned) throw new IllegalArgumentException("Attachment does not belong to this patient");
        }
        return true;
    }

    /** The number alone is stored, so only forms that can be attached count: others have records with the same numbers. */
    private boolean isAttachableForm(LoggedInInfo info, int patient, String value, Collection<String> existing) {
        try {
            return forms.getEncounterFormsbyDemographicNumber(info, patient, true, true).stream()
                    .anyMatch(form -> value.equals(form.getFormId()) && Integer.valueOf(patient).equals(form.demographicId));
        } catch (HistoryUnavailable unreadable) {
            // Nothing new is accepted unchecked, but a fault must not take away what is attached already.
            if (existing.contains(value)) return true;
            throw unreadable;
        }
    }

    /**
     * Whether nothing is left behind a stored attachment: its document is deleted, or the document or
     * eForm does not exist. Another patient's record is there and is not missing, so that it is still
     * refused by {@link #validate}.
     *
     * @param type DocumentType a document or an eForm
     * @param patient int the patient the attachment was stored for
     * @param id String the stored record number
     * @return boolean true when the attachment can only be kept as it is or removed
     */
    public boolean isMissing(DocumentType type, int patient, String id) {
        int number = Integer.parseInt(id);
        if (type == DocumentType.EFORM) return eforms.find(number) == null;
        return documents.findCtlDocsAndDocsByDocNo(number).stream().noneMatch(row ->
                isLiveDemographicLink(row, patient) || isLinkedToAnotherPatient(row, patient));
    }

    private static boolean isLinkedToAnotherPatient(Object[] row, int patient) {
        return row != null && row.length > 1 && row[1] instanceof CtlDocument link && link.getId() != null
                && "demographic".equals(link.getId().getModule()) && link.getId().getModuleId() != null
                && link.getId().getModuleId() > 0 && link.getId().getModuleId() != patient;
    }

    /**
     * Whether one {@code findCtlDocsAndDocsByDocNo} row is a live patient association of that
     * document: the document itself is not deleted ({@code document.status 'D'}, set by
     * {@code EDocUtil.deleteDocument}) and its {@code ctl_document} demographic link is not
     * deleted either ({@code NULL} is a live legacy status). Same rule as
     * {@code CtlDocumentDao.findDocumentNosForDemographic}; shared so every attachment
     * ownership check (consult/eForm selection, tickler attachments) agrees.
     *
     * @param row Object[] a {@code [Document, CtlDocument]} pair
     * @param patient int the demographic number the document must be filed against
     * @return boolean true only for a live, non-deleted link to {@code patient}
     */
    static boolean isLiveDemographicLink(Object[] row, int patient) {
        return row != null && row.length > 1 && row[0] instanceof Document document && document.getStatus() != 'D'
                && row[1] instanceof CtlDocument link && !"D".equals(link.getStatus()) && link.getId() != null
                && "demographic".equals(link.getId().getModule())
                && Integer.valueOf(patient).equals(link.getId().getModuleId());
    }

    /** Uploads have no stored ID yet, so require read permission before creating a file. */
    public void requireRead(LoggedInInfo info, DocumentType type, int patient) {
        if (!security.isAllowedAccessToPatientRecord(info, patient)) {
            throw new SecurityException("Attachment patient access denied");
        }
        String privilege = privilege(type);
        if (!security.hasPrivilege(info, privilege, SecurityInfoManager.READ, String.valueOf(patient))) {
            throw new SecurityException("missing required sec object (" + privilege + ")");
        }
    }

    private static String privilege(DocumentType type) {
        return switch (type) {
            case DOC -> "_edoc";
            case LAB -> "_lab";
            case EFORM -> "_eform";
            case HRM -> "_hrm";
            case FORM -> "_form";
            default -> throw new IllegalArgumentException("Unsupported attachment type");
        };
    }

}
