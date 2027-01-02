/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.MsgDemoMap;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("One message")
@Tag("unit")
@Tag("messenger")
class MessageControllerUnitTest extends CarlosUnitTestBase {

    private static final String USER = "999998";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MessagingManager messages = mock(MessagingManager.class);
    private final MessengerDemographicManager patientLinks = mock(MessengerDemographicManager.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final MsgSessionBeanResolver sessionBeans = mock(MsgSessionBeanResolver.class);
    private final MsgAttachmentAccess access = mock(MsgAttachmentAccess.class);
    private final MessageViewModelAssembler viewAssembler = mock(MessageViewModelAssembler.class);
    private final MessageComposeViewModelAssembler composeAssembler = mock(MessageComposeViewModelAssembler.class);
    private final FormsDao formsDao = mock(FormsDao.class);
    private final MessageController controller = new MessageController(
            messages, patientLinks, patients, sessionBeans, access, viewAssembler, composeAssembler, formsDao);
    private final MessageTbl message = new MessageTbl();
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    private Object[] lastViewArgs;
    private Object[] lastComposeArgs;

    @BeforeEach
    void setUp() {
        lastViewArgs = null;
        lastComposeArgs = null;
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(viewAssembler.assemble(any(), anyInt(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any())).thenAnswer(call -> {
                    lastViewArgs = call.getArguments();
                    MsgDisplayMessage dm = call.getArgument(0);
                    return new MessageViewModel(
                            MessengerScheduleNav.POPUP,
                            "encounter".equals(call.getArgument(2)),
                            "1".equals(call.getArgument(3)),
                            call.getArgument(3),
                            call.getArgument(4),
                            call.getArgument(5),
                            "", "", "",
                            Integer.toString(call.getArgument(1)),
                            USER,
                            call.getArgument(7),
                            call.getArgument(8),
                            "none",
                            dm.getSentby(), dm.getSentto(), dm.getThesubject(), dm.getThedate(), dm.getThetime(),
                            dm.getMessageBody(),
                            "1".equals(dm.getAttach()), "1".equals(dm.getPdfAttach()),
                            "", "", List.of(),
                            new MessageViewModel.Settings("", "", "", "", "", ""));
                });
        when(composeAssembler.assemble(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> {
                    lastComposeArgs = call.getArguments();
                    String key = call.getArgument(3);
                    Integer archiveId = call.getArgument(7);
                    return new MessageComposeViewModel(
                            MessengerScheduleNav.POPUP,
                            key == null ? "" : key,
                            "carlosFormSubmission", "tok",
                            archiveId == null ? "" : archiveId.toString(),
                            call.getArgument(4),
                            call.getArgument(5),
                            call.getArgument(8),
                            "none", false, "", "", false, "", "", null, List.of(), List.of(),
                            new MessageComposeViewModel.Settings(
                                    key == null ? "" : key, 0,
                                    call.getArgument(9), call.getArgument(8), "", "", "", "", "",
                                    MessageTbl.SUBJECT_MAX_LENGTH, "en", "", "", "", "", ""));
                });
        message.setId(100);
        message.setSubject("FAKE subject");
        message.setMessage("FAKE body");
        message.setSentBy("FAKE sender");
        message.setDate(new Date());
        message.setTime(new Date());
        pages = PageServletFixture.with(rights, MessageController.class, () -> controller);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private void letTheUserOpenTheMessage() {
        when(access.find(any(), eq(100))).thenReturn(message);
        when(messages.getInboxMessage(any(), eq(100))).thenReturn(MsgDisplayMessage.of(message));
    }

    /** Neither sent nor received by the user, but linked to patient 42 whose chart is open to the user. */
    private void letTheChartOfPatient42ShowTheMessage() {
        when(access.find(any(), eq(100), eq("42"))).thenReturn(message);
        Demographic patient = mock(Demographic.class);
        when(patient.getFormattedName()).thenReturn("FAKE-Doe, Pat");
        when(patients.getDemographic(any(), eq(42))).thenReturn(patient);
    }

    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        request = pages.signedIn(method, address);
        return resend(parameters);
    }

    private MockHttpServletResponse resend(String... parameters) throws Exception {
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"show", "linkToPatient", "replyToSender", "replyToAll", "forward", "showByPosition", "writeToChart"})
    void shouldNeedTheRightOnMessages_forEachOperation(String handler) {
        DeclaredRights.assertNeeds(controller, handler, SecurityInfoManager.READ, "_msg");
    }

    @Nested
    class WritingToTheChart {

        private String chart(String... parameters) throws Exception {
            request = pages.signedIn("GET", "/messenger/WriteToEncounter");
            request.getSession().setAttribute("userfirstname", "FAKE");
            request.getSession().setAttribute("userlastname", "Sender & Co");
            return resend(parameters).getRedirectedUrl();
        }

        @Test
        void shouldOpenTheChartWithTheMessage_andRecordIt() throws Exception {
            LocalDate today = LocalDate.now();

            assertThat(chart("demographic_no", "42", "msgId", "100", "encType", "face to face & more"))
                    .isEqualTo("/carlos/encounter/IncomingEncounter?providerNo=999998&appointmentNo=&demographicNo=42"
                            + "&curProviderNo=999998&reason=messenger&userName=FAKE+Sender+%26+Co&curDate=" + today.getYear() + "-"
                            + today.getMonthValue() + "-" + today.getDayOfMonth()
                            + "&appointmentDate=&startTime=&status=&msgId=100&encType=face+to+face+%26+more");

            logActionMock.verify(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), eq("MsgWriteToEncounter2Action"),
                    eq("demographicNo=42")));
        }

        @Test
        void shouldLeaveTheKindOfNoteOut_whenNoneWasChosen() throws Exception {
            assertThat(chart("demographic_no", "42")).endsWith("&msgId=");
            assertThat(chart()).contains("&demographicNo=&");
        }
    }

