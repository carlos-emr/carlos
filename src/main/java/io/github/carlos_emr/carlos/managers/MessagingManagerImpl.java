/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;


import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.MsgDemoMap;
import io.github.carlos_emr.carlos.commn.model.OscarCommLocations;

import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MessengerSystemMessage;
import io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService.Message;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService.Recipients;
import io.github.carlos_emr.carlos.messenger.util.LocalMessageRecipients;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


@Service
public class MessagingManagerImpl implements MessagingManager {

    private static final Logger logger = MiscUtils.getLogger();

    @Autowired
    private MessageListDao messageListDao;
    @Autowired
    private MessageTblDao messageTblDao;
    @Autowired
    private SecurityInfoManager securityInfoManager;
    @Autowired
    private OscarCommLocationsDao oscarCommLocationsDao;
    @Autowired
    private MessengerDemographicManager messengerDemographicManager;
    @Autowired
    private MessageDeliveryService messageDeliveryService;
    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * PREFERRED METHOD
     * Get the entire inbox for the logged-in provider only.
     * Results can be reduced by specifying the message status and/or a result limit.
     *
     * @param loggedInInfo the logged in user information
     * @param messageStatus the message status to filter by
     * @param offset the offset for pagination
     * @param limit the limit for pagination
     * @return list of display messages
     */
    public List<MsgDisplayMessage> getInbox(LoggedInInfo loggedInInfo, String messageStatus, int offset, int limit) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        List<MessageList> messageList = getMyInboxMessages(loggedInInfo, loggedInInfo.getLoggedInProviderNo(), messageStatus, offset, limit);
        List<MsgDisplayMessage> inboxMessages = new ArrayList<MsgDisplayMessage>();
        for (MessageList messageItem : messageList) {
            MsgDisplayMessage msgDisplayMessage = getInboxMessage(loggedInInfo, (int) messageItem.getMessage());
            inboxMessages.add(msgDisplayMessage);
        }

