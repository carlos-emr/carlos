/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.gate;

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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** The redirected view displays only its own recorded outcome after checking lab privileges. */
@Tag("unit")
@Tag("lab")
class ViewCreateLabControllerUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private SecurityInfoManager security;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/carlos/oscarMDS/ViewCreateLab");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), mock(LoggedInInfo.class));
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
    }

    @ParameterizedTest
    @EnumSource(Outcome.class)
    void shouldDisplayRecordedOutcomeOnce_whenFollowingSubmissionRedirect(Outcome outcome) throws Exception {
        request.setParameter("submission", ManualLabSubmissionReceipt.save(request.getSession(), outcome));
        ViewCreateLabController action = newController(ViewCreateLabController.class);
        PageMessages messages = PageRequests.messageKeys();
        assertThat(action.execute(request, messages)).isEqualTo("success");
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
        ViewCreateLabController reloaded = newController(ViewCreateLabController.class);
        PageMessages reloadedMessages = PageRequests.messageKeys();
        assertThat(reloaded.execute(request, reloadedMessages)).isEqualTo("success");
        assertThat(reloadedMessages.notes()).isEmpty();
        assertThat(reloadedMessages.errors()).isEmpty();
    }

    @Test
    void shouldNotInventSuccess_whenReceiptIsUnknown() throws Exception {
        request.setParameter("submission", "STORED");
        ViewCreateLabController action = newController(ViewCreateLabController.class);
        PageMessages messages = PageRequests.messageKeys();
        assertThat(action.execute(request, messages)).isEqualTo("success");
        assertThat(messages.notes()).isEmpty();
        assertThat(messages.errors()).isEmpty();
    }

    @Test
    void shouldKeepReceiptUndisclosed_whenLabPrivilegeIsDenied() {
        String id = ManualLabSubmissionReceipt.save(request.getSession(), Outcome.STORED);
        request.setParameter("submission", id);
        when(security.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(false);
        ViewCreateLabController action = newController(ViewCreateLabController.class);
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class);
        assertThat(ManualLabSubmissionReceipt.consume(request.getSession(), id)).isEqualTo(Outcome.STORED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"HEAD", "POST"})
    void shouldKeepNoticeForGet_whenOtherMethodVisitsView(String method) throws Exception {
        request.setMethod(method);
        String id = ManualLabSubmissionReceipt.save(request.getSession(), Outcome.STORED);
        request.setParameter("submission", id);
        ViewCreateLabController action = newController(ViewCreateLabController.class);
        PageMessages messages = PageRequests.messageKeys();
        assertThat(action.execute(request, messages)).isEqualTo("success");
        assertThat(messages.notes()).isEmpty();
        assertThat(ManualLabSubmissionReceipt.consume(request.getSession(), id)).isEqualTo(Outcome.STORED);
    }
}
