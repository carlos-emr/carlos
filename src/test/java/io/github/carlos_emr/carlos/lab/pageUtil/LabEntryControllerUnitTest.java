/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.lab.ca.all.web.ManualLabSubmissionReceipt.Outcome;
import io.github.carlos_emr.carlos.lab.ca.all.web.ManualLabSubmissionReceipt;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** The redirected view displays only its own recorded outcome after checking lab privileges. */
@Tag("unit")
@Tag("lab")
class LabEntryControllerUnitTest extends CarlosUnitTestBase {
    private static final String FORM = "oscarMDS/CreateLab";
    private final LabEntryController action = new LabEntryController();
    private MockHttpServletRequest request;
    private SecurityInfoManager security;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/carlos/oscarMDS/ViewCreateLab");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), mock(LoggedInInfo.class));
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(true);
    }

    private String show(PageMessages messages) {
        return action.show(request.getParameter("submission"), request, messages);
    }

    @ParameterizedTest
    @ValueSource(strings = {"show", "showTest"})
    void shouldNeedTheRightToWriteLabs_forEachPageOfTheForm(String handler) {
        DeclaredRights.assertNeeds(action, handler, SecurityInfoManager.WRITE, "_lab");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "3", "999999999"})
    void shouldShowRowsForAnotherTest_whenTheirNumberIsReadable(String id) {
        assertThat(action.showTest(id)).isEqualTo("oscarMDS/CreateLabTest");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "1);alert(1);//", "-5", "1234567890"})
    void shouldRefuseRowsForAnotherTest_whenTheirNumberIsNotReadable(String id) {
        assertThatThrownBy(() -> action.showTest(id)).isInstanceOfSatisfying(ResponseStatusException.class,
                refusal -> assertThat(refusal.getStatusCode().value()).isEqualTo(400));
    }

    @ParameterizedTest
    @EnumSource(Outcome.class)
    void shouldDisplayRecordedOutcomeOnce_whenFollowingSubmissionRedirect(Outcome outcome) {
        request.setParameter("submission", ManualLabSubmissionReceipt.save(request.getSession(), outcome));
        PageMessages messages = PageRequests.messageKeys();
        assertThat(show(messages)).isEqualTo(FORM);
        if (outcome == Outcome.STORED) {
            assertThat(messages.notes()).containsExactly("oscarMDS.createLab.submitSuccess");
            assertThat(messages.errors()).isEmpty();
        } else if (outcome == Outcome.ALREADY_RECORDED) {
            assertThat(messages.errors()).containsExactly("oscarMDS.createLab.submitDuplicate");
            assertThat(messages.notes()).isEmpty();
        } else {
            assertThat(messages.errors()).containsExactly("oscarMDS.createLab.submitUnknown");
            assertThat(messages.notes()).isEmpty();
        }
        PageMessages reloadedMessages = PageRequests.messageKeys();
        assertThat(show(reloadedMessages)).isEqualTo(FORM);
        assertThat(reloadedMessages.notes()).isEmpty();
        assertThat(reloadedMessages.errors()).isEmpty();
    }

    @Test
    void shouldNotInventSuccess_whenReceiptIsUnknown() {
        request.setParameter("submission", "STORED");
        PageMessages messages = PageRequests.messageKeys();
        assertThat(show(messages)).isEqualTo(FORM);
        assertThat(messages.notes()).isEmpty();
        assertThat(messages.errors()).isEmpty();
    }

    @Test
    void shouldKeepReceiptUndisclosed_whenLabPrivilegeIsDenied() {
        String id = ManualLabSubmissionReceipt.save(request.getSession(), Outcome.STORED);
        request.setParameter("submission", id);
        when(security.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(false);
        assertThatThrownBy(() -> PageRequests.answer(action, "show", security, request, new MockHttpServletResponse())).isInstanceOf(SecurityException.class);
        assertThat(ManualLabSubmissionReceipt.consume(request.getSession(), id)).isEqualTo(Outcome.STORED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"HEAD", "POST"})
    void shouldKeepNoticeForGet_whenOtherMethodVisitsView(String method) {
        request.setMethod(method);
        String id = ManualLabSubmissionReceipt.save(request.getSession(), Outcome.STORED);
        request.setParameter("submission", id);
        PageMessages messages = PageRequests.messageKeys();
        assertThat(show(messages)).isEqualTo(FORM);
        assertThat(messages.notes()).isEmpty();
        assertThat(ManualLabSubmissionReceipt.consume(request.getSession(), id)).isEqualTo(Outcome.STORED);
    }
}