        return inboxMessages;
    }

    public MsgDisplayMessage getInboxMessage(LoggedInInfo loggedInInfo, int messageId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        MessageTbl messageTbl = getMessage(loggedInInfo, messageId);
        MsgDisplayMessage msgDisplayMessage = MsgDisplayMessage.of(messageTbl);
        msgDisplayMessage.setNameage(messengerDemographicManager.getAttachedDemographicNamesAndAges(loggedInInfo, messageTbl.getId()));

        return msgDisplayMessage;
    }

    public MessageTbl getMessage(LoggedInInfo loggedInInfo, int messageId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }
        return messageTblDao.find(messageId);
    }

    public List<MessageList> getMyInboxMessages(LoggedInInfo loggedInInfo, String providerNo, int offset, int limit) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        return getMyInboxMessages(loggedInInfo, providerNo, null, offset, limit);
    }

    public List<MessageList> getMyInboxMessages(LoggedInInfo loggedInInfo, String providerNo, String status, int offset, int limit) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        List<MessageList> msgs = messageListDao.search(providerNo, status, offset, limit);

        for (MessageList msg : msgs) {
            LogAction.addLogSynchronous(loggedInInfo, "MessagingManager.getMyInboxMessages", "msglistid=" + msg.getId());
        }

        return msgs;
    }

    public List<MessageTbl> getMessagesLinkedToDemographic(LoggedInInfo loggedInInfo, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        List<MsgDemoMap> msgDemoMapList = messengerDemographicManager.getMessageMapByDemographicNo(loggedInInfo, demographicNo);
        List<MessageTbl> messageTblList = new ArrayList<MessageTbl>();
        if (msgDemoMapList != null) {
            for (MsgDemoMap msgDemoMap : msgDemoMapList) {
                MessageTbl messageTbl = getMessage(loggedInInfo, msgDemoMap.getMessageID());
                messageTblList.add(messageTbl);
            }
        }

        sortByDate(messageTblList);

        return messageTblList;
    }

    public Integer getMyInboxMessagesCount(LoggedInInfo loggedInInfo, String providerNo, String status) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        Integer result = messageListDao.searchAndReturnTotal(providerNo, status);

        return result;
    }

    public int getMyInboxMessageCount(LoggedInInfo loggedInInfo, String providerNo, boolean onlyWithPatientAttached) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        if (!onlyWithPatientAttached) {
            return getMyInboxMessagesCount(loggedInInfo, providerNo, MessageList.STATUS_NEW);
        } else {

            return getCountNewMessagesDemographicAttached(loggedInInfo, providerNo);
        }
    }

    /**
     * This is a short cut hack that returns a proper count in situations when multiple demographics are
     * attached to a single message. This is because Hibernate does not handle SQL methods such as GROUP BY and DISTINCT
     * This method can be eliminated if/when JPA is upgraded or joins are used in the DB model.
     *
     * @param loggedInInfo
     * @param providerNo
     * @return
     */
    public int getCountNewMessagesDemographicAttached(LoggedInInfo loggedInInfo, String providerNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        int count = 0;
        // get all messages by provider.
        List<MessageList> messageList = messageListDao.findUnreadByProvider(providerNo);

        if (messageList != null) {
            for (MessageList message : messageList) {
                List<MsgDemoMap> msgDemoMap = messengerDemographicManager.getAttachedDemographicList(loggedInInfo, (int) message.getMessage());
                if (msgDemoMap != null && msgDemoMap.size() > 0) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Get the count of all messages attached to the given demographic Id.
     *
     * @param loggedInInfo
     * @param demographicNo
     * @return
     */
    public int getInboxCountByDemographicNo(LoggedInInfo loggedInInfo, int demographicNo) {
        List<MsgDemoMap> demoMap = messengerDemographicManager.getMessageMapByDemographicNo(loggedInInfo, demographicNo);
        if (demoMap != null) {
            return demoMap.size();
        }
        return 0;
    }

    /**
     * Change the status of a message (sent, read, del, new)
     *
     * @param loggedInInfo the logged in user information
     * @param messageList the message list to update
     * @param status the new status
     * @return the message ID
     */
    @Transactional
    public Long setMessageStatus(LoggedInInfo loggedInInfo, MessageList messageList, String status) {
        return applyMessageStatus(loggedInInfo, messageList, status);
    }

    private Long applyMessageStatus(LoggedInInfo loggedInInfo, MessageList messageList, String status) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.UPDATE, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        messageList.setStatus(status);
        messageListDao.merge(messageList);
        return messageList.getMessage();
    }

    /**
     * Set the message opened by this local provider from new to read. Only messages with a
     * local destination are updated.
     *
     * @param loggedInInfo
     * @param messageId
     * @param providerNo
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Transactional
    public void setMessageRead(LoggedInInfo loggedInInfo, Long messageId, String providerNo) {
        Set<Integer> localLocations = LocalMessageRecipients.locationIds(oscarCommLocationsDao);
        List<MessageList> messageList = messageListDao.findByProviderNoAndMessageNo(providerNo, messageId);
        for (MessageList message : messageList) {
            if (!MessageList.STATUS_DELETED.equalsIgnoreCase(message.getStatus())
                    && !MessageList.STATUS_SENT.equalsIgnoreCase(message.getStatus())
                    && LocalMessageRecipients.includes(message, localLocations)) {
                applyMessageStatus(loggedInInfo, message, MessageList.STATUS_READ);
            }
        }
    }

    /**
     * Archives only this provider's local recipient rows, preserving remote providers with the
     * same provider number and other facilities' delivery state.
     *
     * @param loggedInInfo LoggedInInfo the authenticated mailbox owner
     * @param messageId int the message whose local mailbox entries should be archived
     */
    @Transactional
    public void deleteMessage(LoggedInInfo loggedInInfo, int messageId) {
        Set<Integer> localLocations = LocalMessageRecipients.locationIds(oscarCommLocationsDao);
        List<MessageList> messageList = messageListDao.findByProviderNoAndMessageNo(loggedInInfo.getLoggedInProviderNo(), (long) messageId);
        for (MessageList message : messageList) {
            if (LocalMessageRecipients.includes(message, localLocations)) {
                applyMessageStatus(loggedInInfo, message, MessageList.STATUS_DELETED);
            }
        }
    }

    // Each message is a change of its own: no transaction holds them together, so the others stay changed when one fails.
    @Override
    public int setStatusOfMessages(LoggedInInfo loggedInInfo, List<Long> messageIds, String status) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }
        Set<Integer> localLocations = LocalMessageRecipients.locationIds(oscarCommLocationsDao);
        int unchanged = 0;
        for (Long messageId : messageIds) {
            if (!setStatusOfMessage(loggedInInfo, messageId, status, localLocations)) {
                unchanged++;
            }
        }
        return unchanged;
    }

    private boolean setStatusOfMessage(LoggedInInfo loggedInInfo, Long messageId, String status, Set<Integer> localLocations) {
        if (messageId == null || messageId <= 0) {
            return false;
        }
        try {
            TransactionTemplate each = new TransactionTemplate(transactionManager);
            each.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            return Boolean.TRUE.equals(each.execute(tx -> {
                List<MessageList> received = messageListDao.findByProviderNoAndMessageNo(loggedInInfo.getLoggedInProviderNo(), messageId);
                List<MessageList> receivedHere = received.stream()
                        .filter(message -> LocalMessageRecipients.includes(message, localLocations)).toList();
                for (MessageList message : receivedHere) {
                    message.setStatus(status);
                    messageListDao.merge(message);
                }
                return received.isEmpty() || !receivedHere.isEmpty();
            }));
        } catch (DataAccessException failure) {
            logger.error("The status of message {} was not changed: {}", messageId, LogSafe.exceptionTrace(failure));
            return false;
        }
    }

    public String getLabRecallMsgSubjectPref(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        String subject = "";
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserPropertyDAO userPropertyDao = SpringUtils.getBean(UserPropertyDAO.class);
        UserProperty prop = userPropertyDao.getProp(providerNo, UserProperty.LAB_RECALL_MSG_SUBJECT);
        if (prop == null) {
            // A subject saved by Lab Recall Settings before #4720 is under the old name.
            prop = userPropertyDao.getProp(providerNo, UserProperty.LAB_RECALL_MSG_SUBJECT_LEGACY);
        }

        if (prop != null) {
            subject = prop.getValue();
        }

        return subject;
    }

    public String getLabRecallDelegatePref(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        String delegate = "";
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        UserPropertyDAO userPropertyDao = SpringUtils.getBean(UserPropertyDAO.class);
        UserProperty prop = userPropertyDao.getProp(providerNo, UserProperty.LAB_RECALL_DELEGATE);

        if (prop != null) {
            delegate = prop.getValue();
        }

        return delegate;
    }

    public String getDelegateName(String delegate) {

        String delegateName = "";
        ProviderDataDao dao = SpringUtils.getBean(ProviderDataDao.class);
        ProviderData pd = dao.findByProviderNo(delegate);
        // The lab recall delegate is a saved preference and can name a provider record that has
        // since been removed; opening Lab Recall then failed with HTTP 500 (#6934, BUG-D14-07).
        if (pd == null) {
            return delegateName;
        }

        delegateName = pd.getLastName() + ", " + pd.getFirstName();

        return delegateName;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The id is returned whether or not the message links patients: the Bulk Patient Dashboard
     * reports from it whether its notice reached a provider.</p>
     */
    @Override
    public Integer sendSystemMessage(LoggedInInfo loggedInInfo, MessengerSystemMessage systemMessage) {
        return sendSystemMessage(loggedInInfo, systemMessage, false);
    }

    /** {@inheritDoc} */
    @Override
    public Integer sendSystemMessageToEveryRecipient(LoggedInInfo loggedInInfo, MessengerSystemMessage systemMessage) {
        return sendSystemMessage(loggedInInfo, systemMessage, true);
    }

    private Integer sendSystemMessage(LoggedInInfo loggedInInfo, MessengerSystemMessage systemMessage,
                                      boolean everyRecipient) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        if (systemMessage.getRecipients() == null || systemMessage.getRecipients().length == 0) {
            // no recipients
            return null;
        }

        Recipients recipients = messageDeliveryService.find(loggedInInfo, Arrays.asList(systemMessage.getRecipients()));
        // A deactivated or unknown provider cannot receive a message. The ordinary send leaves them
        // out and still writes the message for the others; its callers (eForm notices, the bulk
        // patient dashboard) learn nothing of the omission, so the log says so. A caller that needs
        // every recipient gets null instead, and nothing is written. The log names neither the
        // recipients nor the subject, which can identify a patient.
        int unavailable = recipients.missed();
        if (recipients.reached().isEmpty()) {
            logger.warn("System message not sent: none of its {} recipient(s) is an active provider", unavailable);
            return null;
        }
        if (unavailable > 0 && everyRecipient) {
            logger.warn("System message not sent: {} of its {} recipients are not active providers,"
                    + " and it must reach all of them", unavailable, recipients.chosen());
            return null;
        }
        if (unavailable > 0) {
            logger.warn("System message not delivered to {} of its {} recipients, who are not active providers",
                    unavailable, recipients.chosen());
        }
        Integer messageId = messageDeliveryService.send(new Message(
                systemMessage.getSubject(),
                systemMessage.getMessage(),
                systemMessage.getSentBy(),
                systemMessage.getSentByNo(),
                systemMessage.getAttachment(),
                systemMessage.getPdfAttachment(),
                systemMessage.getType(),
                systemMessage.getType_link()), recipients, () -> { });

        if (messageId != null && systemMessage.getAttachedDemographicNo() != null) {
            messengerDemographicManager.attachDemographicToMessage(loggedInInfo, messageId, systemMessage.getAttachedDemographicNo());
        }

        return messageId;
    }

    /**
     * Attach all providers that should receive this message.
     *
     * @param loggedInInfo the logged in user information
     * @param messageId the message ID
     * @param contactIdentifier array of contact identifiers
     * @param status the message status
     */
    public void addRecipientsToMessage(LoggedInInfo loggedInInfo, int messageId, ContactIdentifier[] contactIdentifier, String status) {
        for (ContactIdentifier contact : contactIdentifier) {
            addRecipientToMessage(loggedInInfo, messageId, contact, status);
        }
    }

    public void addRecipientsToMessage(LoggedInInfo loggedInInfo, int messageId, ContactIdentifier[] contactIdentifier) {
        addRecipientsToMessage(loggedInInfo, messageId, contactIdentifier, MessageList.STATUS_NEW);
    }

    public void addRecipientToMessage(LoggedInInfo loggedInInfo, int messageId, ContactIdentifier contactIdentifier) {
        addRecipientToMessage(loggedInInfo, messageId, contactIdentifier.getContactId(), contactIdentifier.getClinicLocationNo(), contactIdentifier.getFacilityId(), MessageList.STATUS_NEW);
    }

    public void addRecipientToMessage(LoggedInInfo loggedInInfo, int messageId, ContactIdentifier contactIdentifier, String status) {
        addRecipientToMessage(loggedInInfo, messageId, contactIdentifier.getContactId(), contactIdentifier.getClinicLocationNo(), contactIdentifier.getFacilityId(), status);
    }

    public void addRecipientsToMessage(LoggedInInfo loggedInInfo, int messageId, String[] providerNoArray, int clinicLocationNo, int facilityId, int sourceFacilityId) {
        addRecipientsToMessage(loggedInInfo, messageId, providerNoArray, clinicLocationNo, facilityId, sourceFacilityId, MessageList.STATUS_NEW);
    }

    public void addRecipientsToMessage(LoggedInInfo loggedInInfo, int messageId, String[] providerNoArray, int clinicLocationNo, int facilityId, int sourceFacilityId, String status) {
        for (String providerNo : providerNoArray) {
            addRecipientToMessage(loggedInInfo, messageId, providerNo, clinicLocationNo, facilityId, sourceFacilityId, status);
        }
    }

    public void addRecipientToMessage(LoggedInInfo loggedInInfo, int messageId, String providerNo, int clinicLocationNo, int facilityId, int sourceFacilityId) {
        addRecipientToMessage(loggedInInfo, messageId, providerNo, clinicLocationNo, facilityId, sourceFacilityId, MessageList.STATUS_NEW);
    }

    public void addRecipientToMessage(LoggedInInfo loggedInInfo, int messageId, String providerNo, int clinicLocationNo, int facilityId, int sourceFacilityId, String status) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        MessageList messageList = new MessageList();
        messageList.setMessage(messageId);
        messageList.setProviderNo(providerNo);
        messageList.setStatus(status);
        messageList.setRemoteLocation(clinicLocationNo);
        messageList.setDestinationFacilityId(facilityId);
        messageList.setSourceFacilityId(sourceFacilityId);
        messageListDao.persist(messageList);
    }

    public void addRecipientToMessage(LoggedInInfo loggedInInfo, int messageId, String providerNo, int clinicLocationNo, int facilityId) {
        addRecipientToMessage(loggedInInfo, messageId, providerNo, clinicLocationNo, facilityId, MessageList.STATUS_NEW);
    }

    public void addRecipientToMessage(LoggedInInfo loggedInInfo, int messageId, String providerNo, int clinicLocationNo, int facilityId, String status) {
        addRecipientToMessage(loggedInInfo, messageId, providerNo, clinicLocationNo, facilityId, 0, status);
    }

    /**
     * Returns all reply recipients for the given message, including the original sender.
     */
    public final List<ContactIdentifier> getAllMessageReplyRecipients(LoggedInInfo loggedInInfo, final MessageTbl messageTbl) {

        List<ContactIdentifier> contactIdentifierList = new ArrayList<ContactIdentifier>();
        List<ContactIdentifier> sender = getReplyToSender(loggedInInfo, messageTbl);
        List<ContactIdentifier> localCopyTo = getAllLocalReplyRecipients(loggedInInfo, messageTbl.getId());
        List<ContactIdentifier> remoteCopyTo = getAllRemoteReplyRecipients(loggedInInfo, messageTbl.getId());

        if (sender != null) {
            contactIdentifierList.addAll(sender);
        }

        if (localCopyTo != null) {
            contactIdentifierList.addAll(localCopyTo);
        }

        if (remoteCopyTo != null) {
            contactIdentifierList.addAll(remoteCopyTo);
        }

        return contactIdentifierList;
    }

    /**
     * Returns all reply recipients for the given message, including the original sender.
     */
    public List<ContactIdentifier> getAllMessageReplyRecipients(LoggedInInfo loggedInInfo, int messageId) {
        MessageTbl messageTbl = getMessage(loggedInInfo, messageId);
        return getAllMessageReplyRecipients(loggedInInfo, messageTbl);
    }

    /**
     * Get the only the sender's identifier for a message reply.
     *
     * @param loggedInInfo
     * @param messageId
     * @return
     */
    public List<ContactIdentifier> getReplyToSender(LoggedInInfo loggedInInfo, int messageId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        MessageTbl messageTbl = getMessage(loggedInInfo, messageId);
        return getReplyToSender(loggedInInfo, messageTbl);
    }

    public List<ContactIdentifier> getReplyToSender(LoggedInInfo loggedInInfo, MessageTbl messageTbl) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }
        // add the primary sender
        List<ContactIdentifier> contactIdentifierList = new ArrayList<ContactIdentifier>();
        String providerNo = messageTbl.getSentByNo();
        int clinicLocationNo = messageTbl.getSentByLocation();

        ContactIdentifier contactIdentifier = new ContactIdentifier();
        contactIdentifier.setContactId(providerNo);
        contactIdentifier.setClinicLocationNo(clinicLocationNo);

        contactIdentifierList.add(contactIdentifier);
        return contactIdentifierList;
    }


    /**
     * Recipients that were copied in on the message that have an origin in the client from where
     * the reply is originating.
     *
     * @param loggedInInfo
     * @param messageId
     * @return
     */
    public List<ContactIdentifier> getAllLocalReplyRecipients(LoggedInInfo loggedInInfo, int messageId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        List<MessageList> messageList = messageListDao.findAllByMessageNoAndLocationNo((long) messageId, getCurrentLocationId());
        List<ContactIdentifier> contactIdentifierList = new ArrayList<ContactIdentifier>();
        for (MessageList message : messageList) {
            if (!loggedInInfo.getLoggedInProviderNo().equals(message.getProviderNo())) {
                ContactIdentifier contactIdentifier = new ContactIdentifier();
                contactIdentifier.setClinicLocationNo(message.getRemoteLocation());
                contactIdentifier.setContactId(message.getProviderNo());
                contactIdentifier.setFacilityId(0);
                contactIdentifierList.add(contactIdentifier);
            }
        }
        return contactIdentifierList;
    }

    /**
     * Recipients that were copied in on the message with a non-local destination facility.
     *
     * @param loggedInInfo
     * @param messageId
     * @return
     */
    public List<ContactIdentifier> getAllRemoteReplyRecipients(LoggedInInfo loggedInInfo, int messageId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        List<MessageList> messageList = messageListDao.findByMessage((long) messageId);
        List<ContactIdentifier> contactIdentifierList = new ArrayList<ContactIdentifier>();
        int currentLocationId = getCurrentLocationId();
        for (MessageList message : messageList) {
            if (message.getRemoteLocation() != currentLocationId) {
                ContactIdentifier contactIdentifier = new ContactIdentifier();
                contactIdentifier.setClinicLocationNo(message.getRemoteLocation());
                contactIdentifier.setContactId(message.getProviderNo());

                // assuming that this facility id is always 0
                if (message.getSourceFacilityId() > 0) {
                    contactIdentifier.setFacilityId(message.getSourceFacilityId());
                } else {
                    contactIdentifier.setFacilityId(message.getDestinationFacilityId());
                }

                contactIdentifierList.add(contactIdentifier);
            }
        }
        return contactIdentifierList;
    }

    /**
     * Save the message content.
     *
     * @param loggedInInfo
     * @param messageTbl
     * @return
     */
    public Integer saveMessage(LoggedInInfo loggedInInfo, MessageTbl messageTbl) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        messageTblDao.persist(messageTbl);
        return messageTbl.getId();
    }

    /**
     * Get the current address book location id for this clinic from the oscarcommlocations table.
     *
     * @return
     */
    public int getCurrentLocationId() {
        int currentLocationId = 0;
        List<OscarCommLocations> oscarCommLocations = oscarCommLocationsDao.findByCurrent1(1);
        Integer oscarCommLocationsID = null;

        // A query returns an empty list, never null. With no location marked current this failed
        // with an IndexOutOfBoundsException instead of returning 0.
        if (oscarCommLocations != null && !oscarCommLocations.isEmpty()) {
            oscarCommLocationsID = oscarCommLocations.get(0).getId();
        }

        if (oscarCommLocationsID != null) {
            currentLocationId = oscarCommLocationsID;
        }
        return currentLocationId;
    }

    private static final void sortByDate(List<MessageTbl> list) {
        Collections.sort(list, new Comparator<MessageTbl>() {
            public int compare(MessageTbl mt1, MessageTbl mt2) {
                java.util.Date datetime1 = combineDateTime(mt1.getDate(), mt1.getTime());
                java.util.Date datetime2 = combineDateTime(mt2.getDate(), mt2.getTime());
                return Long.valueOf(datetime2.getTime()).compareTo(datetime1.getTime());
            }
        });
    }

    /**
     * Combines the separate date and time columns of a Message into a single object.
     *
     * @param date
     * @param time
     * @return
     */
    private static final java.util.Date combineDateTime(final java.util.Date date,
                                                        final java.util.Date time) {

        Calendar calendar = Calendar.getInstance();
        Calendar calendarDate = Calendar.getInstance();
        Calendar timeMerge = Calendar.getInstance();
        calendarDate.clear();
        calendarDate.setTime(date);
        timeMerge.clear();
        timeMerge.setTime(time);
        calendar.clear();
        calendar.set(calendarDate.get(Calendar.YEAR), calendarDate.get(Calendar.MONTH), calendarDate.get(Calendar.DATE),
                timeMerge.get(Calendar.HOUR_OF_DAY), timeMerge.get(Calendar.MINUTE), timeMerge.get(Calendar.SECOND));

        return calendar.getTime();
    }

    public static final List<ContactIdentifier> createContactIdentifierList(final String[] compositeContactIdArray) {

        List<ContactIdentifier> contactIdentifierList = new ArrayList<ContactIdentifier>();

        if (compositeContactIdArray == null) {
            return contactIdentifierList;
        }

        for (String compositeContactId : compositeContactIdArray) {
            ContactIdentifier contactIdentifier = new ContactIdentifier(compositeContactId);
            contactIdentifierList.add(contactIdentifier);
        }

        return contactIdentifierList;
    }

}
