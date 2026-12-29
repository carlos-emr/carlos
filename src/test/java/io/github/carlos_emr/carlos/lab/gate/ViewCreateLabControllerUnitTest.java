/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.lab.ca.all.web.ManualLabSubmissionReceipt.Outcome;
import io.github.carlos_emr.carlos.lab.ca.all.web.ManualLabSubmissionReceipt;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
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
    private MockedStatic<CurrentRequest> context;
    private SecurityInfoManager security;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/carlos/oscarMDS/ViewCreateLab");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), mock(LoggedInInfo.class));
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
        context = mockStatic(CurrentRequest.class);
        context.when(CurrentRequest::getRequest).thenReturn(request);
    }

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
    }

    @ParameterizedTest
    @EnumSource(Outcome.class)
    void shouldDisplayRecordedOutcomeOnce_whenFollowingSubmissionRedirect(Outcome outcome) throws Exception {
        request.setParameter("submission", ManualLabSubmissionReceipt.save(request.getSession(), outcome));
        ViewCreateLabController action = view();
        assertThat(action.execute()).isEqualTo("success");
        if (outcome == Outcome.STORED) {
            assertThat(action.getActionMessages()).containsExactly("oscarMDS.createLab.submitSuccess");
            assertThat(action.getActionErrors()).isEmpty();
        } else if (outcome == Outcome.ALREADY_RECORDED) {
            assertThat(action.getActionErrors()).containsExactly("oscarMDS.createLab.submitDuplicate");
            assertThat(action.getActionMessages()).isEmpty();
        } else {
            assertThat(action.getActionErrors()).containsExactly("oscarMDS.createLab.submitUnknown");
            assertThat(action.getActionMessages()).isEmpty();
        }
        ViewCreateLabController reloaded = view();
        assertThat(reloaded.execute()).isEqualTo("success");
        assertThat(reloaded.getActionMessages()).isEmpty();
        assertThat(reloaded.getActionErrors()).isEmpty();
    }

    @Test
    void shouldNotInventSuccess_whenReceiptIsUnknown() throws Exception {
        request.setParameter("submission", "STORED");
        ViewCreateLabController action = view();
        assertThat(action.execute()).isEqualTo("success");
        assertThat(action.getActionMessages()).isEmpty();
        assertThat(action.getActionErrors()).isEmpty();
    }

    @Test
    void shouldKeepReceiptUndisclosed_whenLabPrivilegeIsDenied() {
        String id = ManualLabSubmissionReceipt.save(request.getSession(), Outcome.STORED);
        request.setParameter("submission", id);
        when(security.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(false);
        ViewCreateLabController action = view();
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        assertThat(ManualLabSubmissionReceipt.consume(request.getSession(), id)).isEqualTo(Outcome.STORED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"HEAD", "POST"})
    void shouldKeepNoticeForGet_whenOtherMethodVisitsView(String method) throws Exception {
        request.setMethod(method);
        String id = ManualLabSubmissionReceipt.save(request.getSession(), Outcome.STORED);
        request.setParameter("submission", id);
        ViewCreateLabController action = view();
        assertThat(action.execute()).isEqualTo("success");
        assertThat(action.getActionMessages()).isEmpty();
        assertThat(ManualLabSubmissionReceipt.consume(request.getSession(), id)).isEqualTo(Outcome.STORED);
    }

    private ViewCreateLabController view() {
        ViewCreateLabController action = spy(newController(ViewCreateLabController.class));
        doAnswer(invocation -> invocation.getArgument(0)).when(action).getText(anyString());
        return action;
    }
}
