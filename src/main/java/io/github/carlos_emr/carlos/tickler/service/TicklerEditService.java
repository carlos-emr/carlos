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
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.tickler.service;

import java.util.Date;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.tickler.service.TicklerEditRefusedException.Reason;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** Changes a tickler: its status, priority, provider, day, attachments and comments, with the history of the changes. */
@Service
public class TicklerEditService {

    private static final Logger logger = MiscUtils.getLogger();

    private final TicklerManager ticklerManager;
    private final SecurityInfoManager securityInfoManager;
    private final TicklerAttachmentService ticklerAttachmentService;

    public TicklerEditService(TicklerManager ticklerManager, SecurityInfoManager securityInfoManager,
            TicklerAttachmentService ticklerAttachmentService) {
        this.ticklerManager = ticklerManager;
        this.securityInfoManager = securityInfoManager;
        this.ticklerAttachmentService = ticklerAttachmentService;
    }

    /**
     * Applies one form to a tickler, wholly or not at all.
     *
     * <p>The tickler is locked before it is read. The comparison with the version of the form and every write see the same
     * record, and a change of another user is neither missed nor written over.</p>
     *
     * @throws TicklerEditRefusedException if the tickler stays as it is, with the reason
     * @throws SecurityException           if the user may not change ticklers of this patient
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void edit(LoggedInInfo user, TicklerEditCommand edit) {
        Tickler tickler = ticklerManager.getTicklerForUpdate(user, edit.ticklerNo());
        if (tickler == null || StringUtils.isBlank(tickler.getCreator())
                || tickler.getDemographicNo() == null || tickler.getDemographicNo() <= 0) {
            throw new TicklerEditRefusedException(Reason.UNUSABLE);
        }
        PatientRecordAccess.require(securityInfoManager, user, tickler.getDemographicNo().toString(), "_tickler", "u");
        if (TicklerEditVersion.isPresent(edit.version()) && !edit.version().trim().equals(TicklerEditVersion.of(tickler))) {
            logger.info("Refused a stale tickler edit: ticklerNo={}", edit.ticklerNo());
            throw new TicklerEditRefusedException(Reason.CHANGED_BY_OTHERS);
        }
        // Before the tickler itself, so that a refused attachment is found before anything else is written.
        if (edit.attachments() != null) {
            setAttachments(user, tickler, edit);
        }
        if (change(tickler, edit, user.getLoggedInProviderNo()) && !ticklerManager.updateTickler(user, tickler)) {
            throw new TicklerEditRefusedException(Reason.UNUSABLE);
        }
    }

    private void setAttachments(LoggedInInfo user, Tickler tickler, TicklerEditCommand edit) {
        try {
            ticklerAttachmentService.syncAttachments(user, tickler, edit.attachments(), edit.renderedAttachments());
        } catch (SecurityException | IllegalArgumentException e) {
            logger.warn("Refused tickler attachments: ticklerNo={}: {}", edit.ticklerNo(), LogSafe.exceptionTrace(e));
            throw new TicklerEditRefusedException(Reason.ATTACHMENTS);
        }
    }

    /** @return whether there is anything to store */
    private static boolean change(Tickler tickler, TicklerEditCommand edit, String provider) {
        Date now = new Date();
        TicklerUpdate original = tickler.getUpdates().isEmpty() ? originalState(tickler) : null;

        boolean commented = StringUtils.isNotEmpty(edit.comment());
        if (commented) {
            TicklerComment comment = new TicklerComment();
            comment.setMessage(edit.comment());
            comment.setTicklerNo(edit.ticklerNo());
            comment.setUpdateDate(now);
            comment.setProviderNo(provider);
            tickler.getComments().add(comment);
            // A comment changes no column of the tickler, so nothing else would set the time.
            tickler.setUpdateDate(now);
        }

        TicklerUpdate update = new TicklerUpdate();
        update.setTicklerNo(tickler.getId());
        update.setUpdateDate(now);
        update.setProviderNo(provider);
        boolean updated = changeFields(tickler, edit, update);

        if (!commented && !updated) {
            return false;
        }
        if (original != null) {
            tickler.getUpdates().add(original);
        }
        if (updated) {
            tickler.getUpdates().add(update);
        }
        return true;
    }

    /** The first entry of the history: the tickler as it was written. */
    private static TicklerUpdate originalState(Tickler tickler) {
        TicklerUpdate original = new TicklerUpdate();
        original.setTicklerNo(tickler.getId());
        original.setProviderNo(tickler.getCreator());
        original.setUpdateDate(tickler.getUpdateDate());
        original.copyOriginalState(tickler);
        original.setAssignedTo(tickler.getTaskAssignedTo());
        original.setServiceDate(tickler.getServiceDate());
        return original;
    }

    /** @return whether a field has another value; the history entry gets the new ones */
    private static boolean changeFields(Tickler tickler, TicklerEditCommand edit, TicklerUpdate update) {
        boolean updated = false;
        if (edit.status() != tickler.getStatus()) {
            update.setStatusAsChar(edit.status().name().charAt(0));
            tickler.setStatus(edit.status());
            updated = true;
        }
        if (edit.priority() != tickler.getPriority()) {
            update.setPriority(edit.priority().name());
            tickler.setPriority(edit.priority());
            updated = true;
        }
        if (!edit.assignedTo().equals(tickler.getTaskAssignedTo())) {
            update.setAssignedTo(edit.assignedTo());
            tickler.setTaskAssignedTo(edit.assignedTo());
            updated = true;
        }
        // The form knows the day only: the same day keeps the stored time.
        if (tickler.getServiceDate() == null || !DateUtils.isSameDay(edit.serviceDate(), tickler.getServiceDate())) {
            update.setServiceDate(edit.serviceDate());
            tickler.setServiceDate(edit.serviceDate());
            updated = true;
        }
        return updated;
    }
}