    @Nested
    class Reading {

        private static final String PAGE = "/WEB-INF/jsp/messenger/ViewMessage.jsp";

        @Test
        void shouldGiveThePageTheMessageInTheRequest_andNothingInTheSession() throws Exception {
            letTheUserOpenTheMessage();
            when(patientLinks.getAttachedDemographicNameMap(any(), eq(100))).thenReturn(Map.of(42, "FAKE-Doe, Pat"));

            assertThat(send("GET", "/messenger/ViewMessage", "messageID", "100").getForwardedUrl()).isEqualTo(PAGE);

            assertThat(lastViewArgs[1]).isEqualTo(100);
            MsgDisplayMessage shown = (MsgDisplayMessage) lastViewArgs[0];
            assertThat(shown.getThesubject()).isEqualTo("FAKE subject");
            assertThat(shown.getMessageBody()).isEqualTo("FAKE body");
            assertThat(shown.getSentby()).isEqualTo("FAKE sender");
            assertThat(shown.getAttach()).isEqualTo("0");
            assertThat(shown.getPdfAttach()).isEqualTo("0");
            assertThat(lastViewArgs[9]).isEqualTo(Map.of(42, "FAKE-Doe, Pat"));
            assertThat(request.getAttribute("page")).isInstanceOf(MessageViewModel.class);
            // In the session, a second window that opens another message would replace it.
            assertThat(java.util.Collections.list(request.getSession().getAttributeNames()))
                    .noneMatch(name -> name.startsWith("viewMessage") || name.equals("attachedDemographics"));
            verify(sessionBeans).resolve(any(), any());
        }

        @Test
        void shouldCountAsRead_whenOpenedFromTheInbox() throws Exception {
            letTheUserOpenTheMessage();

            send("GET", "/messenger/ViewMessage", "messageID", "100", "boxType", "0");

            verify(messages).setMessageRead(any(), eq(100L), eq(USER));
        }

        @Test
        void shouldNotCountAsRead_whenOpenedFromTheSentMessages() throws Exception {
            letTheUserOpenTheMessage();

            send("GET", "/messenger/ViewMessage", "messageID", "100", "boxType", "1");

            verify(messages, never()).setMessageRead(any(), anyLong(), any());
        }

