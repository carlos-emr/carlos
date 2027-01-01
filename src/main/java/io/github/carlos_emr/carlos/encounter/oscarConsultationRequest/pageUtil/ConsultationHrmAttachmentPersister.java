// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentUtil;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.NoSuchElementException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Explicitly removes a stored HRM relationship, including when the report itself is gone. */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ConsultationHrmAttachmentPersister {
    private final ConsultationRequestDao requests;
    private final ConsultDocsDao attachments;
    private final ConsultationRequestExtDao extensions;
    private final SecurityInfoManager security;
    private final EReferAttachmentDataDao attachmentDataDao;

    public ConsultationHrmAttachmentPersister(ConsultationRequestDao requests, ConsultDocsDao attachments,
            ConsultationRequestExtDao extensions, SecurityInfoManager security,
            EReferAttachmentDataDao attachmentDataDao) {
        this.requests = requests;
        this.attachments = attachments;
        this.extensions = extensions;
        this.security = security;
        this.attachmentDataDao = attachmentDataDao;
    }

    /**
     * Soft-deletes the selected HRM relationship and its duplicates and removes its patient-scoped Ocean entry.
     * The consultation is locked and consultation-write, patient-record and HRM-read access are checked first.
     * A missing report may still be detached; a strict audit failure rolls the transaction back.
     *
     * @param info LoggedInInfo the current user
     * @param requestId int the consultation owning the stored association
     * @param associationId int the stored HRM association to detach
     * @throws NoSuchElementException if the consultation or active HRM association cannot be found
     * @throws SecurityException if consultation-write, patient-record or HRM-read access is denied
     */
    public void detach(LoggedInInfo info, int requestId, int associationId) {
        detachUnderLock(info, requestId, associationId, null);
    }

    /**
     * Detaches the requested HRM relationship and its duplicates under the owning consultation's lock.
     *
     * @param info LoggedInInfo the current user
     * @param requestId int the owning consultation ID
     * @param associationId int the stored HRM association ID
     * @param editVersion String the version shown by the calling form, or null if it supplied none
     * @return String the resulting version if the form was current before the detach, otherwise null.
     *         A stale or absent version still permits the detach and a null result can indicate success.
     * @throws NoSuchElementException if the consultation or the selected HRM relationship cannot be found
     * @throws SecurityException if consultation-write, patient-record or HRM-read access is denied
     */
    public String detach(LoggedInInfo info, int requestId, int associationId, String editVersion) {
        return detachUnderLock(info, requestId, associationId, editVersion);
    }

    private String detachUnderLock(LoggedInInfo info, int requestId, int associationId, String editVersion) {
        Integer patient = requests.findAttachmentPatient(requestId);
        if (patient == null) throw new NoSuchElementException();
        if (!security.hasPrivilege(info, "_con", SecurityInfoManager.WRITE, patient.intValue())) {
            throw new SecurityException("missing required sec object (_con)");
        }
        if (!security.isAllowedAccessToPatientRecord(info, patient)) {
            throw new SecurityException("patient record access denied");
        }
        if (!security.hasPrivilege(info, "_hrm", SecurityInfoManager.READ, (String) null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }
        var owner = editVersion == null ? requests.lockForAttachmentSync(requestId) : requests.lockForEdit(requestId);
        if (owner == null || !patient.equals(owner.getDemographicId())) throw new NoSuchElementException();
        // Like the existing detach-only contract, this discloses no report and adds no records.
        // Do not require a live HRM ownership link: deleting the report removes that very link.
        ConsultDocs selected = attachments.find(associationId);
        if (selected == null || selected.getRequestId() != requestId
                || !ConsultDocs.DOCTYPE_HRM.equals(selected.getDocType())) throw new NoSuchElementException();
        boolean formIsCurrent = editVersion != null && ConsultationEditVersion.current(owner, extensions, attachments).equals(editVersion);
        if ("Y".equals(selected.getDeleted())) return formIsCurrent ? editVersion : null;
        if (selected.getDeleted() != null) throw new NoSuchElementException();
        var active = attachments.findByRequestIdDocTypeForUpdate(requestId, ConsultDocs.DOCTYPE_HRM);
        for (ConsultDocs row : active) {
            if (row.getDocumentNo() == selected.getDocumentNo()) {
                row.setDeleted("Y");
                attachments.merge(row);
            }
        }
        if (extensions.getConsultationRequestExts(requestId).stream()
                .anyMatch(ext -> "ereferral_ref".equals(ext.getKey()))) {
            OceanEReferralAttachmentUtil.detachOceanEReferralConsult(
                    Integer.toString(selected.getDocumentNo()), patient, ConsultDocs.DOCTYPE_HRM, attachmentDataDao);
        }
        LogAction.addLogStrict(info, "delete", "consultation HRM attachment", Integer.toString(associationId),
                Integer.toString(patient), "explicit detach");
        return formIsCurrent ? ConsultationEditVersion.current(owner, extensions, attachments) : null;
    }
}
