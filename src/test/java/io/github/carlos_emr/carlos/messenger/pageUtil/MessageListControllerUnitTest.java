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

import java.util.List;

import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The lists of messages")
@Tag("unit")
@Tag("messenger")
class MessageListControllerUnitTest extends CarlosUnitTestBase {

    private static final String MAILBOX = "/WEB-INF/jsp/messenger/DisplayMessages.jsp";
    private static final String MAILBOX_ADDRESS = "/carlos/messenger/DisplayMessages";
    private static final String PATIENT_ADDRESS =
            "/carlos/messenger/DisplayDemographicMessages?demographic_no=42";
    private static final String PATIENT_LIST = "/WEB-INF/jsp/messenger/DisplayDemographicMessages.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MessagingManager messages = mock(MessagingManager.class);
    private final MessengerDemographicManager patientLinks = mock(MessengerDemographicManager.class);
    private final MsgSessionBeanResolver sessionBeans = mock(MsgSessionBeanResolver.class);
    private final MsgAttachmentAccess access = mock(MsgAttachmentAccess.class);
    private final MessageListViewModelAssembler listAssembler = mock(MessageListViewModelAssembler.class);
    private final MessageListController controller = new MessageListController(
            messages, patientLinks, sessionBeans, rights, access, listAssembler);
    private PageServletFixture pages;

    private MsgDisplayMessagesBean lastBean;
    private Integer lastFailureCount;

