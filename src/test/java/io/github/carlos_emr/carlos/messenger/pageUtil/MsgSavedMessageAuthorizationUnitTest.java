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

import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * A messaging module privilege must not expose another provider's saved message through
 * its detail page or a reconstructed reply/forward, or mutate its patient links/read state.
 * Exercises the real sender/recipient lookup while mocking the persistence boundary.
 *
 * @since 2026-10-24
 */
@Tag("unit")
@Tag("security")
@Tag("messenger")
class MsgSavedMessageAuthorizationUnitTest extends CarlosUnitTestBase {
    private SecurityInfoManager security;
    private io.github.carlos_emr.carlos.commn.dao.MsgDemoMapDao mappings;
    private MessageTbl message;
    private MessageListDao recipients;
    private MessagingManager messaging;
    private MessengerDemographicManager demographics;
    private LoggedInInfo login;
    private MockHttpServletRequest request;
    private final Model model = new ExtendedModelMap();
    /** The patient whose chart the request names. */
    private String chartPatient;

    @BeforeEach
    void prepare() {
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("101");
        when(createAndRegisterMock(io.github.carlos_emr.carlos.managers.ProviderManager2.class)
                .getProvider(login, "101")).thenReturn(new io.github.carlos_emr.carlos.commn.model.Provider("101"));
        security = createAndRegisterMock(SecurityInfoManager.class);
        mappings = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.MsgDemoMapDao.class);
        when(security.hasPrivilege(eq(login), eq("_msg"), eq("r"), isNull())).thenReturn(true);
        var messages = createAndRegisterMock(MessageTblDao.class);
        recipients = createAndRegisterMock(MessageListDao.class);
        createAndRegisterMock(OscarCommLocationsDao.class);
        messaging = createAndRegisterMock(MessagingManager.class);
        demographics = createAndRegisterMock(MessengerDemographicManager.class);
        var groups = createAndRegisterMock(io.github.carlos_emr.carlos.managers.MessengerGroupManager.class);
        when(groups.getAllGroupsWithMembers(eq(login))).thenReturn(java.util.Map.of());

        message = new MessageTbl();
        message.setId(100);
        message.setSentByNo("202");
        message.setSentBy("FAKE other sender");
        message.setSubject("FAKE confidential subject");
        message.setMessage("FAKE confidential body");
        message.setDate(new Date());
        message.setTime(new Date());
        when(messages.find(100)).thenReturn(message);

