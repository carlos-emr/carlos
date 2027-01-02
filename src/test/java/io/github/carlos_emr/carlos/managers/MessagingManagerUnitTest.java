/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
 * Maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MessengerSystemMessage;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link MessagingManagerImpl} provider messaging business logic.
 *
 * <p>Tests security enforcement, inbox retrieval, message status management,
 * recipient routing, reply logic, and helper methods.</p>
 *
 * @since 2026-03-31
 * @see MessagingManagerImpl
 * @see MessagingManager
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MessagingManager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("messaging")
@SuppressWarnings("java:S8692")
class MessagingManagerUnitTest extends CarlosUnitTestBase {

    @Mock private MessageListDao mockMessageListDao;
    @Mock private MessageTblDao mockMessageTblDao;
    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private OscarCommLocationsDao mockOscarCommLocationsDao;
    @Mock private MessengerDemographicManager mockMessengerDemographicManager;

    private MessagingManagerImpl manager;
    private RecordingTransactionManager transactions;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        registerMock(MessageListDao.class, mockMessageListDao);
        registerMock(MessageTblDao.class, mockMessageTblDao);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(OscarCommLocationsDao.class, mockOscarCommLocationsDao);
        registerMock(MessengerDemographicManager.class, mockMessengerDemographicManager);
        // Register for SpringUtils.getBean calls in getLabRecallMsgSubjectPref/getLabRecallDelegatePref
        registerMock(UserPropertyDAO.class, mock(UserPropertyDAO.class));
        registerMock(ProviderDataDao.class, mock(ProviderDataDao.class));

        transactions = new RecordingTransactionManager();
        manager = new MessagingManagerImpl();
        injectDependency(manager, "messageListDao", mockMessageListDao);
        injectDependency(manager, "messageTblDao", mockMessageTblDao);
        injectDependency(manager, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(manager, "oscarCommLocationsDao", mockOscarCommLocationsDao);
        injectDependency(manager, "messengerDemographicManager", mockMessengerDemographicManager);
        injectDependency(manager, "transactionManager", transactions);

        loggedInInfo = mock(LoggedInInfo.class);
    }

    /** System messages are written with the mocks of this test for the contacts that this group manager knows. */
    private void deliverTo(MessengerGroupManager groups) {
        injectDependency(manager, "messageDeliveryService",
                new MessageDeliveryService(groups, mockOscarCommLocationsDao, mockMessageTblDao, mockMessageListDao));
    }

