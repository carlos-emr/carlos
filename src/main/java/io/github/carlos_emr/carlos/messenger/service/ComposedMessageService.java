/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026. Derived from MsgCreateMessageController.java.
 */
package io.github.carlos_emr.carlos.messenger.service;

import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.OscarMsgType;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService.Message;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService.Recipients;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Sends a message that a user has written. The message with its deliveries is one transaction. The link to the patient and
 * the archiving of the message that was answered follow in transactions of their own: a message that has gone out stays,
 * whatever becomes of them, and the user is told what is left to do.
 */
@Service
public class ComposedMessageService {

    /** What a message is stored with when its subject is empty. */
    private static final String NO_SUBJECT = "none";

    private final MessageDeliveryService deliveries;
    private final MessengerDemographicManager patientLinks;
    private final MessagingManager inbox;

    public ComposedMessageService(MessageDeliveryService deliveries, MessengerDemographicManager patientLinks,
            MessagingManager inbox) {
        this.deliveries = deliveries;
        this.patientLinks = patientLinks;
        this.inbox = inbox;
    }

    /**
     * A message as it was written.
     *
     * @param patientNo the patient the message is linked to, or 0
     * @param chartItems the attached items of a chart as XML, or {@code null}
     * @param pdfRecords the attached PDFs, or {@code null}
     * @param pdfPatientNo the patient whose chart the PDFs show
     */
    public record Draft(String subject, String text, List<String> recipients, int patientNo, String chartItems,
            String pdfRecords, int pdfPatientNo) {
    }

    /** Why a message cannot go out as it is. */
    public enum Refusal { PDFS_OF_ANOTHER_PATIENT, PDFS_TOO_LARGE, SUBJECT_TOO_LONG, NO_RECIPIENT, NOT_STORED }

    /** The message was not sent, and nothing is stored. */
    public static class RefusedMessageException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final Refusal refusal;

        public RefusedMessageException(Refusal refusal) {
            super(refusal.name());
            this.refusal = refusal;
        }

        public Refusal getRefusal() {
            return refusal;
        }
    }

    /**
     * Who gets the message, if it can go out.
     *
     * @throws RefusedMessageException if the writer has to change it first
     */
    public Recipients check(LoggedInInfo user, Draft draft) {
        // The patient can be changed after the PDFs were attached.
        if (draft.pdfRecords() != null && draft.pdfPatientNo() != draft.patientNo()) {
            throw new RefusedMessageException(Refusal.PDFS_OF_ANOTHER_PATIENT);
        }
        // The database cuts off what is too long for a column, and says nothing.
        if (!MessageDeliveryService.pdfRecordsFit(draft.pdfRecords())) {
            throw new RefusedMessageException(Refusal.PDFS_TOO_LARGE);
        }
        if (!MessageTbl.subjectFits(subject(draft))) {
            throw new RefusedMessageException(Refusal.SUBJECT_TOO_LONG);
        }
        Recipients recipients = deliveries.find(user, draft.recipients());
        if (recipients.reached().isEmpty()) {
            throw new RefusedMessageException(Refusal.NO_RECIPIENT);
        }
        return recipients;
    }

    private static String subject(Draft draft) {
        String subject = draft.subject() == null ? "" : draft.subject().trim();
        return subject.isEmpty() ? NO_SUBJECT : subject;
    }

    /**
     * Stores a message that was checked before.
     *
     * @param senderName the name that the recipients see
     * @param storageStarts see {@link MessageDeliveryService#send}
     * @return the number of the message
     * @throws RefusedMessageException if the database did not take it
     */
    public int send(LoggedInInfo user, String senderName, Draft draft, Recipients recipients, Runnable storageStarts) {
        Integer messageId = deliveries.send(new Message(subject(draft), draft.text(), senderName, user.getLoggedInProviderNo(),
                draft.chartItems(), draft.pdfRecords(), OscarMsgType.GENERAL_TYPE, null), recipients, storageStarts);
        if (messageId == null) {
            throw new RefusedMessageException(Refusal.NOT_STORED);
        }
        if (recipients.missed() > 0) {
            // Counted and never named: the log carries no provider number.
            MiscUtils.getLogger().warn("Message not delivered to {} of its {} recipients, who are not active providers",
                    recipients.missed(), recipients.chosen());
        }
        return messageId;
    }

    /** @return {@code false} if the message that was sent is not linked to the patient */
    public boolean linkToPatient(LoggedInInfo user, int messageId, int patientNo) {
        try {
            patientLinks.attachDemographicToMessage(user, messageId, patientNo);
            return true;
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("A message was sent and not linked to its patient: {}", LogSafe.exceptionTrace(failure));
            return false;
        }
    }

    /**
     * Archives a message in the inbox of this user, as the Archive button of the inbox does. A message that the user did not
     * receive is left alone.
     *
     * @return {@code false} if the message is still in the inbox
     */
    public boolean archive(LoggedInInfo user, int messageId) {
        try {
            return inbox.setStatusOfMessages(user, List.of((long) messageId), MessageList.STATUS_DELETED) == 0;
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("A reply was sent and the message it answers was not archived: {}", LogSafe.exceptionTrace(failure));
            return false;
        }
    }
}
