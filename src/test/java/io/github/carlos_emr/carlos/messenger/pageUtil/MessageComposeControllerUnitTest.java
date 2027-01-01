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
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.MessagingManagerImpl;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;
import io.github.carlos_emr.carlos.messenger.service.ComposedMessageService;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Writing a message, with real requests and everything real down to the DAOs: a message carries the attachments of the
 * compose window it was written in only, refuses chart PDFs that were rendered for another patient (issue #4673), and goes
 * out once for each compose page.
 *
 * @since 2026-02-20
 */
@DisplayName("Writing a message")
@Tag("unit")
@Tag("messenger")
class MessageComposeControllerUnitTest extends CarlosUnitTestBase {

    private static final String USER = "999998";
    private static final String RECIPIENT = "999101";
    private static final String RECIPIENT_NAME = "FAKE Recipient.";
    /** Has left the clinic. */
    private static final String DEPARTED = "999102";
    private static final String COMPOSE_PAGE = "/WEB-INF/jsp/messenger/CreateMessage.jsp";
    private static final String SENT_PAGE = "/WEB-INF/jsp/messenger/SentMessage.jsp";
    private static final String NOT_LINKED = "patientLinkAfterSendFailed";
    private static final String NOT_RELEASED = "attachmentsAfterSendFailed";
    private static final String NOT_ARCHIVED = "archiveAfterSendFailed";
    private static final String NOT_REACHED = "recipientsNotReached";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MessengerDemographicManager patientLinks = mock(MessengerDemographicManager.class);
    private final MessengerGroupManager contacts = mock(MessengerGroupManager.class);
    private final MessageTblDao messageTblDao = mock(MessageTblDao.class);
    private final MessageListDao deliveryDao = mock(MessageListDao.class);
    /** Archives; apart from the one for the deliveries, so that a test can tell them apart. */
    private final MessageListDao messageListDao = mock(MessageListDao.class);
    private final MessagingManagerImpl inbox = new MessagingManagerImpl();
    private final MessageComposeViewModelAssembler composeAssembler = mock(MessageComposeViewModelAssembler.class);
    private final MessengerScheduleNavService scheduleNavService = mock(MessengerScheduleNavService.class);
    private final MessageComposeController controller = new MessageComposeController(
            new ComposedMessageService(new MessageDeliveryService(contacts, mock(OscarCommLocationsDao.class), messageTblDao,
                    deliveryDao), patientLinks, inbox),
            new MsgSessionBeanResolver(providers()),
            composeAssembler,
            scheduleNavService);
    private Map<String, Object> lastCompose;

    private final AtomicReference<String> sentItems = new AtomicReference<>();
    private final AtomicReference<String> sentPdfs = new AtomicReference<>();
    private final AtomicReference<String> sentSubject = new AtomicReference<>();
    private final AtomicReference<String> sentBy = new AtomicReference<>();
    private final AtomicInteger sends = new AtomicInteger();
    private Runnable duringSend = () -> { };
    private Integer sentMessageId = 77;
    private RuntimeException sendFailure;
    private boolean noRecipients;

    /** What the compose page sends. */
    private final Map<String, String[]> fields = new LinkedHashMap<>();
    private PageServletFixture pages;
    private HttpSession session;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private String thisWindow;
    private String otherWindow;

    private static ProviderManager2 providers() {
        Provider user = new Provider();
        user.setProviderNo(USER);
        user.setFirstName("FAKE");
        user.setLastName("Sender");
        ProviderManager2 providers = mock(ProviderManager2.class);
        when(providers.getProvider(any(), eq(USER))).thenReturn(user);
        return providers;
    }

    @BeforeEach
    void openTwoComposeWindows() {
        lastCompose = new LinkedHashMap<>();
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(scheduleNavService.resolve(any(), any())).thenReturn(MessengerScheduleNav.POPUP);
        when(composeAssembler.assemble(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> {
                    lastCompose = new LinkedHashMap<>();
                    lastCompose.put(MsgAttachmentStaging.KEY_ATTRIBUTE, call.getArgument(3));
                    lastCompose.put("ReSubject", call.getArgument(4));
                    lastCompose.put("ReText", call.getArgument(5));
                    lastCompose.put("replyList", call.getArgument(6));
                    lastCompose.put("archiveMessageId", call.getArgument(7));
                    lastCompose.put("demographic_no", call.getArgument(8));
                    lastCompose.put("chartPatientNo", call.getArgument(9));
                    lastCompose.put("createMessageError", call.getArgument(10));
                    String key = call.getArgument(3);
                    return new MessageComposeViewModel(
                            MessengerScheduleNav.POPUP,
                            key == null ? "" : key,
                            FormSubmissionGuard.PARAMETER, "", "",
                            call.getArgument(4), call.getArgument(5), call.getArgument(8),
                            "none", false, "", "", false, "", "", null, List.of(), List.of(),
                            new MessageComposeViewModel.Settings(
                                    key == null ? "" : key, 0, call.getArgument(9), call.getArgument(8),
                                    "", call.getArgument(10), "", "", "",
                                    MessageTbl.SUBJECT_MAX_LENGTH, "en", "", "", "", "", ""));
                });
        injectDependency(inbox, "securityInfoManager", rights);
        injectDependency(inbox, "messageListDao", messageListDao);
        injectDependency(inbox, "oscarCommLocationsDao", mock(OscarCommLocationsDao.class));
        injectDependency(inbox, "transactionManager", new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager());
        when(contacts.getMemberData(any(), any(ContactIdentifier.class))).thenAnswer(call -> {
            ContactIdentifier contact = call.getArgument(1);
            if (noRecipients || !Set.of(RECIPIENT, USER).contains(contact.getContactId())) {
                return null;
            }
            MsgProviderData provider = new MsgProviderData();
            provider.setId(contact);
            provider.setFirstName("FAKE");
            provider.setLastName("Recipient");
            return provider;
        });
        doAnswer(call -> {
            MessageTbl message = call.getArgument(0);
            sends.incrementAndGet();
            sentSubject.set(message.getSubject());
            sentBy.set(message.getSentBy());
            sentItems.set(message.getAttachment());
            sentPdfs.set(message.getPdfAttachment() == null ? null : new String(message.getPdfAttachment()));
            duringSend.run();
            if (sendFailure != null) {
                throw sendFailure;
            }
            message.setId(sentMessageId);
            return null;
        }).when(messageTblDao).persist(any(MessageTbl.class));
        pages = PageServletFixture.with(rights, MessageComposeController.class, () -> controller);
        session = pages.signedIn("POST", "/messenger/CreateMessage").getSession();
        thisWindow = MsgAttachmentStaging.newKey();
        otherWindow = MsgAttachmentStaging.newKey();
        // Two compose windows: this one for patient 101, the other for patient 202.
        MsgAttachmentStaging.stagePdfs(session, thisWindow, 101, "<PDF>FAKE patient 101 chart</PDF>");
        MsgAttachmentStaging.stagePdfs(session, otherWindow, 202, "<PDF>FAKE patient 202 chart</PDF>");
        post("provider", RECIPIENT);
        post("subject", "FAKE subject");
        post("message", "FAKE body");
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    /** One field of the form; without a value, or with {@code null}, the form does not send it. */
    private void post(String name, String... values) {
        fields.remove(name);
        if (values != null && values.length > 0 && values[0] != null) {
            fields.put(name, values);
        }
    }

    /** @return the page that the user gets */
    private String send() throws Exception {
        return open("POST", "/messenger/CreateMessage");
    }

    private String open(String method, String address) throws Exception {
        request = pages.request(method, address);
        request.setSession(session);
        fields.forEach(request::setParameter);
        response = pages.send(request);
        return response.getForwardedUrl();
    }

    private Object shown(String attribute) {
        Object page = request.getAttribute("page");
        if (page instanceof SentMessageViewModel sent) {
            return switch (attribute) {
                case "SentMessageProvs" -> sent.sentTo();
                case NOT_LINKED -> sent.patientLinkAfterSendFailed() ? Boolean.TRUE : null;
                case NOT_RELEASED -> sent.attachmentsAfterSendFailed() ? Boolean.TRUE : null;
                case NOT_ARCHIVED -> sent.archiveAfterSendFailed() ? Boolean.TRUE : null;
                case NOT_REACHED -> sent.recipientsNotReached() ? Boolean.TRUE : null;
                default -> null;
            };
        }
        return lastCompose.get(attribute);
    }

    private String issueToken() {
        return FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.MESSENGER_SEND, null);
    }

    /** The next request of the same page, with the same fields and token. */
    private void repeatSubmission(String token) {
        fields.clear();
        post(FormSubmissionGuard.PARAMETER, token);
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        post("subject", "FAKE subject");
        post("message", "FAKE body");
        post("provider", RECIPIENT);
    }

    /** The form has sent before, and an earlier version of CARLOS kept this of it. */
    private void alreadySent(String saved) {
        String token = issueToken();
        try (FormSubmissionGuard.Claim claim = FormSubmissionGuard.attempt(session, token,
                FormSubmissionGuard.Scope.MESSENGER_SEND, null, 0).claim()) {
            claim.storageStarted();
            claim.saved(saved);
        }
        post(FormSubmissionGuard.PARAMETER, token);
    }

    private static String digest() {
        return SentMessageReceipt.digestOf(new MessageComposeForm(List.of(RECIPIENT), "FAKE body", "FAKE subject", "101",
                null, null, null));
    }

    @ParameterizedTest
    @CsvSource({"show, r, _msg", "showForPatient, w, _msg", "clear, w, _msg", "send, w, _msg"})
    void shouldNeedTheRight_forEachOperation(String handler, String level, String object) {
        DeclaredRights.assertNeeds(controller, handler, level, object);
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "another provider"})
    void shouldSendInTheNameOfTheUser_whateverTheSessionHolds(String before) throws Exception {
        if (!"none".equals(before)) {
            MsgSessionBean bean = new MsgSessionBean();
            bean.setProviderNo("999997");
            bean.setUserName("FAKE Somebody-Else");
            session.setAttribute("msgSessionBean", bean);
        }

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sentBy.get()).isEqualTo("FAKE Sender");
        assertThat(session.getAttribute("msgSessionBean")).asInstanceOf(type(MsgSessionBean.class))
                .returns(USER, MsgSessionBean::getProviderNo);
    }

    @Test
    void shouldRefuseTheMessage_whenNobodyIsTicked() throws Exception {
        post("provider");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(sends.get()).isZero();
        assertThat((String) shown("createMessageError")).contains("No valid recipients");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1-x", "5-", "-"})
    void shouldSendToTheOthers_whenARecipientCannotBeRead(String unreadable) throws Exception {
        post("provider", unreadable, RECIPIENT);

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);
        assertThat(shown(NOT_REACHED)).isEqualTo(true);

        post("provider", unreadable);
        assertThat(send()).isEqualTo(COMPOSE_PAGE);
        assertThat(sends.get()).isEqualTo(1);
    }

    @Nested
    @DisplayName("opening a compose window")
    class Opening {

        @BeforeEach
        void startWithoutFields() {
            fields.clear();
        }

        @Test
        void shouldShowAnEmptyMessage_whenNothingIsNamed() throws Exception {
            assertThat(open("GET", "/messenger/ViewCreateMessage")).isEqualTo(COMPOSE_PAGE);

            // A plain visit starts a new message: the compose page makes its own key.
            assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isNull();
            // The page reads the user's name from it.
            assertThat(session.getAttribute("msgSessionBean")).asInstanceOf(type(MsgSessionBean.class))
                    .returns(USER, MsgSessionBean::getProviderNo).returns("FAKE Sender", MsgSessionBean::getUserName);
        }

        @Test
        void shouldHandOverTheKeyOfTheTransferredItems_whenRedirectedFromTheTransfer() throws Exception {
            post("attachmentKey", thisWindow);

            assertThat(open("GET", "/messenger/ViewCreateMessage")).isEqualTo(COMPOSE_PAGE);

            assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(thisWindow);
        }

        @ParameterizedTest
        @ValueSource(ints = {100, 1000000000, Integer.MAX_VALUE})
        void shouldHandOverACopyOfTheSavedItems_whenTheComposeLinkNamesItsMessage(int messageId) throws Exception {
            String forwardKey = MsgAttachmentStaging.forwardKey(session, messageId);
            MsgAttachmentStaging.stageItems(session, forwardKey, "<root>FAKE chart item</root>");
            post("forwardMessage", Integer.toString(messageId));

            assertThat(open("GET", "/messenger/ViewCreateMessage")).isEqualTo(COMPOSE_PAGE);

            String handedOver = (String) shown(MsgAttachmentStaging.KEY_ATTRIBUTE);
            assertThat(handedOver).isNotEqualTo(forwardKey);
            assertThat(MsgAttachmentStaging.peek(session, handedOver).itemAttachment()).isEqualTo("<root>FAKE chart item</root>");
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "-1", "abc", "01", "99999999999"})
        void shouldShowAnEmptyMessage_whenTheComposeLinkNamesNoMessage(String forwardMessage) throws Exception {
            post("forwardMessage", forwardMessage);

            assertThat(open("GET", "/messenger/ViewCreateMessage")).isEqualTo(COMPOSE_PAGE);

            assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isNull();
        }

        @Test
        void shouldIgnoreTheKey_whenItIsMalformed() throws Exception {
            post("attachmentKey", "<script>");

            assertThat(open("GET", "/messenger/ViewCreateMessage")).isEqualTo(COMPOSE_PAGE);

            assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "POST"})
        void shouldShowAnEmptyMessageAboutThePatient_whenOneIsNamed(String method) throws Exception {
            post("demographic_no", "101");

            assertThat(open(method, "/messenger/SendDemoMessage")).isEqualTo(COMPOSE_PAGE);

            assertThat(shown("demographic_no")).isEqualTo("101");
            assertThat(session.getAttribute("msgSessionBean")).isInstanceOf(MsgSessionBean.class);
        }

        @Test
        void shouldDropOnlyTheAttachmentsOfThisWindow_whenItIsCleared() throws Exception {
            MsgAttachmentStaging.stageItems(session, thisWindow, "<item>document</item>");
            post("attachmentKey", thisWindow);

            assertThat(open("GET", "/messenger/ClearMessage")).isEqualTo(COMPOSE_PAGE);

            assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNull();
            // Issue #4673: Clear in one compose window used to discard what another window, for another patient, had attached.
            assertThat(MsgAttachmentStaging.peek(session, otherWindow).pdfAttachment())
                    .isEqualTo("<PDF>FAKE patient 202 chart</PDF>");
        }

        @Test
        void shouldDropNothing_whenTheClearLinkNamesNoWindow() throws Exception {
            assertThat(open("GET", "/messenger/ClearMessage")).isEqualTo(COMPOSE_PAGE);

            assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNotNull();
            assertThat(MsgAttachmentStaging.peek(session, otherWindow)).isNotNull();
        }
    }

    /**
     * messagetbl.thesubject is a utf8mb4 VARCHAR(128) and the packaged database cuts a longer
     * value off without an error, so the action refuses it. The column
     * counts code points: an emoji is one character, two Java chars.
     */
    @ParameterizedTest
    @ValueSource(strings = {"S", "\uD83D\uDE00"})
    @DisplayName("should send a subject that fills messagetbl.thesubject exactly, an emoji counting as one character")
    void shouldSendTheWholeSubject_whenItFillsTheColumnExactly(String character) throws Exception {
        String subject = character.repeat(MessageTbl.SUBJECT_MAX_LENGTH);
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        post("subject", subject);

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sends.get()).isEqualTo(1);
        assertThat(sentSubject.get()).isEqualTo(subject);
    }

    @ParameterizedTest
    @ValueSource(strings = {"S", "\uD83D\uDE00"})
    @DisplayName("should refuse a subject one character longer than the column, send nothing and keep what was written")
    void shouldRefuseTheSubject_whenItIsOneCharacterLongerThanTheColumn(String character) throws Exception {
        String subject = character.repeat(MessageTbl.SUBJECT_MAX_LENGTH + 1);
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        post("subject", subject);

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(sends.get()).isZero();
        verifyNoInteractions(patientLinks);
        assertThat((String) shown("createMessageError"))
                .isEqualTo(LocaleUtils.getMessage(request, "messenger.CreateMessage.msgSubjectTooLong"))
                .contains(Integer.toString(MessageTbl.SUBJECT_MAX_LENGTH));
        assertThat(shown("ReSubject")).isEqualTo(subject);
        assertThat(shown("ReText")).isEqualTo("FAKE body");
        assertThat(shown("demographic_no")).isEqualTo("101");
        assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(thisWindow);
        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfAttachment())
                .isEqualTo("<PDF>FAKE patient 101 chart</PDF>");
    }

    @Test
    @DisplayName("should measure the subject as it is stored, after its surrounding spaces are trimmed")
    void shouldSendTheTrimmedSubject_whenOnlyItsSurroundingSpacesPassTheColumn() throws Exception {
        String subject = "S".repeat(MessageTbl.SUBJECT_MAX_LENGTH);
        post("subject", "  " + subject + "  ");

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sentSubject.get()).isEqualTo(subject);
    }

    @ParameterizedTest
    @ValueSource(strings = {"recipients", "delivery", "patient"})
    void shouldKeepTheOriginalArchiveCarrier_whenAReplyOrForwardSendIsRedisplayed(String refusal) throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "patient".equals(refusal) ? "202" : "101");
        post("subject", "  FAKE raw <subject> & retry  ");
        post("message", "FAKE raw body H&P + 中文\nretry");
        post("provider", "999998-0-1");
        post("archiveMessageId", "0055", "55");
        noRecipients = "recipients".equals(refusal);
        if ("delivery".equals(refusal)) sentMessageId = null;

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(shown("archiveMessageId")).isEqualTo(55);
        assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(thisWindow);
        assertThat(shown("ReSubject")).isEqualTo("  FAKE raw <subject> & retry  ");
        assertThat(shown("ReText")).isEqualTo("FAKE raw body H&P + 中文\nretry");
        @SuppressWarnings("unchecked")
        List<ContactIdentifier> ticked = (List<ContactIdentifier>) shown("replyList");
        assertThat(ticked).extracting(ContactIdentifier::getCompositeId).containsExactly("999998-0-1");
        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfDemographicNo()).isEqualTo(101);
        assertThat(MsgAttachmentStaging.peek(session, otherWindow).pdfDemographicNo()).isEqualTo(202);
        assertThat(sends.get()).isEqualTo("delivery".equals(refusal) ? 1 : 0);
        verifyNoInteractions(patientLinks);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "2147483648", "55&messageNo=99", "<script>", " 55", "55.0"})
    void shouldLeaveAnInvalidOptionalArchiveCarrierAbsent_withoutLosingTheRefusedCompose(String raw) throws Exception {
        noRecipients = true;
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        post("archiveMessageId", raw);

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(shown("archiveMessageId")).isNull();
        assertThat(shown("ReSubject")).isEqualTo("FAKE subject");
        assertThat(shown("ReText")).isEqualTo("FAKE body");
        assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNotNull();
        assertThat(sends.get()).isZero();
    }

    @Test
    void shouldRejectConflictingRawArchiveCarriers_withoutChoosingTheFirstMessage() throws Exception {
        noRecipients = true;
        post("archiveMessageId", "55", "56");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(shown("archiveMessageId")).isNull();
        assertThat(sends.get()).isZero();
    }

    @Test
    void shouldKeepFreshComposeCompatible_whenNoArchiveCarrierIsSubmitted() throws Exception {
        noRecipients = true;
        assertThat(send()).isEqualTo(COMPOSE_PAGE);
        assertThat(shown("archiveMessageId")).isNull();
        noRecipients = false;
        assertThat(send()).isEqualTo(SENT_PAGE);
        assertThat(sends.get()).isEqualTo(1);
    }

    @Test
    void shouldSendTheRecoveredComposition_whenTheUserRetriesAfterAnOrdinarySendFailure() throws Exception {
        noRecipients = true;
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        post("archiveMessageId", "55");
        assertThat(send()).isEqualTo(COMPOSE_PAGE);
        Object recoveredId = shown("archiveMessageId");
        assertThat(recoveredId).isEqualTo(55);
        String recoveredSubject = (String) shown("ReSubject");
        String recoveredBody = (String) shown("ReText");
        fields.clear();
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        post("subject", recoveredSubject);
        post("message", recoveredBody);
        post("provider", RECIPIENT);
        post("archiveMessageId", recoveredId.toString());
        noRecipients = false;

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sends.get()).isEqualTo(1);
        assertThat(sentPdfs.get()).isEqualTo("<PDF>FAKE patient 101 chart</PDF>");
        assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNull();
        assertThat(MsgAttachmentStaging.peek(session, otherWindow).pdfDemographicNo()).isEqualTo(202);
        verify(patientLinks).attachDemographicToMessage(any(), eq(77), eq(101));
    }

    @Test
    @DisplayName("should send one message when one rendered compose form is submitted twice")
    void shouldSendOnce_whenTheSameRenderedFormIsSubmittedTwice() throws Exception {
        String token = issueToken();
        repeatSubmission(token);

        assertThat(send()).isEqualTo(SENT_PAGE);
        assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);

        // A double click, a re-click during a slow send or a reload of the result page.
        repeatSubmission(token);
        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sends.get()).isEqualTo(1);
        // The repeat ends as the first send did: the same confirmation, for what was sent.
        assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(patientLinks, times(1)).attachDemographicToMessage(any(), eq(77), eq(101));
        // The repeat neither takes nor restores this window's attachments.
        assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNull();
        // A clean send's repeat shows no after-send warning either.
        assertThat(shown(NOT_LINKED)).isNull();
        assertThat(shown(NOT_RELEASED)).isNull();
        assertThat(shown(NOT_ARCHIVED)).isNull();
        assertThat(shown(NOT_REACHED)).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            RECIPIENT + "|false", "101: On Call|false", "101: On Call|true"
    })
    @DisplayName("should confirm a legacy send with its full recipient line and no false failure flags")
    void shouldConfirmTheFullRecipient_whenTheSavedResultIsFromAnEarlierVersion(
            String storedRecipient, boolean requestArchive) throws Exception {
        repeatSubmission(null);
        if (requestArchive) {
            post("archiveMessageId", "55");
            post("archiveAfterSend", "1");
        }
        // The first send took this window's attachments, as a real send does.
        MsgAttachmentStaging.take(session, thisWindow);
        // A session that outlived a redeploy: "id:digest:recipients", with no warning digits.
        String legacy = "77:" + digest() + ":" + storedRecipient;

        alreadySent(legacy);

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(shown("SentMessageProvs")).isEqualTo(storedRecipient);
        assertThat(shown(NOT_LINKED)).isNull();
        assertThat(shown(NOT_RELEASED)).isNull();
        assertThat(shown(NOT_ARCHIVED))
                .isEqualTo(requestArchive ? Boolean.TRUE : null);
    }

    @Test
    void shouldRedisplayAnEditedRepeat_whenItsRecipientsAndSubjectWereCleared() throws Exception {
        String token = issueToken();
        repeatSubmission(token);
        assertThat(send()).isEqualTo(SENT_PAGE);

        repeatSubmission(token);
        post("provider");
        post("subject", null);
        send();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(sends.get()).isEqualTo(1);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"   "})
    @DisplayName("should send with the subject 'none' when the subject is missing or only spaces")
    void shouldSendWithTheSubjectNone_whenTheSubjectIsMissingOrOnlySpaces(String subject) throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        post("subject", subject);

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sentSubject.get()).isEqualTo("none");
    }

    @Test
    @DisplayName("should tick no one again when a refused send had no recipients at all")
    void shouldTickNoOneAgain_whenARefusedSendHadNoRecipients() throws Exception {
        post("attachmentKey", thisWindow);
        post("provider");
        noRecipients = true;

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(shown("replyList")).isEqualTo(List.of());
    }

    @Test
    @DisplayName("should leave a blank recipient id out when ticking a refused send's recipients again")
    void shouldLeaveABlankIdOut_whenTickingARefusedSendsRecipientsAgain() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "202");
        post("provider", " ", "", "999998-0-1");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        @SuppressWarnings("unchecked")
        List<ContactIdentifier> ticked = (List<ContactIdentifier>) shown("replyList");
        assertThat(ticked).extracting(ContactIdentifier::getCompositeId).containsExactly("999998-0-1");
    }

    @Test
    @DisplayName("should send and archive nothing when Send and Archive carries no message replied to")
    void shouldArchiveNothing_whenSendAndArchiveCarriesNoMessage() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        post("archiveAfterSend", "1");

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sends.get()).isEqualTo(1);
        assertThat(shown(NOT_ARCHIVED)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null"})
    @DisplayName("should show a changed unlinked message again when the used form is resubmitted")
    void shouldRedisplayAChangedUnlinkedMessage_whenTheUsedFormIsResubmitted(String noPatient) throws Exception {
        String token = issueToken();
        repeatSubmission(token);
        assertThat(send()).isEqualTo(SENT_PAGE);

        repeatSubmission(token);
        post("demographic_no", noPatient);
        post("message", "FAKE changed body");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(shown("demographic_no")).isNull();
        assertThat(sends.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("should treat repeated and blank recipient ids as one message when the same form is submitted twice")
    void shouldSendOnce_whenTheRecipientIdsRepeatOrAreBlank() throws Exception {
        String token = issueToken();
        repeatSubmission(token);
        post("provider", RECIPIENT, " ", "", RECIPIENT);
        assertThat(send()).isEqualTo(SENT_PAGE);

        // The same recipients ticked in another order, blank ids dropped: the same message.
        repeatSubmission(token);
        post("provider", RECIPIENT);
        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sends.get()).isEqualTo(1);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should show the first send's after-send warnings again when the same form is submitted twice")
    void shouldRepeatTheFirstSendsWarnings_whenTheSameRenderedFormIsSubmittedAgain() throws Exception {
        String token = issueToken();
        doThrow(new IllegalStateException("FAKE patient link failed"))
                .when(patientLinks).attachDemographicToMessage(any(), eq(77), eq(101));
        try (MockedStatic<MsgAttachmentStaging> staging = mockStatic(MsgAttachmentStaging.class, CALLS_REAL_METHODS)) {
            staging.when(() -> MsgAttachmentStaging.releaseSource(any(), eq(thisWindow), any()))
                    .thenThrow(new IllegalStateException("FAKE cleanup failed"));
            repeatSubmission(token);
            assertThat(send()).isEqualTo(SENT_PAGE);
            assertThat(shown(NOT_LINKED))
                    .isEqualTo(Boolean.TRUE);

            // The browser ends on the repeat's page: a double click, or a reload of the sent page.
            repeatSubmission(token);
            assertThat(send()).isEqualTo(SENT_PAGE);
        }

        assertThat(sends.get()).isEqualTo(1);
        assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);
        assertThat(shown(NOT_LINKED))
                .isEqualTo(Boolean.TRUE);
        assertThat(shown(NOT_RELEASED))
                .isEqualTo(Boolean.TRUE);
        assertThat(shown(NOT_ARCHIVED)).isNull();
        // The repeat retries none of the after-send steps.
        verify(patientLinks, times(1)).attachDemographicToMessage(any(), eq(77), eq(101));
    }

    /**
     * #6934: a ticked recipient who is no longer an active provider is left out and the message
     * goes to the others. It used to fail the whole send with HTTP 500; it must not now go out
     * to fewer people than were chosen without the sent page saying so.
     */
    @Test
    @DisplayName("should send to the active recipients and say on the sent page that not everyone chosen received it")
    void shouldWarnOnTheSentPage_whenATickedRecipientIsNoLongerActive() throws Exception {
        post("provider", RECIPIENT, DEPARTED);

        try (LogCapture logs =
                     LogCapture.forLogger(ComposedMessageService.class)) {
            assertThat(send()).isEqualTo(SENT_PAGE);

            // Counted, never named: the log carries no provider number.
            assertThat(logs.messages())
                    .contains("Message not delivered to 1 of its 2 recipients, who are not active providers")
                    .noneMatch(logged -> logged.contains(DEPARTED) || logged.contains(RECIPIENT));
        }
        assertThat(sends.get()).isEqualTo(1);
        assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);
        assertThat(shown(NOT_REACHED)).isEqualTo(Boolean.TRUE);
        assertThat(shown(NOT_ARCHIVED)).isNull();
        assertThat(shown("createMessageError")).isNull();
    }

    @Test
    @DisplayName("should say again that not everyone received it when the partly delivered form is submitted again")
    void shouldRepeatTheNotReachedWarning_whenThePartlyDeliveredFormIsSubmittedAgain() throws Exception {
        String token = issueToken();
        repeatSubmission(token);
        post("provider", RECIPIENT, DEPARTED);
        assertThat(send()).isEqualTo(SENT_PAGE);

        repeatSubmission(token);
        post("provider", DEPARTED, RECIPIENT);
        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sends.get()).isEqualTo(1);
        assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);
        assertThat(shown(NOT_REACHED)).isEqualTo(Boolean.TRUE);
        assertThat(shown(NOT_LINKED)).isNull();
        assertThat(shown(NOT_RELEASED)).isNull();
        assertThat(shown(NOT_ARCHIVED)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"100, true, false", "010, false, true", "000, false, false"})
    @DisplayName("should show a send's warnings when its result was saved with three warning digits, before the fourth was added")
    void shouldReadTheThreeDigitWarnings_whenTheSavedResultPredatesTheNotReachedWarning(
            String digits, boolean patientLinkFailed, boolean attachmentsFailed) throws Exception {
        repeatSubmission(null);
        // The first send took this window's attachments, as a real send does.
        MsgAttachmentStaging.take(session, thisWindow);
        // A session that outlived a redeploy: "id:v2.digest.intent:warnings:recipients" with three digits.
        String saved = "77:v2." + digest() + ".send:" + digits + ":" + RECIPIENT_NAME;

        alreadySent(saved);

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);
        assertThat(shown(NOT_LINKED))
                .isEqualTo(patientLinkFailed ? Boolean.TRUE : null);
        assertThat(shown(NOT_RELEASED))
                .isEqualTo(attachmentsFailed ? Boolean.TRUE : null);
        assertThat(shown(NOT_ARCHIVED)).isNull();
        assertThat(shown(NOT_REACHED)).isNull();
    }

    @Test
    @DisplayName("should confirm the whole recipient line and raise no warning when a versioned result has no warning digits")
    void shouldConfirmTheWholeRecipientLine_whenAVersionedResultHasNoWarningDigits() throws Exception {
        repeatSubmission(null);
        // The first send took this window's attachments, as a real send does.
        MsgAttachmentStaging.take(session, thisWindow);
        // Every versioned result carries its warning digits; one without them is read as recipients only.
        String saved = "77:v2." + digest() + ".send:" + RECIPIENT_NAME;

        alreadySent(saved);

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);
        assertThat(shown(NOT_LINKED)).isNull();
        assertThat(shown(NOT_RELEASED)).isNull();
        assertThat(shown(NOT_ARCHIVED)).isNull();
        assertThat(shown(NOT_REACHED)).isNull();
    }

    @Test
    @DisplayName("should not confirm a changed message as sent when the already used form is submitted again")
    void shouldRedisplayUnsentChange_whenTheUsedFormIsResubmittedWithDifferentContent() throws Exception {
        String token = issueToken();
        repeatSubmission(token);
        assertThat(send()).isEqualTo(SENT_PAGE);

        // The user went back to the page that had sent, changed the message and sent again.
        repeatSubmission(token);
        post("subject", "FAKE corrected subject");
        post("message", "FAKE corrected body");
        String result = send();

        // Not the first send's "message sent" page: the corrected message has not been sent.
        assertThat(result).isEqualTo(COMPOSE_PAGE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(sends.get()).isEqualTo(1);
        assertThat(shown("SentMessageProvs")).isNull();
        assertThat((String) shown("createMessageError")).isNotBlank();
        // The compose page comes back with what was typed, so it can be sent as a new message.
        assertThat(shown("ReSubject")).isEqualTo("FAKE corrected subject");
        assertThat(shown("ReText")).isEqualTo("FAKE corrected body");

        // The page shown again carries a token of its own; sending from it delivers the correction once.
        String fresh = issueToken();
        repeatSubmission(fresh);
        post("subject", "FAKE corrected subject");
        post("message", "FAKE corrected body");
        assertThat(send()).isEqualTo(SENT_PAGE);
        assertThat(sends.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("should not confirm the first send when the used form is submitted again for other recipients")
    void shouldRedisplayUnsentChange_whenTheUsedFormIsResubmittedForOtherRecipients() throws Exception {
        String token = issueToken();
        repeatSubmission(token);
        assertThat(send()).isEqualTo(SENT_PAGE);

        repeatSubmission(token);
        post("provider", "999997-0-1");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(sends.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("should keep the token usable when the first submission was refused before anything was stored")
    void shouldSendOnRetry_whenTheFirstSubmissionWasRefusedBeforeStorage() throws Exception {
        String token = issueToken();
        repeatSubmission(token);
        noRecipients = true;
        assertThat(send()).isEqualTo(COMPOSE_PAGE);
        assertThat(sends.get()).isZero();

        // The same rendering submitted again (the second click of a double click) may still send.
        repeatSubmission(token);
        noRecipients = false;
        assertThat(send()).isEqualTo(SENT_PAGE);
        assertThat(sends.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse a token this session did not issue for the compose form, and send nothing")
    void shouldRefuseWithConflict_whenTheTokenWasNotIssuedForThisForm() throws Exception {
        String foreign = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.APPOINTMENT_ADD, null);
        repeatSubmission(foreign);

        assertThat(send()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(sends.get()).isZero();
        // Nothing was taken from this window: it can still be sent from a freshly opened form.
        assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNotNull();
        verifyNoInteractions(patientLinks);
    }

    @Test
    @DisplayName("should keep sending without a token as before")
    void shouldSendEachSubmission_whenNoTokenIsPosted() throws Exception {
        repeatSubmission(null);
        assertThat(send()).isEqualTo(SENT_PAGE);
        MsgAttachmentStaging.stagePdfs(session, thisWindow, 101, "<PDF>FAKE patient 101 chart</PDF>");
        repeatSubmission(null);
        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sends.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("should send this window's chart PDFs only, and only once")
    void shouldSendOnlyThisWindowsAttachments_whenAnotherWindowHasAttachments() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sentPdfs.get()).isEqualTo("<PDF>FAKE patient 101 chart</PDF>");
        assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNull();
        assertThat(MsgAttachmentStaging.peek(session, otherWindow).pdfAttachment())
                .isEqualTo("<PDF>FAKE patient 202 chart</PDF>");
        verify(patientLinks).attachDemographicToMessage(any(), eq(77), eq(101));
    }

    @Test
    @DisplayName("should release the items saved for a message once a reply carrying them is sent")
    void shouldReleaseTheMessagesSavedItems_whenAReplyCarryingThemIsSent() throws Exception {
        String saved = MsgAttachmentStaging.forwardKey(session, 55);
        MsgAttachmentStaging.stageItems(session, saved, "<root>FAKE saved item</root>");
        String reply = MsgAttachmentStaging.composeKey(session, 55);
        post("attachmentKey", reply);

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sentItems.get()).isEqualTo("<root>FAKE saved item</root>");
        assertThat(MsgAttachmentStaging.peek(session, saved)).isNull();
        assertThat(MsgAttachmentStaging.peek(session, MsgAttachmentStaging.composeKey(session, 55)))
                .isNull();
    }

    @Test
    @DisplayName("should send no attachments when the form names no compose window")
    void shouldSendNoAttachments_whenComposeKeyMissing() throws Exception {
        post("demographic_no", "101");

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sentPdfs.get()).isNull();
        assertThat(sentItems.get()).isNull();
        assertThat(MsgAttachmentStaging.peek(session, otherWindow)).isNotNull();
    }

    @Test
    @DisplayName("should refuse chart PDFs on a message linked to another patient and keep everything")
    void shouldRefuseChartPdfs_whenMessageLinkedToAnotherPatient() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "202");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(sends.get()).isZero();
        verify(patientLinks, never()).attachDemographicToMessage(any(), anyInt(), anyInt());
        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfAttachment())
                .isEqualTo("<PDF>FAKE patient 101 chart</PDF>");
        assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(thisWindow);
        assertThat((String) shown("createMessageError")).contains("different patient");
        assertThat(shown("ReSubject")).isEqualTo("FAKE subject");
        assertThat(shown("ReText")).isEqualTo("FAKE body");
        assertThat(shown("demographic_no")).isEqualTo("202");
    }

    @Test
    @DisplayName("should refuse chart PDFs larger than a message can hold, which the database would cut in two, and keep everything")
    void shouldRefuseChartPdfs_whenLargerThanAMessageCanHold() throws Exception {
        String tooLarge = "<PDF>" + "A".repeat(MessageTbl.PDF_ATTACHMENT_MAX_BYTES) + "</PDF>";
        MsgAttachmentStaging.stagePdfs(session, thisWindow, 101, tooLarge);
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(sends.get()).isZero();
        assertThat((String) shown("createMessageError"))
                .isEqualTo(MsgAttachmentStaging.PDFS_TOO_LARGE);
        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfAttachment()).isEqualTo(tooLarge);
        assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(thisWindow);
    }

    @Test
    @DisplayName("should refuse chart PDFs that fit only until the send doubles a backslash of a title, and keep everything")
    void shouldRefuseChartPdfs_whenTheyOnlyOverflowOnceQuoted() throws Exception {
        // As staged this is exactly the column's size; the send stores it one byte over.
        String record = "<PDF>" + "A".repeat(MessageTbl.PDF_ATTACHMENT_MAX_BYTES - "<PDF></PDF>".length() - 1) + "\\" + "</PDF>";
        assertThat(record).hasSize(MessageTbl.PDF_ATTACHMENT_MAX_BYTES);
        MsgAttachmentStaging.stagePdfs(session, thisWindow, 101, record);
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(sends.get()).isZero();
        assertThat((String) shown("createMessageError"))
                .isEqualTo(MsgAttachmentStaging.PDFS_TOO_LARGE);
        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfAttachment()).isEqualTo(record);
        assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(thisWindow);
    }

    @Test
    @DisplayName("should send chart PDFs that fill a message exactly once a backslash of a title is doubled")
    void shouldSendChartPdfs_whenTheyFillAMessageExactlyOnceQuoted() throws Exception {
        String record = "<PDF>" + "A".repeat(MessageTbl.PDF_ATTACHMENT_MAX_BYTES - "<PDF></PDF>".length() - 2) + "\\" + "</PDF>";
        MsgAttachmentStaging.stagePdfs(session, thisWindow, 101, record);
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sends.get()).isEqualTo(1);
        assertThat(sentPdfs.get()).isEqualTo(record.replace("\\", "\\\\"));
    }

    @Test
    @DisplayName("should send chart PDFs that fill a message exactly")
    void shouldSendChartPdfs_whenTheyFillAMessageExactly() throws Exception {
        String exact = "<PDF>" + "A".repeat(MessageTbl.PDF_ATTACHMENT_MAX_BYTES - "<PDF></PDF>".length()) + "</PDF>";
        assertThat(exact).hasSize(MessageTbl.PDF_ATTACHMENT_MAX_BYTES);
        MsgAttachmentStaging.stagePdfs(session, thisWindow, 101, exact);
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");

        assertThat(send()).isEqualTo(SENT_PAGE);

        assertThat(sends.get()).isEqualTo(1);
        assertThat(sentPdfs.get()).isEqualTo(exact);
    }

    @Test
    @DisplayName("should tick the refused message's recipients again, leaving out an id that is not a contact's")
    void shouldTickTheRecipientsAgain_whenASendIsRefused() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "202");
        post("provider", "999998-0-1", "FAKE-recipient", "5-");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        @SuppressWarnings("unchecked")
        List<ContactIdentifier> ticked = (List<ContactIdentifier>) shown("replyList");
        assertThat(ticked).extracting(ContactIdentifier::getCompositeId).containsExactly("999998-0-1");
    }

    @Test
    @DisplayName("should refuse chart PDFs on a message whose patient link was cleared")
    void shouldRefuseChartPdfs_whenPatientLinkCleared() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(sends.get()).isZero();
        assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNotNull();
    }

    @Test
    @DisplayName("should refuse once, then send without them, when the session released this window's attachments")
    void shouldRefuseOnceThenSendWithoutThem_whenTheSessionReleasedThisWindowsAttachments() throws Exception {
        // Attachments staged in enough other windows push this window's out of the session.
        for (int i = 0; i < MsgAttachmentStaging.MAX_ENTRIES; i++) {
            MsgAttachmentStaging.stageItems(session, MsgAttachmentStaging.newKey(), "<root/>");
        }
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(sends.get()).isZero();
        assertThat((String) shown("createMessageError")).contains("attachments were released");
        assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(thisWindow);
        assertThat(shown("ReText")).isEqualTo("FAKE body");
        assertThat(shown("demographic_no")).isEqualTo("101");

        // The user has been told; sending again goes out without them.
        assertThat(send()).isEqualTo(SENT_PAGE);
        assertThat(sends.get()).isEqualTo(1);
        assertThat(sentPdfs.get()).isNull();
        assertThat(sentItems.get()).isNull();
    }

    @Test
    @DisplayName("should put the attachments back when there is no valid recipient")
    void shouldKeepAttachments_whenNoValidRecipients() throws Exception {
        noRecipients = true;
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(sends.get()).isZero();
        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfAttachment())
                .isEqualTo("<PDF>FAKE patient 101 chart</PDF>");
        assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(thisWindow);
    }

    @Test
    void shouldKeepTheChooserClear_whenTheInflightSendReturnsNoMessageId() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        duringSend = () -> MsgAttachmentStaging.stagePdfs(session, thisWindow, 101, null);
        sentMessageId = null;

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNull();
        assertThat(MsgAttachmentStaging.peek(session, otherWindow).pdfDemographicNo()).isEqualTo(202);
        assertThat(shown("ReText")).isEqualTo("FAKE body");
        assertThat(shown("ReSubject")).isEqualTo("FAKE subject");
        assertThat(shown(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(thisWindow);
        assertThat((String) shown("createMessageError")).contains("Failed to send");
    }

    @Test
    void shouldKeepDiscardedAttachmentsAbsent_whenTheInflightSendThrows() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        duringSend = () -> MsgAttachmentStaging.discard(session, thisWindow);
        sendFailure = new IllegalStateException("FAKE transport failure");

        send();

        assertThat(response.getStatus()).isEqualTo(500);

        assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNull();
        assertThat(MsgAttachmentStaging.peek(session, otherWindow).pdfDemographicNo()).isEqualTo(202);
    }

    @Test
    void shouldKeepTheNewerReplacement_whenTheInflightSendFails() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        duringSend = () -> MsgAttachmentStaging.stagePdfs(session, thisWindow, 202, "<PDF>FAKE replacement</PDF>");
        sentMessageId = null;

        assertThat(send()).isEqualTo(COMPOSE_PAGE);

        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfAttachment())
                .isEqualTo("<PDF>FAKE replacement</PDF>");
        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfDemographicNo()).isEqualTo(202);
    }

    @Test
    void shouldKeepTheNewerSendRestorable_whenTheOlderSendSucceeds() throws Exception {
        post("attachmentKey", thisWindow);
        post("demographic_no", "101");
        AtomicReference<MsgAttachmentStaging.Staged> newerSend = new AtomicReference<>();
        duringSend = () -> {
            MsgAttachmentStaging.stagePdfs(session, thisWindow, 202, "<PDF>FAKE newer send</PDF>");
            newerSend.set(MsgAttachmentStaging.take(session, thisWindow));
        };

        assertThat(send()).isEqualTo(SENT_PAGE);
        MsgAttachmentStaging.restore(session, thisWindow, newerSend.get());

        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfAttachment())
                .isEqualTo("<PDF>FAKE newer send</PDF>");
        assertThat(MsgAttachmentStaging.peek(session, thisWindow).pdfDemographicNo()).isEqualTo(202);
    }

    /**
     * #6042: Send and Archive archives the message replied to only once the reply is sent, and
     * only the replying provider's own local copy. The page used to archive it first, so a
     * refused reply left it archived with no reply.
     */
    @Nested
    @DisplayName("Send and Archive")
    class SendAndArchive {

        private final MessageList ownCopy = new MessageList();

        @BeforeEach
        void replyToMessage55() {
            ownCopy.setProviderNo(USER);
            ownCopy.setMessage(55L);
            ownCopy.setStatus(MessageList.STATUS_READ);
            ownCopy.setRemoteLocation(0);
            ownCopy.setDestinationFacilityId(0);
            when(messageListDao.findByProviderNoAndMessageNo(USER, 55L)).thenAnswer(lookup -> {
                // The message replied to is looked up only once the reply has gone out.
                assertThat(sends.get()).isEqualTo(1);
                return List.of(ownCopy);
            });
            post("attachmentKey", thisWindow);
            post("demographic_no", "101");
            post("archiveMessageId", "55");
        }

        @Test
        void shouldArchiveTheMessageRepliedTo_afterTheReplyIsSent() throws Exception {
            post("archiveAfterSend", "1");

            assertThat(send()).isEqualTo(SENT_PAGE);

            assertThat(sends.get()).isEqualTo(1);
            assertThat(ownCopy.getStatus()).isEqualTo(MessageList.STATUS_DELETED);
            verify(messageListDao).merge(ownCopy);
            assertThat(shown(NOT_ARCHIVED)).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"persistence", "privilege"})
        void shouldWarnAndStillArchive_whenTheSentReplyCannotBeLinkedToItsPatient(String failure) throws Exception {
            post("archiveAfterSend", "1");
            RuntimeException refused = "privilege".equals(failure)
                    ? new SecurityException("FAKE patient privilege changed")
                    : new DataAccessResourceFailureException("FAKE patient link failed");
            doThrow(refused).when(patientLinks).attachDemographicToMessage(any(), eq(77), eq(101));

            assertThat(send()).isEqualTo(SENT_PAGE);

            assertThat(sends.get()).isEqualTo(1);
            assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);
            assertThat(shown(NOT_LINKED)).isEqualTo(Boolean.TRUE);
            assertThat(shown(NOT_RELEASED)).isNull();
            assertThat(shown(NOT_ARCHIVED)).isNull();
            assertThat(shown("createMessageError")).isNull();
            assertThat(ownCopy.getStatus()).isEqualTo(MessageList.STATUS_DELETED);
            verify(messageListDao, times(1)).merge(ownCopy);
            assertThat(MsgAttachmentStaging.peek(session, thisWindow)).isNull();
            assertThat(MsgAttachmentStaging.peek(session, otherWindow).pdfDemographicNo()).isEqualTo(202);
        }

        /**
         * A reply that did not reach everyone it was addressed to leaves the message replied to in
         * the inbox, to follow up; the sent page says so and how to archive it (CodeRabbit, #6934).
         */
        @Test
        void shouldKeepTheMessageRepliedTo_whenTheReplyDidNotReachEveryRecipient() throws Exception {
            post("archiveAfterSend", "1");
            post("provider", RECIPIENT, DEPARTED);

            assertThat(send()).isEqualTo(SENT_PAGE);

            assertThat(sends.get()).isEqualTo(1);
            assertThat(shown(NOT_REACHED))
                    .isEqualTo(Boolean.TRUE);
            assertThat(shown(NOT_ARCHIVED))
                    .isEqualTo(Boolean.TRUE);
            assertThat(ownCopy.getStatus()).isEqualTo(MessageList.STATUS_READ);
            verify(messageListDao, never()).findByProviderNoAndMessageNo(USER, 55L);
            verify(messageListDao, never()).merge(any(MessageList.class));
        }

        @Test
        void shouldShowHowToArchiveAnAlreadySentReply_whenTheUsedFormRequestsArchiving() throws Exception {
            String token = issueToken();
            repeatSubmission(token);
            post("archiveMessageId", "55");
            assertThat(send()).isEqualTo(SENT_PAGE);
            assertThat(shown(NOT_ARCHIVED)).isNull();

            repeatSubmission(token);
            post("archiveMessageId", "55");
            post("archiveAfterSend", "1");
            assertThat(send()).isEqualTo(SENT_PAGE);

            assertThat(sends.get()).isEqualTo(1);
            assertThat(shown(NOT_ARCHIVED))
                    .isEqualTo(Boolean.TRUE);
            verify(messageListDao, never()).findByProviderNoAndMessageNo(USER, 55L);
        }

        @Test
        void shouldRepeatTheArchiveWarning_whenTheSameReplyFormIsSubmittedAgainAfterArchivingFailed() throws Exception {
            String token = issueToken();
            doThrow(new DataRetrievalFailureException("FAKE archive failed"))
                    .when(messageListDao).findByProviderNoAndMessageNo(USER, 55L);
            repeatSubmission(token);
            post("archiveMessageId", "55");
            post("archiveAfterSend", "1");
            assertThat(send()).isEqualTo(SENT_PAGE);
            assertThat(shown(NOT_ARCHIVED))
                    .isEqualTo(Boolean.TRUE);

            repeatSubmission(token);
            post("archiveMessageId", "55");
            post("archiveAfterSend", "1");
            assertThat(send()).isEqualTo(SENT_PAGE);

            assertThat(sends.get()).isEqualTo(1);
            assertThat(shown(NOT_ARCHIVED))
                    .isEqualTo(Boolean.TRUE);
            assertThat(shown(NOT_LINKED)).isNull();
            // The repeat does not try to archive again.
            verify(messageListDao, times(1)).findByProviderNoAndMessageNo(USER, 55L);
        }

        @Test
        void shouldWarnAndStillArchive_whenSavedAttachmentCleanupFailsAfterTheReplyIsSent() throws Exception {
            post("archiveAfterSend", "1");
            try (MockedStatic<MsgAttachmentStaging> staging = mockStatic(MsgAttachmentStaging.class, CALLS_REAL_METHODS)) {
                staging.when(() -> MsgAttachmentStaging.releaseSource(any(), eq(thisWindow), any()))
                        .thenThrow(new IllegalStateException("FAKE cleanup failed"));

                assertThat(send()).isEqualTo(SENT_PAGE);

                assertThat(sends.get()).isEqualTo(1);
                assertThat(shown(NOT_RELEASED)).isEqualTo(Boolean.TRUE);
                assertThat(shown(NOT_LINKED)).isNull();
                assertThat(shown(NOT_ARCHIVED)).isNull();
                assertThat(ownCopy.getStatus()).isEqualTo(MessageList.STATUS_DELETED);
                verify(patientLinks).attachDemographicToMessage(any(), eq(77), eq(101));
                verify(messageListDao, times(1)).merge(ownCopy);
                staging.verify(() -> MsgAttachmentStaging.restore(any(), any(), any()), never());
            }
        }

        @Test
        void shouldShowEveryFailure_whenPatientLinkCleanupAndArchiveAllFailAfterSending() throws Exception {
            post("archiveAfterSend", "1");
            doThrow(new IllegalStateException("FAKE patient link failed"))
                    .when(patientLinks).attachDemographicToMessage(any(), eq(77), eq(101));
            doThrow(new DataRetrievalFailureException("FAKE archive failed"))
                    .when(messageListDao).findByProviderNoAndMessageNo(USER, 55L);
            try (MockedStatic<MsgAttachmentStaging> staging = mockStatic(MsgAttachmentStaging.class, CALLS_REAL_METHODS)) {
                staging.when(() -> MsgAttachmentStaging.releaseSource(any(), eq(thisWindow), any()))
                        .thenThrow(new IllegalStateException("FAKE cleanup failed"));

                assertThat(send()).isEqualTo(SENT_PAGE);

                assertThat(sends.get()).isEqualTo(1);
                assertThat(shown("SentMessageProvs")).isEqualTo(RECIPIENT_NAME);
                assertThat(shown(NOT_LINKED)).isEqualTo(Boolean.TRUE);
                assertThat(shown(NOT_RELEASED)).isEqualTo(Boolean.TRUE);
                assertThat(shown(NOT_ARCHIVED)).isEqualTo(Boolean.TRUE);
                verify(messageListDao, times(1)).findByProviderNoAndMessageNo(USER, 55L);
                staging.verify(() -> MsgAttachmentStaging.restore(any(), any(), any()), never());
            }
        }

        @Test
        void shouldWarnWithoutArchiving_whenAnOrdinarySentMessageCannotBeLinkedToItsPatient() throws Exception {
            doThrow(new IllegalStateException("FAKE patient link failed"))
                    .when(patientLinks).attachDemographicToMessage(any(), eq(77), eq(101));

            assertThat(send()).isEqualTo(SENT_PAGE);

            assertThat(sends.get()).isEqualTo(1);
            assertThat(shown(NOT_LINKED)).isEqualTo(Boolean.TRUE);
            verifyNoInteractions(messageListDao);
            assertThat(ownCopy.getStatus()).isEqualTo(MessageList.STATUS_READ);
        }

        @ParameterizedTest
        @ValueSource(strings = {"recipients", "patient", "delivery"})
        void shouldLeaveTheMessageRepliedToInTheInbox_whenTheReplyIsRefused(String refusal) throws Exception {
            post("archiveAfterSend", "1");
            switch (refusal) {
                case "recipients" -> noRecipients = true;
                case "patient" -> post("demographic_no", "202");
                default -> sentMessageId = null;
            }

            assertThat(send()).isEqualTo(COMPOSE_PAGE);

            verifyNoInteractions(messageListDao);
            assertThat(ownCopy.getStatus()).isEqualTo(MessageList.STATUS_READ);
            // The redisplayed page still carries the message replied to, for the next try.
            assertThat(shown("archiveMessageId")).isEqualTo(55);
        }

        @Test
        void shouldNotArchive_whenAPlainSendCarriesTheMessageRepliedTo() throws Exception {
            assertThat(send()).isEqualTo(SENT_PAGE);

            verifyNoInteractions(messageListDao);
            assertThat(ownCopy.getStatus()).isEqualTo(MessageList.STATUS_READ);
        }

        @Test
        void shouldArchiveNothing_whenTheProviderDidNotReceiveTheMessage() throws Exception {
            post("archiveAfterSend", "1");
            doReturn(List.of()).when(messageListDao).findByProviderNoAndMessageNo(USER, 55L);

            assertThat(send()).isEqualTo(SENT_PAGE);

            verify(messageListDao, never()).merge(any());
        }

        @Test
        void shouldSayTheMessageIsStillInTheInbox_whenTheArchiveStepItselfFails() throws Exception {
            post("archiveAfterSend", "1");
            doThrow(new IllegalStateException("FAKE archive step failed"))
                    .when(messageListDao).findByProviderNoAndMessageNo(USER, 55L);

            // The reply is sent; the archive failure is reported on the sent page, not thrown.
            assertThat(send()).isEqualTo(SENT_PAGE);

            assertThat(sends.get()).isEqualTo(1);
            assertThat(shown(NOT_ARCHIVED))
                    .isEqualTo(Boolean.TRUE);
            assertThat(ownCopy.getStatus()).isEqualTo(MessageList.STATUS_READ);
        }

        @Test
        void shouldSayTheMessageIsStillInTheInbox_whenTheArchiveFailsAfterTheReplyIsSent() throws Exception {
            post("archiveAfterSend", "1");
            doThrow(new DataRetrievalFailureException("FAKE database failure"))
                    .when(messageListDao).findByProviderNoAndMessageNo(USER, 55L);

            // The reply is sent and stays sent; the sent page says the original is still in the inbox.
            assertThat(send()).isEqualTo(SENT_PAGE);

            assertThat(sends.get()).isEqualTo(1);
            assertThat(shown(NOT_ARCHIVED))
                    .isEqualTo(Boolean.TRUE);
        }
    }
}
