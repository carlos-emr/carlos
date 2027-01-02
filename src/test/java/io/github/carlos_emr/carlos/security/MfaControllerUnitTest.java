/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Who may reset the second factor of a login, what becomes of the sessions, and what the page is told. */
@DisplayName("MfaController")
@Tag("unit")
@Tag("security")
class MfaControllerUnitTest extends CarlosUnitTestBase {

    private static final String ADDRESS = "/securityRecord/mfaReset";

    private final SecurityManager logins = mock(SecurityManager.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AccountAccessRevocationService revocations = mock(AccountAccessRevocationService.class);
    private final UserAdminTargetValidator targets = mock(UserAdminTargetValidator.class);
    private final Security login = new Security();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", ADDRESS);
    private MfaController controller;
    private IntegrationPages pages;

    @BeforeEach
    void setUp() {
        login.setProviderNo("200");
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        when(logins.find(any(), eq(42))).thenReturn(login);
        when(targets.changeStaffLogin(any(), any())).thenAnswer(call -> call.<Supplier<?>>getArgument(1).get());
        when(targets.mayAdministerProvider(any(), eq("200"))).thenReturn(true);
        when(revocations.resetMfaAndRevoke(any(), any(), any())).thenReturn(true);
        controller = new MfaController(logins, revocations, targets);
        pages = IntegrationPages.around(controller, rights);
        request.setParameter("securityId", "42");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
    }

    @Test
    void shouldSendWhatTheHandlerReads_fromThePageOfTheLogin() throws Exception {
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/securityupdatesecurity.jsp")))
                .contains("/js/admin/securityUpdateSecurity.js", "data-on-click=\"admin.securityUpdateSecurity.resetMfa\"");
        assertThat(Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/admin/web/SecurityEditFormViewModelAssembler.java")))
                .contains("\"/securityRecord/mfaReset\"");
        assertThat(Files.readString(Path.of("src/main/webapp/js/admin/securityUpdateSecurity.js")))
                .contains("settings.mfaResetUrl", "const params = 'securityId=' + ");
    }

    @Test
    void shouldNeedWriteAccess_toTheAdministrationOfUsers() {
        DeclaredRights.assertNeeds(controller, "reset", SecurityInfoManager.WRITE, "_admin", "_admin.userAdmin");
    }

    @Test
    void shouldResetNothing_withoutTheRight() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(false);

        pages.send(ADDRESS, request);

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_admin)");
        verifyNoInteractions(logins, targets, revocations);
    }

    @ParameterizedTest
    @CsvSource({"GET, /securityRecord/mfaReset, 405", "HEAD, /securityRecord/mfaReset, 405", "POST, /securityRecord/mfa, 404"})
    void shouldResetNothing_forAnyOtherRequest(String verb, String address, int status) throws Exception {
        request.setMethod(verb);
        request.setParameter("method", "resetMfa");

        assertThat(pages.send(address, request).getStatus()).isEqualTo(status);

        verifyNoInteractions(logins, targets, revocations);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc"})
    void shouldAnswerBadRequest_withoutAReadableLogin(String securityId) throws Exception {
        assertThat(pages.post(ADDRESS, "securityId", securityId).getStatus()).isEqualTo(400);

        verifyNoInteractions(logins, targets, revocations);
    }

    @Test
    void shouldResetAndKeepOwnSession_forAnotherLogin() throws Exception {
        assertThat(pages.send(ADDRESS, request).getStatus()).isEqualTo(200);

        assertThat(pages.response().getContentAsString()).isEmpty();
        verify(revocations).resetMfaAndRevoke(any(LoggedInInfo.class), same(login), same(request.getSession()));
        verify(revocations, never()).revokeLogin(any(), any(), any(), any(), any());
    }

    @Test
    void shouldEndOwnSessionToo_forOwnLogin() throws Exception {
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);

        assertThat(pages.send(ADDRESS, request).getStatus()).isEqualTo(200);

        verify(revocations).resetMfaAndRevoke(any(LoggedInInfo.class), same(login), isNull());
    }

    @Test
    void shouldAnswerConflict_whenTheLoginWasChangedInTheMeantime() throws Exception {
        when(revocations.resetMfaAndRevoke(any(), any(), any())).thenReturn(false);

        assertThat(pages.send(ADDRESS, request).getStatus()).isEqualTo(409);
    }

    @Test
    void shouldAnswerNotFound_whenTheLoginIsGone() throws Exception {
        when(logins.find(any(), eq(42))).thenReturn(null);

        assertThat(pages.send(ADDRESS, request).getStatus()).isEqualTo(404);

        verifyNoInteractions(revocations);
        verify(targets, never()).mayAdministerProvider(any(), any());
    }

    @Test
    void shouldRefuse_forALoginTheAdministratorDoesNotManage() throws Exception {
        when(targets.mayAdministerProvider(any(), eq("200"))).thenReturn(false);

        pages.send(ADDRESS, request);

        assertThat(pages.refusal()).isEqualTo(UserAdminTargetValidator.OUT_OF_SCOPE);
        verifyNoInteractions(revocations);
    }

    @Test
    void shouldReportTheFailure_whenNothingCouldBeStored() throws Exception {
        when(revocations.resetMfaAndRevoke(any(), any(), any())).thenThrow(new IllegalStateException("grant deletion failed"));

        assertThat(pages.send(ADDRESS, request).getStatus()).isEqualTo(500);
    }
}
