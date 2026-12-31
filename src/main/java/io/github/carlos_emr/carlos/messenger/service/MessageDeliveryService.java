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
 * Modifications by CARLOS Contributors, 2026. Derived from MsgMessageData.java.
 */
package io.github.carlos_emr.carlos.messenger.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.OscarCommLocations;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;
import io.github.carlos_emr.carlos.messenger.util.MsgStringQuote;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Finds out who can get a message, and stores the message with one row for each of them. */
@Service
public class MessageDeliveryService {

    private final MessengerGroupManager contacts;
    private final OscarCommLocationsDao locations;
    private final MessageTblDao messages;
    private final MessageListDao deliveries;

    public MessageDeliveryService(MessengerGroupManager contacts, OscarCommLocationsDao locations, MessageTblDao messages,
            MessageListDao deliveries) {
        this.contacts = contacts;
        this.locations = locations;
        this.messages = messages;
        this.deliveries = deliveries;
    }

    /**
     * Who gets a message.
     *
     * @param reached the active providers among those who were chosen
     * @param chosen how many were chosen, each counted once
     */
    public record Recipients(List<MsgProviderData> reached, int chosen) {

        public int missed() {
            return chosen - reached.size();
        }

        /** Their names in the form in which a message keeps them: {@code Sam FAKE-Doe, Pat FAKE-Roe.} */
        public String names() {
            return reached.stream().map(Recipients::name).collect(Collectors.joining(", ", "", "."));
        }

        private static String name(MsgProviderData provider) {
            return (provider.getFirstName().isEmpty() ? "" : provider.getFirstName() + " ") + provider.getLastName();
        }
    }

    /**
     * What is stored of a message.
     *
     * @param chartItems items of a chart as XML, or {@code null}
     * @param pdfRecords the {@code <PDF>} records of documents, or {@code null}
     * @param type a number of {@code OscarMsgType}
     * @param typeLink what a message of this type leads to, or {@code null}
     */
    public record Message(String subject, String text, String senderName, String senderNo, String chartItems,
            String pdfRecords, Integer type, String typeLink) {
    }

    /**
     * A provider who has left the clinic gets no message, and neither does an id that cannot be read. Both count as chosen,
     * so that the sender can be told.
     *
     * @param ids provider numbers, or composite ids of {@link ContactIdentifier}
     */
    public Recipients find(LoggedInInfo user, Collection<String> ids) {
        Set<String> chosen = new LinkedHashSet<>(ids);
        List<MsgProviderData> reached = new ArrayList<>();
        for (String id : chosen) {
            ContactIdentifier contact = ContactIdentifier.read(id);
            MsgProviderData provider = contact == null ? null : contacts.getMemberData(user, contact);
            if (provider != null) {
                reached.add(provider);
            }
        }
        return new Recipients(reached, chosen.size());
    }

    /**
     * Stores the message and its deliveries, or nothing.
     *
     * @param storageStarts is told when the transaction has begun and nothing is stored yet
     * @return the number of the message, or {@code null} if the database gave it none and nothing is stored
     * @throws IllegalArgumentException if the PDFs are larger than a message holds
     */
    @Transactional
    public Integer send(Message message, Recipients recipients, Runnable storageStarts) {
        storageStarts.run();
        MessageTbl stored = new MessageTbl();
        stored.setDate(new Date());
        stored.setTime(new Date());
        stored.setMessage(message.text());
        stored.setSubject(message.subject());
        stored.setSentBy(message.senderName());
        stored.setSentTo(recipients.names());
        stored.setSentByNo(message.senderNo());
        stored.setSentByLocation(locationNo());
        stored.setAttachment(message.chartItems() == null ? null : quoted(message.chartItems()));
        stored.setType(message.type());
        stored.setType_link(message.typeLink());
        if (message.pdfRecords() != null) {
            stored.setPdfAttachment(storedForm(message.pdfRecords()));
        }
        messages.persist(stored);
        if (stored.getId() == null) {
            return null;
        }
        for (MsgProviderData provider : recipients.reached()) {
            MessageList delivery = new MessageList();
            delivery.setMessage(stored.getId());
            delivery.setProviderNo(provider.getId().getContactId());
            delivery.setStatus(MessageList.STATUS_NEW);
            delivery.setRemoteLocation(provider.getId().getClinicLocationNo());
            delivery.setDestinationFacilityId(provider.getId().getFacilityId());
            deliveries.persist(delivery);
        }
        return stored.getId();
    }

    /** The address book location of this clinic, or 0 if none is marked as the current one. */
    private int locationNo() {
        List<OscarCommLocations> current = locations.findByCurrent1(1);
        return current == null || current.isEmpty() || current.getFirst().getId() == null ? 0 : current.getFirst().getId();
    }

    /**
     * Whether PDF records fit a message. A message is stored with a backslash before each backslash and apostrophe, so
     * records that fit as they were chosen can be too large as they are stored.
     *
     * @param pdfRecords the records as chosen, or {@code null}
     */
    public static boolean pdfRecordsFit(String pdfRecords) {
        return storedSize(pdfRecords) <= MessageTbl.PDF_ATTACHMENT_MAX_BYTES;
    }

    /** The bytes that PDF records take in the database. */
    public static int storedSize(String pdfRecords) {
        return pdfRecords == null ? 0 : quoted(pdfRecords).getBytes(StandardCharsets.UTF_8).length;
    }

    private static String quoted(String attachment) {
        return new MsgStringQuote().q(attachment);
    }

    /** The database would cut longer records off without a word, in the middle of a PDF. */
    private static byte[] storedForm(String pdfRecords) {
        byte[] bytes = quoted(pdfRecords).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MessageTbl.PDF_ATTACHMENT_MAX_BYTES) {
            throw new IllegalArgumentException("The PDF attachments of a message are longer than a message holds ("
                    + bytes.length + " bytes)");
        }
        return bytes;
    }
}