    @BeforeEach
    void setUp() {
        lastBean = null;
        lastFailureCount = null;
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(listAssembler.assembleMailbox(any(), any(), anyString(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> {
                    lastBean = call.getArgument(0);
                    lastFailureCount = call.getArgument(8);
                    return new MessageListViewModel(
                            MessengerScheduleNav.POPUP, 0, "", "", "!date", lastBean.getFilter(),
                            false, lastFailureCount, "", "", "", "", "", "", "", "", "", null,
                            "", "", "", "", "", "", null, null, null, List.of());
                });
        when(listAssembler.assemblePatientList(any(), anyString(), any(), any(), any()))
                .thenReturn(new MessageListViewModel(
                        MessengerScheduleNav.POPUP, 3, "42", "", "date", "",
                        false, null, null, null, null, null, null, null, null, null, null, "",
                        null, "", null, "", "", "", null, null, null, List.of()));
        pages = PageServletFixture.with(rights, MessageListController.class, () -> controller);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({"showMailbox, r", "archive, w", "markRead, w", "markUnread, w", "restore, w", "archiveOpened, r",
            "showForPatient, r", "unlinkFromPatient, w"})
    void shouldNeedTheRightOnMessages_forEachOperation(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_msg");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldShowTheMailbox_withoutChangingAMessage(String method) throws Exception {
        assertThat(send(method, "/messenger/DisplayMessages", "messageNo", "100").getForwardedUrl()).isEqualTo(MAILBOX);

        verify(sessionBeans).resolve(any(), any());
        verifyNoInteractions(messages, patientLinks);
    }

    /** The buttons have addresses of their own: this one would show the list as if the change had been made. */
    @ParameterizedTest
    @ValueSource(strings = {"btnDelete", "btnRead", "btnUnread"})
    void shouldRefuseAButton_onTheAddressOfTheMailbox(String button) throws Exception {
        assertThat(send("POST", "/messenger/DisplayMessages", button, "", "messageNo", "100").getStatus()).isEqualTo(400);

        verifyNoInteractions(messages);
    }

    @ParameterizedTest
    @CsvSource({"ArchiveMessages, del", "MarkMessagesRead, read", "MarkMessagesUnread, new", "ReDisplayMessages, read"})
    void shouldChangeTheTickedMessages_ofTheUser(String address, String status) throws Exception {
        assertThat(send("POST", "/messenger/" + address, "messageNo", "100", "messageNo", "200").getRedirectedUrl())
                .isEqualTo(MAILBOX_ADDRESS);

        verify(messages).setStatusOfMessages(any(), eq(List.of(100L, 200L)), eq(status));
        verifyNoMoreInteractions(messages);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ArchiveMessages", "MarkMessagesRead", "MarkMessagesUnread", "ReDisplayMessages"})
    void shouldLeadToTheMailbox_whenNothingIsTicked(String address) throws Exception {
        assertThat(send("POST", "/messenger/" + address).getRedirectedUrl()).isEqualTo(MAILBOX_ADDRESS);

        verifyNoInteractions(messages);
    }

    @Test
    void shouldChangeNothing_whenATickedNumberIsUnreadable() throws Exception {
        assertThat(send("POST", "/messenger/ArchiveMessages", "messageNo", "100", "messageNo", "FAKE").getStatus())
                .isEqualTo(400);

        verifyNoInteractions(messages);
    }

    @ParameterizedTest
    @CsvSource({"0,", "2, 2"})
    void shouldTellThePageHowManyWereNotChanged_afterAChange(int unchanged, Integer told) throws Exception {
        when(messages.setStatusOfMessages(any(), any(), any())).thenReturn(unchanged);

        MockHttpServletRequest post = pages.signedIn("POST", "/messenger/ArchiveMessages");
        post.addParameter("messageNo", "100");
        HttpSession session = post.getSession();
        String list = pages.send(post).getRedirectedUrl();

        assertThat(list).isEqualTo(MAILBOX_ADDRESS);
        MockHttpServletRequest first = pages.request("GET", "/messenger/DisplayMessages");
        first.setSession(session);
        pages.send(first);
        assertThat(lastFailureCount).isEqualTo(told);
        MockHttpServletRequest second = pages.request("GET", "/messenger/DisplayMessages");
        second.setSession(session);
        pages.send(second);
        assertThat(lastFailureCount).isNull();
    }

    @Test
    void shouldClearPendingUnchangedCount_whenSubsequentChangeSucceeds() throws Exception {
        when(messages.setStatusOfMessages(any(), any(), any())).thenReturn(2, 0);

        MockHttpServletRequest firstChange = pages.signedIn("POST", "/messenger/ArchiveMessages");
        firstChange.addParameter("messageNo", "100");
        HttpSession session = firstChange.getSession();
        assertThat(pages.send(firstChange).getRedirectedUrl()).isEqualTo(MAILBOX_ADDRESS);

        MockHttpServletRequest secondChange = pages.request("POST", "/messenger/MarkMessagesRead");
        secondChange.setSession(session);
        secondChange.addParameter("messageNo", "100");
        assertThat(pages.send(secondChange).getRedirectedUrl()).isEqualTo(MAILBOX_ADDRESS);

        MockHttpServletRequest mailbox = pages.request("GET", "/messenger/DisplayMessages");
        mailbox.setSession(session);
        pages.send(mailbox);
        assertThat(lastFailureCount).isNull();
    }

    /** The window can be loaded again, and shows the box, the order and the search that were open. */
    @ParameterizedTest
    @CsvSource({"ArchiveMessages, 0", "MarkMessagesRead, 0", "MarkMessagesUnread, 0", "ReDisplayMessages, 2", "DeleteMessage, 0"})
    void shouldReturnToTheOpenMailbox_afterAChange(String address, String box) throws Exception {
        when(access.find(any(), eq(100))).thenReturn(new MessageTbl());

        assertThat(send("POST", "/messenger/" + address, "messageNo", "100", "boxType", box, "orderby", "!subject",
                "searchString", "FAKE & words", "scheduleNav", "1", "demographic_no", "42").getRedirectedUrl())
                .isEqualTo(MAILBOX_ADDRESS + "?boxType=" + box
                        + "&orderby=%21subject&searchString=FAKE+%26+words&scheduleNav=1");
    }

    /** The window of a message that was opened from the list of a patient does not name the patient. */
    @ParameterizedTest
    @CsvSource({"42, ?boxType=3&demographic_no=42", "'', ''"})
    void shouldReturnToTheListOfThePatient_ifThePatientIsNamed(String patient, String expected) throws Exception {
        when(access.find(any(), eq(100))).thenReturn(new MessageTbl());

        assertThat(send("POST", "/messenger/DeleteMessage", "messageNo", "100", "boxType", "3", "demographic_no", patient)
                .getRedirectedUrl()).isEqualTo(MAILBOX_ADDRESS + expected);
    }

    @ParameterizedTest
    @CsvSource({"false, FAKE words", "true,"})
    void shouldListTheMessagesOfTheUser_withTheSearchThatIsOpen(boolean cleared, String filter) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/messenger/DisplayMessages");
        request.addParameter("searchString", "FAKE words");
        request.addParameter("providerNo", "111111");
        if (cleared) {
            request.addParameter("btnClearSearch", "");
        }

        pages.send(request);

        assertThat(lastBean.getProviderNo()).isEqualTo("999998");
        assertThat(lastBean.getFilter()).isEqualTo(filter == null ? new MsgDisplayMessagesBean().getFilter() : filter);
    }

    @Test
    void shouldArchiveTheOpenedMessage_whenItIsTheUsersOwn() throws Exception {
        when(access.find(any(), eq(100))).thenReturn(new MessageTbl());

        assertThat(send("POST", "/messenger/DeleteMessage", "messageNo", "100").getRedirectedUrl())
                .isEqualTo(MAILBOX_ADDRESS);

        verify(messages).deleteMessage(any(), eq(100));
    }

    @ParameterizedTest
    @CsvSource({"100, 404", "FAKE, 400", ", 400"})
    void shouldArchiveNothing_withoutAMessageOfTheUser(String messageNo, int status) throws Exception {
        assertThat(send("POST", "/messenger/DeleteMessage", "messageNo", messageNo == null ? "" : messageNo).getStatus())
                .isEqualTo(status);

        verifyNoInteractions(messages);
    }

    /** What can refuse the page comes first, or the change is made and the user sees a refusal. */
    @ParameterizedTest
    @ValueSource(strings = {"ArchiveMessages", "DeleteMessage"})
    void shouldResolveTheUserBeforeTheChange_forEachWrite(String address) throws Exception {
        when(access.find(any(), eq(100))).thenReturn(new MessageTbl());
        when(sessionBeans.resolve(any(), any())).thenThrow(new SecurityException("FAKE no provider record"));

        assertThat(send("POST", "/messenger/" + address, "messageNo", "100").getStatus()).isEqualTo(403);

        verifyNoInteractions(messages);
    }

    @Test
    void shouldShowTheMessagesOfAPatient_whenTheChartMayBeRead() throws Exception {
        when(access.canReadChart(any(), eq("42"))).thenReturn(true);

        assertThat(send("GET", "/messenger/DisplayDemographicMessages", "demographic_no", "42", "orderby", "date",
                "boxType", "3").getForwardedUrl()).isEqualTo(PATIENT_LIST);

        verifyNoInteractions(messages, patientLinks);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-42", "+42", "042", "42 ", "42\r\nFAKE", "FAKE", "99999999999", "43"})
    void shouldAnswerNotFound_withoutAReadablePatient(String patient) throws Exception {
        when(access.canReadChart(any(), any()))
                .thenAnswer(call -> !"43".equals(call.getArgument(1)));

        assertThat(send("GET", "/messenger/DisplayDemographicMessages", "demographic_no", patient).getStatus()).isEqualTo(404);
        assertThat(send("GET", "/messenger/DisplayMessages", "boxType", "3", "demographic_no", patient).getStatus())
                .isEqualTo(404);
        assertThat(send("POST", "/messenger/UnlinkDemographicMessages", "messageNo", "100", "demographic_no", patient)
                .getStatus()).isEqualTo(404);
        verifyNoInteractions(messages, patientLinks, sessionBeans);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ArchiveMessages", "MarkMessagesRead", "MarkMessagesUnread"})
    void shouldChangeNothing_whenTheChartOfTheListMayNotBeRead(String address) throws Exception {
        assertThat(send("POST", "/messenger/" + address, "messageNo", "100", "boxType", "3", "demographic_no", "42")
                .getStatus()).isEqualTo(404);

        verifyNoInteractions(messages, sessionBeans);
    }

    /** These two need a role that may read patients. The list to which they lead asks for the chart of this patient. */
    @ParameterizedTest
    @CsvSource({"DeleteMessage, true, 302", "DeleteMessage, false, 404", "ReDisplayMessages, true, 302",
            "ReDisplayMessages, false, 404"})
    void shouldLeadToTheListOfAPatient_onlyForARoleThatMayReadPatients(String address, boolean readsPatients, int status)
            throws Exception {
        when(access.find(any(), eq(100))).thenReturn(new MessageTbl());
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), any())).thenReturn(readsPatients);

        MockHttpServletResponse response = send("POST", "/messenger/" + address, "messageNo", "100", "boxType", "3",
                "demographic_no", "42");

        assertThat(response.getStatus()).isEqualTo(status);
        verify(access, never()).canReadChart(any(), any());
        if (!readsPatients) {
            verifyNoInteractions(messages, sessionBeans);
        }
    }

    @Test
    void shouldAnswerNotFound_whenNoPatientIsNamed() throws Exception {
        assertThat(send("GET", "/messenger/DisplayDemographicMessages").getStatus()).isEqualTo(404);
        assertThat(send("GET", "/messenger/DisplayMessages", "boxType", "3").getStatus()).isEqualTo(404);
    }

    /** Ticked messages belong to the address that unlinks them. */
    @Test
    void shouldRefuseTickedMessages_onTheListOfThePatient() throws Exception {
        assertThat(send("GET", "/messenger/DisplayDemographicMessages", "demographic_no", "42", "messageNo", "100")
                .getStatus()).isEqualTo(400);
    }

    @Test
    void shouldUnlinkTheTickedMessages_fromThePatient() throws Exception {
        when(access.canReadChart(any(), eq("42"))).thenReturn(true);
        when(access.find(any(), anyInt())).thenReturn(new MessageTbl());

        assertThat(send("POST", "/messenger/UnlinkDemographicMessages", "demographic_no", "42", "messageNo", "100",
                "messageNo", "200").getRedirectedUrl()).isEqualTo(PATIENT_ADDRESS);

        InOrder order = inOrder(sessionBeans, patientLinks);
        order.verify(sessionBeans).resolve(any(), any());
        order.verify(patientLinks).detachDemographicFromMessages(any(), eq(List.of(100, 200)), eq(42));
    }

    @Test
    void shouldLeadToTheMessagesOfThePatient_whenNothingIsTickedToUnlink() throws Exception {
        when(access.canReadChart(any(), eq("42"))).thenReturn(true);

        assertThat(send("POST", "/messenger/UnlinkDemographicMessages", "demographic_no", "42").getRedirectedUrl())
                .isEqualTo(PATIENT_ADDRESS);

        verifyNoInteractions(patientLinks);
    }

    @Test
    void shouldUseTheStatusValuesOfTheMailbox_forTheButtons() {
        assertThat(List.of(MessageList.STATUS_DELETED, MessageList.STATUS_READ, MessageList.STATUS_NEW))
                .containsExactly("del", "read", "new");
    }
}