        request = new MockHttpServletRequest();
    }

    @ParameterizedTest
    @ValueSource(strings = {"view", "link", "reply", "replyAll", "forward", "delete"})
    void shouldRefuseSavedMessage_whenProviderIsNeitherSenderNorRecipient(String operation) {
        assertNotFound(() -> execute(operation));

        assertThat(model.asMap()).as("no text, no patient and no key to the saved attachments").isEmpty();
        verifyNoInteractions(messaging, demographics);
    }

    @ParameterizedTest
    @CsvSource({"view,sender", "view,recipient", "reply,sender", "reply,recipient",
            "replyAll,sender", "replyAll,recipient", "forward,sender", "forward,recipient"})
    void shouldRenderSavedMessage_whenProviderIsLocalSenderOrRecipient(String operation, String role) {
        if ("sender".equals(role)) {
            message.setSentByNo("101");
        } else {
            when(recipients.findByProviderNoAndMessageNo("101", 100L))
                    .thenReturn(List.of(new MessageList()));
        }
        when(messaging.getInboxMessage(login, 100)).thenReturn(MsgDisplayMessage.of(message));

        assertThat(execute(operation)).isEqualTo(pageOf(operation));

        if ("view".equals(operation)) {
            MessageViewModel vm = (MessageViewModel) model.getAttribute("page");
            assertThat(vm).isNotNull();
            assertThat(vm.body()).contains("FAKE confidential body");
            assertThat(model.getAttribute(MsgAttachmentStaging.KEY_ATTRIBUTE)).isNull();
        } else {
            MessageComposeViewModel vm = (MessageComposeViewModel) model.getAttribute("page");
            assertThat(vm).isNotNull();
            assertThat(vm.body()).contains("FAKE confidential body");
            // Only a window that writes a message gets a key to the attachments that were saved with this one.
            assertThat(MsgAttachmentStaging.isKey(vm.attachmentKey())).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"view", "viewFromChart", "reply", "replyAll", "forward"})
    void shouldRenderSelectedPatientOnly_whenSharedMessageIsLinkedToAccessibleChart(String operation) {
        allowSharedChart();
        chartPatient = "42";
        var selected = mock(io.github.carlos_emr.carlos.commn.model.Demographic.class);
        when(selected.getFormattedName()).thenReturn("FAKE selected patient");
        when(createAndRegisterMock(io.github.carlos_emr.carlos.managers.DemographicManager.class)
                .getDemographic(login, 42)).thenReturn(selected);

        assertThat(execute(operation)).isEqualTo(pageOf(operation));

        verifyNoInteractions(demographics);
        if (operation.startsWith("view")) {
            MessageViewModel vm = (MessageViewModel) model.getAttribute("page");
            assertThat(vm).isNotNull();
            assertThat(vm.chartPatientNo()).isEqualTo("42");
            assertThat(vm.demographicNo()).isEqualTo("42");
            assertThat(vm.fromEncounter()).isTrue();
            assertThat(vm.attachedDemographics())
                    .extracting(MessageViewModel.LinkedPatient::demographicNo, MessageViewModel.LinkedPatient::name)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("42", "FAKE selected patient"));
            verifyNoInteractions(messaging);
        } else {
            MessageComposeViewModel vm = (MessageComposeViewModel) model.getAttribute("page");
            assertThat(vm).isNotNull();
            assertThat(vm.demographicNo()).isEqualTo("42");
            assertThat(vm.body()).contains("FAKE confidential body");
        }
    }

    @ParameterizedTest
    @CsvSource({"view,unlinked", "reply,unlinked", "forward,record", "view,record",
            "replyAll,demographic", "view,demographic", "forward,messaging", "viewFromChart,messaging"})
    void shouldRefuseSharedMessage_whenPatientContextDoesNotAuthorizeIt(String operation, String denial) {
        allowSharedChart();
        chartPatient = "42";
        switch (denial) {
            case "unlinked" -> when(mappings.findByMessageId(100)).thenReturn(List.of());
            case "record" -> when(security.isAllowedAccessToPatientRecord(login, 42)).thenReturn(false);
            case "demographic" -> when(security.hasPrivilege(login, "_demographic", "r", "42")).thenReturn(false);
            case "messaging" -> when(security.hasPrivilege(login, "_msg", "r", "42")).thenReturn(false);
            default -> throw new AssertionError(denial);
        }

        assertNotFound(() -> execute(operation));

        verifyNoInteractions(messaging, demographics);
    }

    @ParameterizedTest
    @ValueSource(strings = {"link", "delete"})
    void shouldRefuseMutation_whenOnlySharedChartReadIsAuthorized(String operation) {
        allowSharedChart();
        chartPatient = "42";

        assertNotFound(() -> execute(operation));

        verifyNoInteractions(messaging, demographics);
    }

    /** Every handler that answers with the mailbox draws the messages of this patient when the request names one. */
    @ParameterizedTest
    @ValueSource(strings = {"mailbox", "archive", "markRead", "markUnread", "restore", "delete", "patientList", "unlink"})
    void shouldChangeNothing_whenThePageWouldShowAnUnreadableChart(String operation) {
        allowSharedChart();
        when(security.isAllowedAccessToPatientRecord(login, 42)).thenReturn(false);
        message.setSentByNo("101");
        request.addParameter("boxType", "3");
        request.addParameter("demographic_no", "42");

        assertNotFound(() -> executeList(operation));

        verifyNoInteractions(messaging, demographics);
    }

    /** The page takes the first of two values, so the check has to take the same one. */
    @Test
    void shouldCheckThePatientWhoIsShown_whenAFieldIsSentTwice() {
        allowSharedChart();
        request.setParameter("boxType", "3", "0");
        request.setParameter("demographic_no", "43", "42");

        assertNotFound(() -> executeList("mailbox"));
    }

    @Test
    void shouldUnlinkNothing_whenAnyMessageIsUnowned() {
        allowSharedChart();
        message.setSentByNo("101");

        assertNotFound(() -> newController(MessageListController.class)
                .unlinkFromPatient("42", List.of(100, 999), request, login));

        verifyNoInteractions(messaging, demographics);
    }

    @Test
    void shouldUnlinkOwnedMessages_whenTheChartIsAccessible() {
        allowSharedChart();
        message.setSentByNo("101");

        assertThat(newController(MessageListController.class).unlinkFromPatient("42", List.of(100), request, login))
                .isEqualTo("redirect:/messenger/DisplayDemographicMessages?demographic_no=42");

        verify(demographics).detachDemographicFromMessages(login, List.of(100), 42);
    }

    private void allowSharedChart() {
        var link = new io.github.carlos_emr.carlos.commn.model.MsgDemoMap();
        link.setMessageID(100);
        link.setDemographic_no(42);
        when(mappings.findByMessageId(100)).thenReturn(List.of(link));
        when(security.hasPrivilege(login, "_msg", "r", "42")).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 42)).thenReturn(true);
    }

    private String execute(String operation) {
        var controller = newController(MessageController.class);
        var answer = new MessageAnswerForm(100, chartPatient, null, null);
        return switch (operation) {
            case "view" -> controller.show(new MessageViewForm(100, null, null, chartPatient, null), request, login, model);
            case "viewFromChart" -> controller.show(new MessageViewForm(100, "encounter", chartPatient, null, null), request, login, model);
            case "link" -> controller.linkToPatient(100, 42, login);
            case "reply" -> controller.replyToSender(answer, request, login, model);
            case "replyAll" -> controller.replyToAll(answer, request, login, model);
            case "forward" -> controller.forward(answer, request, login, model);
            default -> executeList(operation);
        };
    }

    private String executeList(String operation) {
        var controller = newController(MessageListController.class);
        return switch (operation) {
            case "mailbox" -> controller.showMailbox(request, login, model);
            case "archive" -> controller.archive(List.of(100L), request, login);
            case "markRead" -> controller.markRead(List.of(100L), request, login);
            case "markUnread" -> controller.markUnread(List.of(100L), request, login);
            case "restore" -> controller.restore(List.of(100L), request, login);
            case "delete" -> controller.archiveOpened(100, request, login);
            case "patientList" -> controller.showForPatient("42", request, login, model);
            case "unlink" -> controller.unlinkFromPatient("42", List.of(100), request, login);
            default -> throw new AssertionError(operation);
        };
    }

    private static String pageOf(String operation) {
        return operation.startsWith("view") ? "messenger/ViewMessage" : "messenger/CreateMessage";
    }

    private static void assertNotFound(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,
                refusal -> assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
