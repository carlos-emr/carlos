/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.GroupAccessRestrictionService;
import io.github.carlos_emr.carlos.admin.service.GroupAccessRestrictionService.GroupAccess;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@DisplayName("Access Control of the schedules")
class GroupAccessControllerUnitTest extends CarlosUnitTestBase {

    private static final GroupAccess ACCESS = new GroupAccess(List.of("FAKE North"), List.of(), Set.of("101"));

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final GroupAccessRestrictionService restrictions = mock(GroupAccessRestrictionService.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        servlet = PageServletFixture.with(rights, GroupAccessController.class, () -> new GroupAccessController(restrictions));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private static LoggedInInfo administrator() {
        return argThat(user -> "999998".equals(user.getLoggedInProviderNo()));
    }

    private MockHttpServletRequest save(String chosen, String... providers) {
        MockHttpServletRequest request = servlet.signedIn("POST", "/admin/GroupNoAclSave");
        if (chosen != null) {
            request.setParameter("chosen_group", chosen);
        }
        if (providers.length > 0) {
            request.setParameter("data", providers);
        }
        return request;
    }

    @Test
    void shouldShowTheRestrictions_ofTheChosenGroup() throws Exception {
        when(restrictions.load("FAKE North")).thenReturn(ACCESS);
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/GroupNoAcl");
        request.setParameter("chosen_group", "FAKE North");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/groupnoacl.jsp");

        assertThat(request.getAttribute("chosenGroup")).isEqualTo("FAKE North");
        assertThat(request.getAttribute("access")).isSameAs(ACCESS);
    }

    @Test
    void shouldShowThePageWithoutTicks_beforeAGroupIsChosen() throws Exception {
        when(restrictions.load("")).thenReturn(ACCESS);

        assertThat(servlet.send(servlet.signedIn("GET", "/admin/GroupNoAcl")).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/admin/groupnoacl.jsp");
    }

    @Test
    void shouldStoreTheTickedProviders_inTheNameOfTheSignedInOne() throws Exception {
        MockHttpServletResponse response = servlet.send(save("FAKE North & South", "101", "102"));

        verify(restrictions).replace(eq("FAKE North & South"), eq(List.of("101", "102")), administrator());
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/admin/GroupNoAcl?chosen_group=FAKE+North+%26+South");
    }

    @Test
    void shouldLiftEveryRestriction_whenNoProviderIsTicked() throws Exception {
        assertThat(servlet.send(save("101")).getStatus()).isEqualTo(302);

        verify(restrictions).replace(eq("101"), eq(List.of()), administrator());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldStoreNothing_withoutAGroup(String chosen) throws Exception {
        assertThat(servlet.send(save(chosen, "101")).getStatus()).isEqualTo(400);

        verifyNoInteractions(restrictions);
    }

    @ParameterizedTest
    @CsvSource({"GET, /admin/GroupNoAcl, 400", "POST, /admin/GroupNoAcl, 405", "GET, /admin/GroupNoAclSave, 405",
            "HEAD, /admin/GroupNoAclSave, 405"})
    void shouldStoreNothing_whenTheRequestIsNotThePostOfTheForm(String method, String address, int status) throws Exception {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setParameter("method", "save");
        request.setParameter("chosen_group", "FAKE North");
        request.setParameter("data", "101");

        assertThat(servlet.send(request).getStatus()).isEqualTo(status);

        verifyNoInteractions(restrictions);
    }

    @ParameterizedTest
    @CsvSource({"GET, /admin/GroupNoAcl", "POST, /admin/GroupNoAclSave"})
    void shouldAskForTheRightToWrite_onEveryAddress(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(false);
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setParameter("chosen_group", "FAKE North");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);

        verifyNoMoreInteractions(restrictions);
    }

    @Test
    void shouldShowErrorPage_whenReplacingRestrictionsFails() throws Exception {
        org.mockito.Mockito.doThrow(new IllegalStateException("FAKE database failure"))
                .when(restrictions).replace(eq("FAKE North"), eq(List.of("101", "102")), administrator());

        MockHttpServletResponse response = servlet.send(save("FAKE North", "101", "102"));

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
    }
}