    private void grantMsgReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_msg"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
    }

    private void denyMsgReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_msg"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(false);
    }

    private void grantMsgWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_msg"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);
    }

    private void grantMsgUpdatePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_msg"), eq(SecurityInfoManager.UPDATE), isNull()))
                .thenReturn(true);
    }

    private MessageTbl createTestMessage(int id, String sentBy, String subject) {
        MessageTbl msg = new MessageTbl();
        msg.setId(id);
        msg.setSentBy(sentBy);
        msg.setSentByNo("999998");
        msg.setSentByLocation(1);
        msg.setSentTo("Dr. Jones");
        msg.setSubject(subject);
        msg.setMessage("Test message body");
        msg.setDate(new Date());
        msg.setTime(new Date());
        msg.setType(0);
        msg.setType_link("");
        msg.setActionStatus("N");
        return msg;
    }

    // -----------------------------------------------------------------------
    // getMessage
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getMessage")
    class GetMessage {

        @Test
        @DisplayName("should return message when privilege granted")
        void shouldReturnMessage_whenPrivilegeGranted() {
            grantMsgReadPrivilege();
            MessageTbl expected = createTestMessage(1, "Dr. Smith", "Lab Results");
            when(mockMessageTblDao.find(1)).thenReturn(expected);

            MessageTbl result = manager.getMessage(loggedInInfo, 1);

            assertThat(result).isSameAs(expected);
        }

        @Test
        @DisplayName("should throw SecurityException when read privilege denied")
        void shouldThrowException_whenReadDenied() {
            denyMsgReadPrivilege();

            assertThatThrownBy(() -> manager.getMessage(loggedInInfo, 1))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_msg");
        }
    }

    // -----------------------------------------------------------------------
    // getMyInboxMessages
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getMyInboxMessages")
    class GetMyInboxMessages {

        @Test
        @DisplayName("should return inbox messages filtered by provider and status")
        void shouldReturnMessages_filteredByProviderAndStatus() {
            grantMsgReadPrivilege();
            MessageList ml = new MessageList();
            ml.setId(1);
            ml.setMessage(100);
            when(mockMessageListDao.search("999998", "new", 0, 20)).thenReturn(List.of(ml));

            List<MessageList> result = manager.getMyInboxMessages(loggedInInfo, "999998", "new", 0, 20);

            assertThat(result).hasSize(1);
        }

        @Test
        @DisplayName("should pass null status when calling overloaded method")
        void shouldPassNullStatus_whenOverloadedMethodCalled() {
            grantMsgReadPrivilege();
            when(mockMessageListDao.search("999998", null, 0, 20)).thenReturn(Collections.emptyList());

            List<MessageList> result = manager.getMyInboxMessages(loggedInInfo, "999998", 0, 20);

            assertThat(result).isEmpty();
            verify(mockMessageListDao).search("999998", null, 0, 20);
        }

        @Test
        @DisplayName("should throw SecurityException when read privilege denied")
        void shouldThrowException_whenReadDenied() {
            denyMsgReadPrivilege();

            assertThatThrownBy(() -> manager.getMyInboxMessages(loggedInInfo, "999998", 0, 20))
                    .isInstanceOf(SecurityException.class);
        }
    }

    // -----------------------------------------------------------------------
    // getMyInboxMessagesCount
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getMyInboxMessagesCount")
    class GetMyInboxMessagesCount {

        @Test
        @DisplayName("should return count from DAO")
        void shouldReturnCount_fromDao() {
            grantMsgReadPrivilege();
            when(mockMessageListDao.searchAndReturnTotal("999998", "new")).thenReturn(5);

            Integer result = manager.getMyInboxMessagesCount(loggedInInfo, "999998", "new");

            assertThat(result).isEqualTo(5);
        }

        @Test
        @DisplayName("should throw SecurityException when privilege denied")
        void shouldThrowException_whenDenied() {
            denyMsgReadPrivilege();

            assertThatThrownBy(() -> manager.getMyInboxMessagesCount(loggedInInfo, "999998", "new"))
                    .isInstanceOf(SecurityException.class);
        }
    }

    // -----------------------------------------------------------------------
    // getMyInboxMessageCount (with patient filter)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getMyInboxMessageCount")
    class GetMyInboxMessageCount {

        @Test
        @DisplayName("should return total new count when not filtering by patient")
        void shouldReturnNewCount_whenNotFilteringByPatient() {
            grantMsgReadPrivilege();
            when(mockMessageListDao.searchAndReturnTotal("999998", MessageList.STATUS_NEW)).thenReturn(3);

            int result = manager.getMyInboxMessageCount(loggedInInfo, "999998", false);

            assertThat(result).isEqualTo(3);
        }

        @Test
        @DisplayName("should count only messages with demographics when filtering by patient")
        void shouldCountWithDemographic_whenFilteringByPatient() {
            grantMsgReadPrivilege();
            MessageList ml1 = new MessageList();
            ml1.setMessage(100);
            MessageList ml2 = new MessageList();
            ml2.setMessage(200);
            when(mockMessageListDao.findUnreadByProvider("999998")).thenReturn(List.of(ml1, ml2));
            // ml1 has demographics, ml2 does not
            when(mockMessengerDemographicManager.getAttachedDemographicList(loggedInInfo, 100))
                    .thenReturn(List.of(new MsgDemoMap()));
            when(mockMessengerDemographicManager.getAttachedDemographicList(loggedInInfo, 200))
                    .thenReturn(Collections.emptyList());

            int result = manager.getMyInboxMessageCount(loggedInInfo, "999998", true);

            assertThat(result).isEqualTo(1);
        }
    }

    // -----------------------------------------------------------------------
    // getInboxCountByDemographicNo
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getInboxCountByDemographicNo")
    class GetInboxCountByDemographicNo {

        @Test
        @DisplayName("should return count of messages attached to demographic")
        void shouldReturnCount_forDemographic() {
            when(mockMessengerDemographicManager.getMessageMapByDemographicNo(loggedInInfo, 100))
                    .thenReturn(List.of(new MsgDemoMap(), new MsgDemoMap()));

            int result = manager.getInboxCountByDemographicNo(loggedInInfo, 100);

            assertThat(result).isEqualTo(2);
        }

        @Test
        @DisplayName("should return zero when no messages for demographic")
        void shouldReturnZero_whenNoMessages() {
            when(mockMessengerDemographicManager.getMessageMapByDemographicNo(loggedInInfo, 100))
                    .thenReturn(null);

            int result = manager.getInboxCountByDemographicNo(loggedInInfo, 100);

            assertThat(result).isZero();
        }
    }

    // -----------------------------------------------------------------------
    // setMessageStatus
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("setMessageStatus")
    class SetMessageStatus {

        @Test
        @DisplayName("should update status and merge message")
        void shouldUpdateStatusAndMerge_forTheMessage() {
            grantMsgUpdatePrivilege();
            MessageList ml = new MessageList();
            ml.setMessage(100);

            Long result = manager.setMessageStatus(loggedInInfo, ml, MessageList.STATUS_READ);

            assertThat(result).isEqualTo(100L);
            assertThat(ml.getStatus()).isEqualTo(MessageList.STATUS_READ);
            verify(mockMessageListDao).merge(ml);
        }

        @Test
        @DisplayName("should throw SecurityException when update privilege denied")
        void shouldThrowException_whenUpdateDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_msg"), eq(SecurityInfoManager.UPDATE), isNull()))
                    .thenReturn(false);
            MessageList ml = new MessageList();

            assertThatThrownBy(() -> manager.setMessageStatus(loggedInInfo, ml, "read"))
                    .isInstanceOf(SecurityException.class);
        }
    }

    // -----------------------------------------------------------------------
    // setMessageRead
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("setMessageRead")
    class SetMessageRead {

        @Test
        @DisplayName("should mark local new messages as read")
        void shouldMarkLocalNewMessages_asRead() {
            grantMsgUpdatePrivilege();
            MessageList newMsg = new MessageList();
            newMsg.setMessage(100);
            newMsg.setStatus(MessageList.STATUS_NEW);
            newMsg.setDestinationFacilityId(0);
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 42L)).thenReturn(List.of(newMsg));

            manager.setMessageRead(loggedInInfo, 42L, "999998");

            assertThat(newMsg.getStatus()).isEqualTo(MessageList.STATUS_READ);
            verify(mockMessageListDao).merge(newMsg);
        }

        @Test
        @DisplayName("should not change status of deleted messages")
        void shouldNotChangeStatus_ofDeletedMessages() {
            MessageList deletedMsg = new MessageList();
            deletedMsg.setMessage(100);
            deletedMsg.setStatus(MessageList.STATUS_DELETED);
            deletedMsg.setDestinationFacilityId(0);
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 42L)).thenReturn(List.of(deletedMsg));

            manager.setMessageRead(loggedInInfo, 42L, "999998");

            assertThat(deletedMsg.getStatus()).isEqualTo(MessageList.STATUS_DELETED);
            verify(mockMessageListDao, never()).merge(any());
        }

        @Test
        @DisplayName("should not change status of sent messages")
        void shouldNotChangeStatus_ofSentMessages() {
            MessageList sentMsg = new MessageList();
            sentMsg.setMessage(100);
            sentMsg.setStatus(MessageList.STATUS_SENT);
            sentMsg.setDestinationFacilityId(0);
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 42L)).thenReturn(List.of(sentMsg));

            manager.setMessageRead(loggedInInfo, 42L, "999998");

            assertThat(sentMsg.getStatus()).isEqualTo(MessageList.STATUS_SENT);
            verify(mockMessageListDao, never()).merge(any());
        }

        @Test
        @DisplayName("should not change status of remote facility messages")
        void shouldNotChangeStatus_ofRemoteMessages() {
            MessageList remoteMsg = new MessageList();
            remoteMsg.setMessage(100);
            remoteMsg.setStatus(MessageList.STATUS_NEW);
            remoteMsg.setDestinationFacilityId(5); // remote facility
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 42L)).thenReturn(List.of(remoteMsg));

            manager.setMessageRead(loggedInInfo, 42L, "999998");

            assertThat(remoteMsg.getStatus()).isEqualTo(MessageList.STATUS_NEW);
        }
    }

    // -----------------------------------------------------------------------
    // deleteMessage
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("deleteMessage")
    class DeleteMessage {

        @Test
        @DisplayName("should set all matching messages to deleted status")
        void shouldSetDeletedStatus_forAllMatchingMessages() {
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            grantMsgUpdatePrivilege();
            MessageList ml = new MessageList();
            ml.setMessage(100);
            ml.setStatus(MessageList.STATUS_NEW);
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 42L)).thenReturn(List.of(ml));

            manager.deleteMessage(loggedInInfo, 42);

            assertThat(ml.getStatus()).isEqualTo(MessageList.STATUS_DELETED);
            verify(mockMessageListDao).merge(ml);
        }
    }

    // -----------------------------------------------------------------------
    // setStatusOfMessages
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("setStatusOfMessages")
    class SetStatusOfMessages {

        @BeforeEach
        void openMailbox() {
            lenient().when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            OscarCommLocations firstClinic = new OscarCommLocations();
            firstClinic.setId(37);
            OscarCommLocations secondClinic = new OscarCommLocations();
            secondClinic.setId(38);
            lenient().when(mockOscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of(firstClinic, secondClinic));
        }

        private MessageList received(int location, int facility) {
            MessageList row = new MessageList();
            row.setProviderNo("999998");
            row.setRemoteLocation(location);
            row.setDestinationFacilityId(facility);
            row.setStatus("sent");
            return row;
        }

        @Test
        void shouldChangeOnlyWhatArrivedAtThisClinic_whenTheProviderNumberIsUsedElsewhere() {
            grantMsgWritePrivilege();
            MessageList legacy = received(0, 0);
            MessageList firstClinic = received(37, 0);
            MessageList secondClinic = received(38, -1);
            MessageList otherClinic = received(99, 0);
            MessageList otherFacility = received(37, 9);
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 100L))
                    .thenReturn(List.of(legacy, firstClinic, otherClinic, secondClinic, otherFacility));

            assertThat(manager.setStatusOfMessages(loggedInInfo, List.of(100L), MessageList.STATUS_READ)).isZero();

            assertThat(List.of(legacy, firstClinic, secondClinic)).extracting(MessageList::getStatus).containsOnly("read");
            assertThat(List.of(otherClinic, otherFacility)).extracting(MessageList::getStatus).containsOnly("sent");
            verify(mockMessageListDao, times(3)).merge(any());
        }

        @Test
        void shouldGoOnAndCount_whenSomeMessagesCannotBeChanged() {
            grantMsgWritePrivilege();
            MessageList first = received(0, 0);
            MessageList last = received(0, 0);
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 100L)).thenReturn(List.of(first));
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 200L))
                    .thenThrow(new org.springframework.dao.DataRetrievalFailureException("FAKE text of the message"));
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 300L)).thenReturn(List.of(received(99, 0)));
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 400L)).thenReturn(List.of());
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 500L)).thenReturn(List.of(last));

            try (LogCapture logs = LogCapture.forLogger(MessagingManagerImpl.class)) {
                assertThat(manager.setStatusOfMessages(loggedInInfo, Arrays.asList(100L, 200L, 300L, 400L, null, 0L, -5L, 500L),
                        MessageList.STATUS_DELETED)).as("200, 300 and the three that are no message numbers").isEqualTo(5);

                assertThat(logs.messages()).singleElement().asString().contains("200", "DataRetrievalFailureException")
                        .doesNotContain("FAKE text");
            }
            assertThat(first.getStatus()).isEqualTo(MessageList.STATUS_DELETED);
            assertThat(last.getStatus()).isEqualTo(MessageList.STATUS_DELETED);
            verify(mockMessageListDao, times(2)).merge(any());
        }

        @Test
        void shouldChangeNothing_whenTheClinicIsUnknown() {
            grantMsgWritePrivilege();
            when(mockOscarCommLocationsDao.findByCurrent1(1))
                    .thenThrow(new org.springframework.dao.DataRetrievalFailureException("FAKE"));

            assertThatThrownBy(() -> manager.setStatusOfMessages(loggedInInfo, List.of(100L), MessageList.STATUS_READ))
                    .isInstanceOf(org.springframework.dao.DataRetrievalFailureException.class);

            verifyNoInteractions(mockMessageListDao);
        }

        @Test
        void shouldRefuse_withoutTheRightToWrite() {
            assertThatThrownBy(() -> manager.setStatusOfMessages(loggedInInfo, List.of(100L), MessageList.STATUS_READ))
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_msg)");

            verifyNoInteractions(mockMessageListDao);
        }

        @Test
        @DisplayName("should run each message in its own transaction and roll back only the failing one")
        void shouldRollBackOnlyFailingMessage_whenBatchUpdatesMessages() {
            grantMsgWritePrivilege();
            MessageList first = received(0, 0);
            first.setId(1);
            first.setMessage(10L);
            MessageList failing = received(0, 0);
            failing.setId(2);
            failing.setMessage(11L);
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 10L)).thenReturn(List.of(first));
            when(mockMessageListDao.findByProviderNoAndMessageNo("999998", 11L)).thenReturn(List.of(failing));
            doAnswer(invocation -> {
                if (invocation.getArgument(0) == failing) {
                    throw new org.springframework.dao.DataRetrievalFailureException("simulated failure");
                }
                return null;
            }).when(mockMessageListDao).merge(any());

            int unchanged = manager.setStatusOfMessages(loggedInInfo, List.of(10L, 11L), MessageList.STATUS_READ);

            assertThat(unchanged).isEqualTo(1);
            assertThat(first.getStatus()).isEqualTo(MessageList.STATUS_READ);
            assertThat(transactions.begun).isEqualTo(2);
            assertThat(transactions.commits).isEqualTo(1);
            assertThat(transactions.rollbacks).isEqualTo(1);
        }
    }

    // -----------------------------------------------------------------------
    // saveMessage
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("saveMessage")
    class SaveMessage {

        @Test
        @DisplayName("should persist message and return ID")
        void shouldPersistMessage_andReturnId() {
            grantMsgWritePrivilege();
            MessageTbl msg = createTestMessage(0, "System", "Alert");
            msg.setId(55);

            Integer result = manager.saveMessage(loggedInInfo, msg);

            assertThat(result).isEqualTo(55);
            verify(mockMessageTblDao).persist(msg);
        }

        @Test
        @DisplayName("should throw SecurityException when write privilege denied")
        void shouldThrowException_whenWriteDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_msg"), eq(SecurityInfoManager.WRITE), isNull()))
                    .thenReturn(false);

            MessageTbl message = new MessageTbl();

            assertThatThrownBy(() -> manager.saveMessage(loggedInInfo, message))
                    .isInstanceOf(SecurityException.class);
        }
    }

    // -----------------------------------------------------------------------
    // addRecipientToMessage
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("addRecipientToMessage")
    class AddRecipientToMessage {

        @Test
        @DisplayName("should persist message list entry with all fields")
        void shouldPersistEntry_withAllFields() {
            grantMsgWritePrivilege();

            manager.addRecipientToMessage(loggedInInfo, 100, "222", 1, 5, 3, "new");

            verify(mockMessageListDao).persist(argThat(model -> {
                MessageList ml = (MessageList) model;
                return ml.getMessage() == 100 &&
                        "222".equals(ml.getProviderNo()) &&
                        "new".equals(ml.getStatus()) &&
                        ml.getRemoteLocation() == 1 &&
                        ml.getDestinationFacilityId() == 5 &&
                        ml.getSourceFacilityId() == 3;
            }));
        }

        @Test
        @DisplayName("should throw SecurityException when write privilege denied")
        void shouldThrowException_whenWriteDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_msg"), eq(SecurityInfoManager.WRITE), isNull()))
                    .thenReturn(false);

            assertThatThrownBy(() -> manager.addRecipientToMessage(loggedInInfo, 100, "222", 1, 5, 3, "new"))
                    .isInstanceOf(SecurityException.class);
        }
    }

    // -----------------------------------------------------------------------
    // addRecipientsToMessage (array overload)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("addRecipientsToMessage")
    class AddRecipientsToMessage {

        @Test
        @DisplayName("should persist one entry per provider")
        void shouldPersistOneEntryPerProvider_forTheRecipients() {
            grantMsgWritePrivilege();
            String[] providers = {"111", "222", "333"};

            manager.addRecipientsToMessage(loggedInInfo, 100, providers, 1, 5, 0);

            verify(mockMessageListDao, times(3)).persist(any(MessageList.class));
        }
    }

    // -----------------------------------------------------------------------
    // getReplyToSender
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getReplyToSender")
    class GetReplyToSender {

        @Test
        @DisplayName("should return sender contact identifier from message")
        void shouldReturnSenderContact_fromMessage() {
            grantMsgReadPrivilege();
            MessageTbl msg = createTestMessage(1, "Dr. Smith", "Lab");
            msg.setSentByNo("111");
            msg.setSentByLocation(2);

            List<ContactIdentifier> result = manager.getReplyToSender(loggedInInfo, msg);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getContactId()).isEqualTo("111");
            assertThat(result.get(0).getClinicLocationNo()).isEqualTo(2);
        }

        @Test
        @DisplayName("should throw SecurityException when privilege denied")
        void shouldThrowException_whenDenied() {
            denyMsgReadPrivilege();

            assertThatThrownBy(() -> manager.getReplyToSender(loggedInInfo, 1))
                    .isInstanceOf(SecurityException.class);
        }
    }

    // -----------------------------------------------------------------------
    // getCurrentLocationId
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getCurrentLocationId")
    class GetCurrentLocationId {

        @Test
        @DisplayName("should return current location ID from oscarcommlocations")
        void shouldReturnLocationId_forTheMessage() {
            OscarCommLocations loc = new OscarCommLocations();
            loc.setId(42);
            when(mockOscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of(loc));

            int result = manager.getCurrentLocationId();

            assertThat(result).isEqualTo(42);
        }

        @Test
        @DisplayName("should return 0 when no current location found")
        void shouldReturnZero_whenNoLocationFound() {
            when(mockOscarCommLocationsDao.findByCurrent1(1)).thenReturn(null);

            int result = manager.getCurrentLocationId();

            assertThat(result).isZero();
        }

        @Test
        @DisplayName("should return 0, not fail, when the query finds no location marked current")
        void shouldReturnZero_whenNoLocationIsMarkedCurrent() {
            // What the DAO's query returns: an empty list, never null.
            when(mockOscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of());

            int result = manager.getCurrentLocationId();

            assertThat(result).isZero();
        }
    }

    // -----------------------------------------------------------------------
    // createContactIdentifierList (static utility)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("createContactIdentifierList")
    class CreateContactIdentifierList {

        @Test
        @DisplayName("should return empty list for null input")
        void shouldReturnEmptyList_forNullInput() {
            List<ContactIdentifier> result = MessagingManagerImpl.createContactIdentifierList(null);

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should create contact identifiers from composite IDs")
        void shouldCreateContacts_fromCompositeIds() {
            String[] ids = {"111|1|0", "222|2|5"};

            List<ContactIdentifier> result = MessagingManagerImpl.createContactIdentifierList(ids);

            assertThat(result).hasSize(2);
        }
    }

    // -----------------------------------------------------------------------
    // Deactivated or removed recipients (#6934, BUG-D14-07)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("deactivated recipients")
    class DeactivatedRecipients {

        @Test
        @DisplayName("should return an empty delegate name when the delegate's provider record is gone")
        void shouldReturnEmptyDelegateName_whenDelegateRecordIsGone() {
            ProviderDataDao providers = mock(ProviderDataDao.class);
            registerMock(ProviderDataDao.class, providers);
            injectDependency(manager, "providerDataDao", providers);
            when(providers.findByProviderNo("999103")).thenReturn(null);

            assertThat(manager.getDelegateName("999103")).isEmpty();
        }

        @Test
        @DisplayName("should name the delegate last name first when the delegate's provider record exists")
        void shouldNameTheDelegateLastNameFirst_whenTheRecordExists() {
            ProviderDataDao providers = mock(ProviderDataDao.class);
            registerMock(ProviderDataDao.class, providers);
            injectDependency(manager, "providerDataDao", providers);
            ProviderData delegate = new ProviderData();
            delegate.setLastName("FAKE-DELEGATE");
            delegate.setFirstName("Sam");
            when(providers.findByProviderNo("999103")).thenReturn(delegate);

            assertThat(manager.getDelegateName("999103")).isEqualTo("FAKE-DELEGATE, Sam");
        }

        @Test
        @DisplayName("should deliver a system message to its live recipients and skip a deactivated one")
        void shouldDeliverToTheLiveRecipients_whenOneRecipientIsDeactivated() {
            grantMsgWritePrivilege();
            MessengerGroupManager groups = mock(MessengerGroupManager.class);
            deliverTo(groups);
            io.github.carlos_emr.carlos.messenger.data.MsgProviderData live =
                    new io.github.carlos_emr.carlos.messenger.data.MsgProviderData();
            live.setId(new ContactIdentifier("999105"));
            live.setFirstName("Sam");
            live.setLastName("FAKE-LIVE");
            when(groups.getMemberData(any(LoggedInInfo.class), any(ContactIdentifier.class))).thenAnswer(
                    invocation -> "999105".equals(invocation.<ContactIdentifier>getArgument(1).getContactId()) ? live : null);
            OscarCommLocations location = new OscarCommLocations();
            location.setId(3);
            when(mockOscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of(location));
            doAnswer(invocation -> {
                invocation.<MessageTbl>getArgument(0).setId(77);
                return null;
            }).when(mockMessageTblDao).persist(any(MessageTbl.class));
            MessengerSystemMessage systemMessage = new MessengerSystemMessage(new String[] {"999104", "999105"});
            systemMessage.setSubject("FAKE subject");
            systemMessage.setMessage("FAKE body");

            try (LogCapture logs = LogCapture.forLogger(MessagingManagerImpl.class)) {
                // The id of the message written, though it links no patient: the caller reports from it.
                assertThat(manager.sendSystemMessage(loggedInInfo, systemMessage)).isEqualTo(77);

                // Counted, never named: the log carries no provider number and no subject.
                assertThat(logs.messages()).containsExactly(
                        "System message not delivered to 1 of its 2 recipients, who are not active providers");
            }

            org.mockito.ArgumentCaptor<MessageTbl> message = org.mockito.ArgumentCaptor.forClass(MessageTbl.class);
            verify(mockMessageTblDao).persist(message.capture());
            assertThat(message.getValue().getSentTo()).isEqualTo("Sam FAKE-LIVE.");
            org.mockito.ArgumentCaptor<MessageList> recipient = org.mockito.ArgumentCaptor.forClass(MessageList.class);
            verify(mockMessageListDao).persist(recipient.capture());
            assertThat(recipient.getValue().getProviderNo()).isEqualTo("999105");
            assertThat(recipient.getValue().getMessage()).isEqualTo(77);
        }

        @Test
        @DisplayName("should deliver a system message to every recipient and log nothing when all of them are active")
        void shouldLogNothing_whenEveryRecipientIsActive() {
            grantMsgWritePrivilege();
            MessengerGroupManager groups = mock(MessengerGroupManager.class);
            deliverTo(groups);
            when(groups.getMemberData(any(LoggedInInfo.class), any(ContactIdentifier.class))).thenAnswer(invocation -> {
                io.github.carlos_emr.carlos.messenger.data.MsgProviderData member =
                        new io.github.carlos_emr.carlos.messenger.data.MsgProviderData();
                member.setId(invocation.<ContactIdentifier>getArgument(1));
                member.setFirstName("Sam");
                member.setLastName("FAKE-LIVE");
                return member;
            });
            OscarCommLocations location = new OscarCommLocations();
            location.setId(3);
            when(mockOscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of(location));
            doAnswer(invocation -> {
                invocation.<MessageTbl>getArgument(0).setId(78);
                return null;
            }).when(mockMessageTblDao).persist(any(MessageTbl.class));
            MessengerSystemMessage systemMessage = new MessengerSystemMessage(new String[] {"999104", "999105"});
            systemMessage.setSubject("FAKE subject");
            systemMessage.setMessage("FAKE body");

            try (LogCapture logs = LogCapture.forLogger(MessagingManagerImpl.class)) {
                assertThat(manager.sendSystemMessage(loggedInInfo, systemMessage)).isEqualTo(78);

                assertThat(logs.messages()).isEmpty();
            }
            verify(mockMessengerDemographicManager, never()).attachDemographicToMessage(any(), anyInt(), any(Integer[].class));

            org.mockito.ArgumentCaptor<MessageList> recipients = org.mockito.ArgumentCaptor.forClass(MessageList.class);
            verify(mockMessageListDao, times(2)).persist(recipients.capture());
            assertThat(recipients.getAllValues()).extracting(MessageList::getProviderNo)
                    .containsExactlyInAnyOrder("999104", "999105");
        }

        @Test
        @DisplayName("should link the system message's patients to the message it returns")
        void shouldLinkThePatientsToTheReturnedMessage_whenTheMessageNamesPatients() {
            grantMsgWritePrivilege();
            MessengerGroupManager groups = mock(MessengerGroupManager.class);
            deliverTo(groups);
            io.github.carlos_emr.carlos.messenger.data.MsgProviderData live =
                    new io.github.carlos_emr.carlos.messenger.data.MsgProviderData();
            live.setId(new ContactIdentifier("999105"));
            live.setFirstName("Sam");
            live.setLastName("FAKE-LIVE");
            when(groups.getMemberData(any(LoggedInInfo.class), any(ContactIdentifier.class))).thenReturn(live);
            OscarCommLocations location = new OscarCommLocations();
            location.setId(3);
            when(mockOscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of(location));
            doAnswer(invocation -> {
                invocation.<MessageTbl>getArgument(0).setId(79);
                return null;
            }).when(mockMessageTblDao).persist(any(MessageTbl.class));
            MessengerSystemMessage systemMessage = new MessengerSystemMessage(new String[] {"999105"});
            systemMessage.setSubject("FAKE subject");
            systemMessage.setMessage("FAKE body");
            systemMessage.setAttachedDemographicNo(new Integer[] {101, 102});

            assertThat(manager.sendSystemMessage(loggedInInfo, systemMessage)).isEqualTo(79);

            verify(mockMessengerDemographicManager).attachDemographicToMessage(loggedInInfo, 79, new Integer[] {101, 102});
        }

        @Test
        @DisplayName("should write nothing when a recipient of a message that must reach every recipient is deactivated")
        void shouldSendNothing_whenARequiredRecipientIsDeactivated() {
            grantMsgWritePrivilege();
            MessengerGroupManager groups = mock(MessengerGroupManager.class);
            deliverTo(groups);
            io.github.carlos_emr.carlos.messenger.data.MsgProviderData live =
                    new io.github.carlos_emr.carlos.messenger.data.MsgProviderData();
            live.setId(new ContactIdentifier("999105"));
            live.setFirstName("Sam");
            live.setLastName("FAKE-LIVE");
            when(groups.getMemberData(any(LoggedInInfo.class), any(ContactIdentifier.class))).thenAnswer(
                    invocation -> "999105".equals(invocation.<ContactIdentifier>getArgument(1).getContactId()) ? live : null);
            MessengerSystemMessage systemMessage = new MessengerSystemMessage(new String[] {"999104", "999105"});
            systemMessage.setSubject("FAKE subject");
            systemMessage.setMessage("FAKE body");

            try (LogCapture logs = LogCapture.forLogger(MessagingManagerImpl.class)) {
                assertThat(manager.sendSystemMessageToEveryRecipient(loggedInInfo, systemMessage)).isNull();

                // Counted, never named, as for the ordinary send.
                assertThat(logs.messages()).containsExactly(
                        "System message not sent: 1 of its 2 recipients are not active providers, and it must reach all of them");
            }
            // The live recipient gets nothing either: no message and no recipient row is written.
            verify(mockMessageTblDao, never()).persist(any());
            verify(mockMessageListDao, never()).persist(any());
        }

        @Test
        @DisplayName("should deliver a message that must reach every recipient when all of them are active")
        void shouldDeliverToEveryRecipient_whenEachRequiredRecipientIsActive() {
            grantMsgWritePrivilege();
            MessengerGroupManager groups = mock(MessengerGroupManager.class);
            deliverTo(groups);
            when(groups.getMemberData(any(LoggedInInfo.class), any(ContactIdentifier.class))).thenAnswer(invocation -> {
                io.github.carlos_emr.carlos.messenger.data.MsgProviderData member =
                        new io.github.carlos_emr.carlos.messenger.data.MsgProviderData();
                member.setId(invocation.<ContactIdentifier>getArgument(1));
                member.setFirstName("Sam");
                member.setLastName("FAKE-LIVE");
                return member;
            });
            OscarCommLocations location = new OscarCommLocations();
            location.setId(3);
            when(mockOscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of(location));
            doAnswer(invocation -> {
                invocation.<MessageTbl>getArgument(0).setId(80);
                return null;
            }).when(mockMessageTblDao).persist(any(MessageTbl.class));
            MessengerSystemMessage systemMessage = new MessengerSystemMessage(new String[] {"999104", "999105"});
            systemMessage.setSubject("FAKE subject");
            systemMessage.setMessage("FAKE body");

            try (LogCapture logs = LogCapture.forLogger(MessagingManagerImpl.class)) {
                assertThat(manager.sendSystemMessageToEveryRecipient(loggedInInfo, systemMessage)).isEqualTo(80);

                assertThat(logs.messages()).isEmpty();
            }
            org.mockito.ArgumentCaptor<MessageList> recipients = org.mockito.ArgumentCaptor.forClass(MessageList.class);
            verify(mockMessageListDao, times(2)).persist(recipients.capture());
            assertThat(recipients.getAllValues()).extracting(MessageList::getProviderNo)
                    .containsExactlyInAnyOrder("999104", "999105");
        }

        @Test
        @DisplayName("should send nothing when every system message recipient is deactivated")
        void shouldSendNothing_whenEveryRecipientIsDeactivated() {
            grantMsgWritePrivilege();
            MessengerGroupManager groups = mock(MessengerGroupManager.class);
            deliverTo(groups);
            when(groups.getMemberData(any(LoggedInInfo.class), any(ContactIdentifier.class))).thenReturn(null);
            MessengerSystemMessage systemMessage = new MessengerSystemMessage(new String[] {"999104"});
            systemMessage.setSubject("FAKE subject");
            systemMessage.setMessage("FAKE body");

            try (LogCapture logs = LogCapture.forLogger(MessagingManagerImpl.class)) {
                assertThat(manager.sendSystemMessage(loggedInInfo, systemMessage)).isNull();

                assertThat(logs.messages()).containsExactly(
                        "System message not sent: none of its 1 recipient(s) is an active provider");
            }
            verify(mockMessageTblDao, never()).persist(any());
        }
    }
}