        @ParameterizedTest
        @CsvSource({"encounter, 42, encounter, 42", "messenger, 42, messenger,", "encounter, 12x, encounter,",
                "encounter, 0, encounter,", "encounter, '', encounter,", ", 42, messenger,", "FAKE, 42, messenger,"})
        void shouldNameThePatientToWriteTo_onlyWhenOpenedFromTheChart(String from, String patient, String shownFrom,
                String shownPatient) throws Exception {
            letTheUserOpenTheMessage();
            request = pages.signedIn("GET", "/messenger/ViewMessage");
            if (from != null) {
                request.addParameter("from", from);
            }

            resend("messageID", "100", "demographic_no", patient);

            assertThat(lastViewArgs[2]).isEqualTo(shownFrom);
            if ("encounter".equals(shownFrom)) {
                assertThat(lastViewArgs[8]).isEqualTo(shownPatient);
            }
        }

        @ParameterizedTest
        @CsvSource({"from, encounter, demographic_no", "boxType, 0, chartPatientNo"})
        void shouldShowTheMessageAsPartOfTheChart_toSomebodyWhoIsNoParticipant(String name, String value,
                String patientName) throws Exception {
            letTheChartOfPatient42ShowTheMessage();

            assertThat(send("GET", "/messenger/ViewMessage", "messageID", "100", name, value, patientName, "42")
                    .getForwardedUrl()).isEqualTo(PAGE);

            assertThat(((MsgDisplayMessage) lastViewArgs[0]).getMessageBody()).isEqualTo("FAKE body");
            assertThat(lastViewArgs[2]).isEqualTo("encounter");
            assertThat(lastViewArgs[7]).isEqualTo("42");
            assertThat(lastViewArgs[8]).isEqualTo("42");
            assertThat(lastViewArgs[9]).isEqualTo(Map.of(42, "FAKE-Doe, Pat"));
            verifyNoInteractions(messages, patientLinks);
        }

        @Test
        void shouldAnswerNotFound_whenNeitherTheMailboxNorAChartHasTheMessage() throws Exception {
            assertThat(send("GET", "/messenger/ViewMessage", "messageID", "100", "chartPatientNo", "43").getStatus())
                    .isEqualTo(404);

            verifyNoInteractions(messages, patientLinks, patients);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "0", "-1"})
        void shouldShowTheMailbox_whenNoMessageIsNamed(String messageId) throws Exception {
            assertThat(send("GET", "/messenger/ViewMessage", "messageID", messageId).getRedirectedUrl())
                    .isEqualTo("/carlos/messenger/DisplayMessages");
        }

