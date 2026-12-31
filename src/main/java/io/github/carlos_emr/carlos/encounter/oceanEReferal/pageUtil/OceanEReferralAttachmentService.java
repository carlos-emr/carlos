/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Stores the attachments of an Ocean referral: those that wait for Ocean, and those of a stored referral. */
@Service
public class OceanEReferralAttachmentService {
    /** What the audit log calls the attachments that wait for Ocean. */
    private static final String AUDIT_CONTENT = "eReferral attachments";

    /**
     * eForms come first: attaching them locks the patient, and every writer that also locks a consultation takes the
     * patient first.
     */
    private static final List<DocumentType> ATTACHABLE_TYPES = List.of(
            DocumentType.EFORM,
            DocumentType.DOC,
            DocumentType.LAB,
            DocumentType.HRM);

    private final DocumentAttachmentManager documentAttachmentManager;
    private final EReferAttachmentDao waitingBatches;
    private final TransactionTemplate transaction;

    public OceanEReferralAttachmentService(DocumentAttachmentManager documentAttachmentManager,
            EReferAttachmentDao waitingBatches, PlatformTransactionManager transactionManager) {
        this.documentAttachmentManager = documentAttachmentManager;
        this.waitingBatches = waitingBatches;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    boolean isBatchWaiting(Integer patient) {
        return waitingBatches.getRecentByDemographic(patient, waitingSince()) != null;
    }

    /** Ocean fetches a batch within an hour or not at all. */
    private static Date waitingSince() {
        return Date.from(Instant.now().minus(1, ChronoUnit.HOURS));
    }

    /**
     * Queues the attachments of a new referral. The batches and their audit rows stand or fall together, because Ocean
     * may fetch a batch at any time.
     *
     * @param removeWaiting whether the batches of earlier referrals are taken out first
     * @return the number of the batch; {@code null} if there is nothing to queue
     */
    Integer queue(LoggedInInfo user, Integer patient, OceanAttachmentSelection selection, boolean removeWaiting) {
        return transaction.execute(_ -> {
            int removed = removeWaiting ? waitingBatches.archiveWaiting(patient, waitingSince()) : 0;
            if (removed > 0) {
                LogAction.addLogStrict(user, LogConst.ARCHIVE, AUDIT_CONTENT, null, String.valueOf(patient),
                        "waiting batches removed: " + removed);
            }
            return selection.isEmpty() ? null : queue(user, patient, selection);
        });
    }

    private Integer queue(LoggedInInfo user, Integer patient, OceanAttachmentSelection selection) {
        EReferAttachment batch = new EReferAttachment(patient);
        batch.setAttachments(selection.attachments().stream()
                .map(attachment -> new EReferAttachmentData(batch, attachment.number(), attachment.type().getType()))
                .collect(Collectors.toList()));
        EReferAttachment saved = waitingBatches.saveEntity(batch);
        Integer number = saved != null ? saved.getId() : batch.getId();
        LogAction.addLogStrict(user, LogConst.ADD, AUDIT_CONTENT, String.valueOf(number), String.valueOf(patient),
                selection.attachments().stream()
                        .map(attachment -> attachment.type().getType() + attachment.number())
                        .collect(Collectors.joining(", ", "queued for Ocean: ", "")));
        return number;
    }

    /**
     * Replaces the attachments of a stored referral. The selection is checked first, and again under the locks of each
     * write. All kinds are saved or none, or the referral would keep a part of a selection that was refused.
     *
     * @throws DocumentAttachmentManager.OceanLabSourceException if a lab is not from HL7
     * @throws SecurityException                                 if the user may not use one of the records
     * @throws IllegalArgumentException                          if one of the records is not the patient's
     */
    void replace(LoggedInInfo user, Integer referral, Integer patient, OceanAttachmentSelection selection) {
        Map<DocumentType, String[]> selected = new EnumMap<>(DocumentType.class);
        ATTACHABLE_TYPES.forEach(type -> selected.put(type, selection.selected(type)));
        documentAttachmentManager.verifyConsultAttachments(user, referral, patient, selected, Boolean.TRUE);
        transaction.executeWithoutResult(_ -> ATTACHABLE_TYPES.forEach(type ->
                documentAttachmentManager.attachToConsult(user, type, selected.get(type), user.getLoggedInProviderNo(),
                        referral, patient, Boolean.TRUE)));
    }
}
