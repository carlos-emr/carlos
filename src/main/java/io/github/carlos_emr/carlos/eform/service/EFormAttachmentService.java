/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.eform.service;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.SavedEFormAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Replaces what is attached to a saved eForm.
 *
 * @since 2001-01-01
 */
@Service
public class EFormAttachmentService {

    private final DocumentAttachmentManager attachments;
    private final EFormDataDao storedForms;
    private final SecurityInfoManager security;

    public EFormAttachmentService(DocumentAttachmentManager attachments, EFormDataDao storedForms,
            SecurityInfoManager security) {
        this.attachments = attachments;
        this.storedForms = storedForms;
        this.security = security;
    }

    /**
     * What the user has chosen, by kind.
     *
     * @param shownLabs the laboratory reports that were attached when the choice was offered; {@code null} if the
     *                  user was not shown any list of them
     */
    public record Selection(List<String> documents, List<String> labs, List<String> hospitalReports,
            List<String> eForms, List<String> forms, List<String> shownLabs) {
    }

    /**
     * Replaces the attachments of every kind that the user may read. The others stay, because the user was not shown
     * them.
     *
     * @throws org.springframework.dao.OptimisticLockingFailureException if somebody else has changed them meanwhile
     */
    @Transactional
    public void replace(LoggedInInfo user, int fdid, int demographicNo, Selection selection) {
        EFormData letter = storedForms.find(Integer.valueOf(fdid));
        if (letter != null) {
            if (letter.getDemographicId() == null || letter.getDemographicId() != demographicNo) {
                throw new SecurityException("eForm does not match demographic");
            }
            SavedEFormAccess.requireRole(security, user, letter);
        }
        // The eForms come first: they take the lock of the patient, also when none is chosen.
        replace(user, fdid, demographicNo, DocumentType.EFORM, "_eform", selection.eForms());
        replace(user, fdid, demographicNo, DocumentType.DOC, "_edoc", selection.documents());
        if (mayReplaceLabs(user, demographicNo, selection)) {
            attachments.requireUnchangedEFormLabs(user, fdid, demographicNo,
                    selection.shownLabs() == null ? Set.of() : Set.copyOf(selection.shownLabs()));
            replace(user, fdid, demographicNo, DocumentType.LAB, "_lab", selection.labs());
        }
        replace(user, fdid, demographicNo, DocumentType.HRM, "_hrm", selection.hospitalReports());
        replace(user, fdid, demographicNo, DocumentType.FORM, "_form", selection.forms());
    }

    /** An empty choice removes the reports only if the user was shown them and may read those of this patient. */
    private boolean mayReplaceLabs(LoggedInInfo user, int demographicNo, Selection selection) {
        return security.hasPrivilege(user, "_lab", SecurityInfoManager.READ, null)
                && (!selection.labs().isEmpty() || selection.shownLabs() != null
                        && security.hasPrivilege(user, "_lab", SecurityInfoManager.READ, demographicNo));
    }

    private void replace(LoggedInInfo user, int fdid, int demographicNo, DocumentType kind, String right,
            List<String> ids) {
        if (security.hasPrivilege(user, right, SecurityInfoManager.READ, null)) {
            attachments.attachToEForm(user, kind, ids.toArray(String[]::new), user.getLoggedInProviderNo(), fdid,
                    demographicNo);
        }
    }
}