        @Test
        void shouldRefuseTheRequest_whenTheMessageNumberIsUnreadable() throws Exception {
            assertThat(send("GET", "/messenger/ViewMessage", "messageID", "FAKE").getStatus()).isEqualTo(400);
        }
    }

    @Nested
    class LinkingToAPatient {

        @Test
        void shouldLinkAndShowTheMessageAgain_whenItIsTheUsersOwn() throws Exception {
            letTheUserOpenTheMessage();

            assertThat(send("POST", "/messenger/LinkMessageToDemographic", "messageID", "100", "demographic_no", "42")
                    .getRedirectedUrl()).isEqualTo("/carlos/messenger/ViewMessage?messageID=100&demographic_no=42");

            verify(patientLinks).attachDemographicToMessage(any(), eq(100), eq(42));
        }

        @ParameterizedTest
        @CsvSource({"100, 0, 400", "100, -42, 400", "100, FAKE, 400", "100, '', 400", "FAKE, 42, 400", "200, 42, 404"})
        void shouldLinkNothing_withoutAPatientAndAMessageOfTheUser(String messageId, String patient, int status)
                throws Exception {
            letTheUserOpenTheMessage();

            assertThat(send("POST", "/messenger/LinkMessageToDemographic", "messageID", messageId, "demographic_no",
                    patient).getStatus()).isEqualTo(status);

            verifyNoInteractions(patientLinks);
        }

        /** Showing a message is a link that another web site can send the user to. */
        @ParameterizedTest
        @CsvSource({"/messenger/ViewMessage, 400", "/messenger/LinkMessageToDemographic, 405"})
        void shouldLinkNothing_whenTheRequestIsALink(String address, int status) throws Exception {
            letTheUserOpenTheMessage();

            assertThat(send("GET", address, "messageID", "100", "linkMsgDemo", "true", "demographic_no", "42")
                    .getStatus()).isEqualTo(status);

            verifyNoInteractions(patientLinks, messages);
        }
    }

    @Nested
    class Answering {

        private static final String PAGE = "/WEB-INF/jsp/messenger/CreateMessage.jsp";
        private static final String REPLY = "/messenger/ReplyToSender";
        private static final String REPLY_ALL = "/messenger/ReplyToAll";
        private static final String FORWARD = "/messenger/ForwardMessage";

        private final MockHttpSession session = new MockHttpSession();

        @BeforeEach
        void signIn() {
            letTheUserOpenTheMessage();
            PageServletFixture.signIn(session);
        }

        private MockHttpServletResponse open(String address, String... parameters) throws Exception {
            request = pages.request("POST", address);
            request.setSession(session);
            request.addParameter("messageNo", "100");
            return resend(parameters);
        }

        private String key() {
            return (String) lastComposeArgs[3];
        }

        @Test
        void shouldAddressTheAnswer_forEachOfTheThree() throws Exception {
            List<ContactIdentifier> sender = List.of(new ContactIdentifier());
            List<ContactIdentifier> all = List.of(new ContactIdentifier(), new ContactIdentifier());
            when(messages.getReplyToSender(any(), eq(message))).thenReturn(sender);
            when(messages.getAllMessageReplyRecipients(any(), eq(message))).thenReturn(all);

            assertThat(open(REPLY).getForwardedUrl()).isEqualTo(PAGE);
            assertThat(lastComposeArgs[6]).isEqualTo(sender);
            assertThat(open(REPLY_ALL).getForwardedUrl()).isEqualTo(PAGE);
            assertThat(lastComposeArgs[6]).isEqualTo(all);
            assertThat(open(FORWARD).getForwardedUrl()).isEqualTo(PAGE);
            assertThat(lastComposeArgs[6]).isNull();
        }

        @ParameterizedTest
        @CsvSource({REPLY + ", FAKE subject, Re:FAKE subject", REPLY + ", Re:FAKE subject, Re:FAKE subject",
                REPLY_ALL + ", FAKE subject, Re:FAKE subject", FORWARD + ", Re:FAKE subject, Fwd:Re:FAKE subject"})
        void shouldMarkTheSubject_onceForAReply(String address, String subject, String expected) throws Exception {
            message.setSubject(subject);

            open(address);

            assertThat(lastComposeArgs[4]).isEqualTo(expected);
        }

        /** Sending a subject that is longer than its column is refused, so the page never starts with one. */
        @ParameterizedTest
        @ValueSource(strings = {REPLY, REPLY_ALL, FORWARD})
        void shouldCutTheSubjectToTheColumn_whenTheOriginalFillsIt(String address) throws Exception {
            String original = "S".repeat(MessageTbl.SUBJECT_MAX_LENGTH - 4) + "\uD83D\uDE00".repeat(4);
            message.setSubject(original);

            open(address);

            String built = (String) lastComposeArgs[4];
            assertThat(built.codePointCount(0, built.length())).isEqualTo(MessageTbl.SUBJECT_MAX_LENGTH);
            assertThat((FORWARD.equals(address) ? "Fwd:" : "Re:") + original).startsWith(built);
            assertThat(Character.isHighSurrogate(built.charAt(built.length() - 1))).isFalse();
            assertThat(MessageTbl.subjectFits(built)).isTrue();
        }

        @Test
        void shouldQuoteEveryLine_whenForwarding() throws Exception {
            message.setMessage("FAKE first\nFAKE second\nFAKE third");

            open(FORWARD);

            assertThat(lastComposeArgs[5]).isEqualTo("\n\n\n>FAKE first\n>FAKE second\n>FAKE third");
        }

        /** A message typed in the browser is stored with the line breaks of its text field. */
        @Test
        void shouldQuoteEveryLine_withTheLineBreaksOfABrowser() throws Exception {
            message.setMessage("FAKE first\r\nFAKE second\r\nFAKE third");

            open(FORWARD);

            assertThat(lastComposeArgs[5])
                    .isEqualTo("\n\n\n>FAKE first\r\n>FAKE second\r\n>FAKE third");
        }

        @ParameterizedTest
        @ValueSource(strings = {REPLY, REPLY_ALL})
        void shouldSayWhoWroteTheQuotedText_whenReplying(String address) throws Exception {
            message.setMessage("FAKE first\nFAKE second");

            open(address);

            assertThat((String) lastComposeArgs[5])
                    .matches("(?s)\n\n\n>On \\d\\d-\\d\\d-\\d{4}, at .*, FAKE sender wrote: \n>FAKE first\n>FAKE second");
        }

        @Test
        void shouldTakeThePatientOfTheMessage_beforeThatOfTheRequest() throws Exception {
            MsgDemoMap link = new MsgDemoMap();
            link.setDemographic_no(42);
            when(patientLinks.getAttachedDemographicList(any(), eq(100))).thenReturn(List.of(link), List.of());

            open(REPLY, "demographic_no", "7");
            assertThat(lastComposeArgs[8]).isEqualTo("42");
            assertThat(lastComposeArgs[7]).isEqualTo(100);
            open(REPLY, "demographic_no", "7");
            assertThat(lastComposeArgs[8]).isEqualTo("7");
        }

        @Test
        void shouldKeepToThePatientOfTheChart_forSomebodyWhoIsNoParticipant() throws Exception {
            when(access.find(any(), eq(100))).thenReturn(null);
            letTheChartOfPatient42ShowTheMessage();

            assertThat(open(REPLY, "chartPatientNo", "42", "demographic_no", "7").getForwardedUrl()).isEqualTo(PAGE);

            assertThat(lastComposeArgs[9]).isEqualTo("42");
            assertThat(lastComposeArgs[8]).isEqualTo("42");
            verifyNoInteractions(patientLinks);
        }

        @ParameterizedTest
        @ValueSource(strings = {REPLY, REPLY_ALL, FORWARD})
        void shouldAnswerNotFound_whenTheUserMayNotReadTheMessage(String address) throws Exception {
            when(access.find(any(), eq(100))).thenReturn(null);

            assertThat(open(address).getStatus()).isEqualTo(404);
            assertThat(send("GET", address).getStatus()).as("no message is named").isEqualTo(404);

            verifyNoInteractions(messages, patientLinks);
        }

        @ParameterizedTest
        @ValueSource(strings = {REPLY, REPLY_ALL, FORWARD})
        void shouldStartWithTheItemsSavedForTheMessage_inAWindowOfItsOwn(String address) throws Exception {
            String saved = MsgAttachmentStaging.forwardKey(session, 100);
            MsgAttachmentStaging.stageItems(session, saved, "<root>FAKE chart item</root>");

            open(address);

            assertThat(MsgAttachmentStaging.isKey(key())).isTrue();
            assertThat(key()).isNotEqualTo(saved);
            assertThat(MsgAttachmentStaging.peek(session, key()).itemAttachment()).isEqualTo("<root>FAKE chart item</root>");
            assertThat(MsgAttachmentStaging.peek(session, saved).itemAttachment())
                    .as("they stay for the other windows of this message").isEqualTo("<root>FAKE chart item</root>");
        }

        @Test
        void shouldKeepTheFilesOfTwoWindowsApart_whenAMessageIsAnsweredTwice() throws Exception {
            String saved = MsgAttachmentStaging.forwardKey(session, 100);
            MsgAttachmentStaging.stageItems(session, saved, "<root>FAKE chart item</root>");
            open(REPLY);
            String first = key();
            open(REPLY);
            String second = key();

            MsgAttachmentStaging.stagePdfs(session, first, 900001, "FAKE pdf record");

            assertThat(second).isNotEqualTo(first);
            assertThat(MsgAttachmentStaging.peek(session, first).pdfAttachment()).isEqualTo("FAKE pdf record");
            assertThat(MsgAttachmentStaging.peek(session, second).pdfAttachment()).isNull();
            assertThat(MsgAttachmentStaging.peek(session, saved).pdfAttachment()).isNull();
        }

        /** The page puts its key into its address, so that a reload comes back to the same window. */
        @ParameterizedTest
        @ValueSource(strings = {REPLY, REPLY_ALL, FORWARD})
        void shouldKeepTheAttachments_whenTheWindowIsLoadedAgain(String address) throws Exception {
            String own = MsgAttachmentStaging.newKey();
            MsgAttachmentStaging.stageItems(session, own, "<root>FAKE own item</root>");
            request = pages.request("GET", address);
            request.setSession(session);

            assertThat(resend("messageNo", "100", MsgAttachmentStaging.KEY_PARAMETER, own).getForwardedUrl())
                    .isEqualTo(PAGE);

            assertThat(key()).isEqualTo(own);
            assertThat((String) lastComposeArgs[5]).contains("FAKE body");
        }

        @Test
        void shouldStartWithNothing_whenNothingWasSavedForTheMessage() throws Exception {
            open(FORWARD);

            assertThat(MsgAttachmentStaging.isKey(key())).isTrue();
            assertThat(MsgAttachmentStaging.peek(session, key())).isNull();
        }
    }

    @Nested
    class ByPosition {

        private MockHttpServletResponse open(Integer found, String... parameters) throws Exception {
            try (MockedConstruction<MsgDisplayMessagesBean> lists = mockConstruction(MsgDisplayMessagesBean.class,
                    (list, made) -> when(list.findInDemographicInbox(any(), any(), any(), anyInt())).thenReturn(found))) {
                MockHttpServletResponse answer = send("GET", "/messenger/ViewMessageByPosition", parameters);
                if (!lists.constructed().isEmpty()) {
                    asked = org.mockito.Mockito.mockingDetails(lists.constructed().getFirst()).getInvocations().iterator()
                            .next().getArguments();
                }
                return answer;
            }
        }

        /** What the list was asked: forms DAO, order, patient and position. */
        private Object[] asked;

        @ParameterizedTest
        @CsvSource({"!date, 1, !date, 1", "subject, -5, subject, 0", ",, date, 0"})
        void shouldOpenTheMessageAtThisPlace_ofTheListOfThePatient(String order, String position, String askedOrder,
                int askedPosition) throws Exception {
            when(access.canReadChart(any(), eq("42"))).thenReturn(true);
            String[] parameters = order == null ? new String[] {"demographic_no", "42"}
                    : new String[] {"demographic_no", "42", "orderBy", order, "messagePosition", position};

            assertThat(open(1000000000, parameters).getRedirectedUrl()).isEqualTo(
                    "/carlos/messenger/ViewMessage?messageID=1000000000&from=encounter&demographic_no=42");

            assertThat(asked).containsExactly(formsDao, askedOrder, "42", askedPosition);
        }

        @Test
        void shouldAnswerNotFound_whenTheListEndsBeforeThisPlace() throws Exception {
            when(access.canReadChart(any(), eq("42"))).thenReturn(true);

            assertThat(open(null, "demographic_no", "42", "messagePosition", "7").getStatus()).isEqualTo(404);
        }

        @Test
        void shouldNotLookForAMessage_whenTheChartMayNotBeRead() throws Exception {
            assertThat(open(100, "demographic_no", "42").getStatus()).isEqualTo(404);
            assertThat(open(100).getStatus()).as("no patient is named").isEqualTo(404);
            assertThat(asked).isNull();
        }
    }
}
