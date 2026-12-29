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
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ViewDao;
import io.github.carlos_emr.carlos.commn.model.View;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link ProviderViewController}.
 *
 * @since 2026-12-04
 */
@DisplayName("ProviderViewController unit tests")
@Tag("unit")
@Tag("provider")
@Tag("security")
class ProviderViewControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";
    private static final String ROLE = "doctor";

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private ViewDao viewDao;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<CurrentRequest> servletActionContext;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/saveWorkView");
        response = new MockHttpServletResponse();
        request.getSession(true).setAttribute("userrole", ROLE);
        request.getSession(false).setAttribute("user", PROVIDER);

        loggedInInfo = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(false), loggedInInfo);

        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        viewDao = createAndRegisterMock(ViewDao.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)).thenReturn(true);

        servletActionContext = mockStatic(CurrentRequest.class);
        servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContext != null) {
            servletActionContext.close();
        }
    }

    @Test
    void shouldThrowSecurityException_whenPreferenceWritePrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)).thenReturn(false);

        ProviderViewController executeAction = newController(ProviderViewController.class);
        assertThatThrownBy(executeAction::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        ProviderViewController saveAction = newController(ProviderViewController.class);
        assertThatThrownBy(saveAction::save)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(viewDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldReturnMethodNotAllowed_whenRequestIsNotPost(String method) throws Exception {
        request.setMethod(method);
        request.addParameter("view_name", View.TICKLER_VIEW);
        request.addParameter("ticklerview", "A");

        String result = newController(ProviderViewController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");

        response = new MockHttpServletResponse();
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(ProviderViewController.class).save()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(viewDao);
    }

    @Test
    void shouldReturnBadRequest_whenViewNameIsMissingOrNotAllowlisted() throws Exception {
        String missingResult = newController(ProviderViewController.class).execute();
        assertThat(missingResult).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        response = new MockHttpServletResponse();
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
        request.addParameter("view_name", "arbitrary_view");

        String unknownResult = newController(ProviderViewController.class).execute();
        assertThat(unknownResult).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(viewDao);
    }

    @Test
    void shouldReturnBadRequest_whenSessionLacksRoleOrProviderOrSessionMissing() throws Exception {
        request.addParameter("view_name", View.TICKLER_VIEW);

        // Missing role
        request.getSession(false).setAttribute("userrole", " ");
        assertThat(newController(ProviderViewController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        // Null role
        response = new MockHttpServletResponse();
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
        request.getSession(false).removeAttribute("userrole");
        assertThat(newController(ProviderViewController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        // Blank provider
        response = new MockHttpServletResponse();
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
        request.getSession(false).setAttribute("userrole", ROLE);
        request.getSession(false).setAttribute("user", "");
        assertThat(newController(ProviderViewController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        // Null provider
        response = new MockHttpServletResponse();
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
        request.getSession(false).removeAttribute("user");
        assertThat(newController(ProviderViewController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        // Null session on direct save() call fails authorization check
        MockHttpServletRequest statelessRequest = new MockHttpServletRequest("POST", "/saveWorkView");
        statelessRequest.addParameter("view_name", View.TICKLER_VIEW);
        response = new MockHttpServletResponse();
        servletActionContext.when(CurrentRequest::getRequest).thenReturn(statelessRequest);
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
        ProviderViewController statelessAction = newController(ProviderViewController.class);
        assertThatThrownBy(statelessAction::save)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");

        when(securityInfoManager.hasPrivilege(null, "_pref", "w", null)).thenReturn(true);
        assertThat(newController(ProviderViewController.class).save()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        verifyNoInteractions(viewDao);
    }

    @Test
    void shouldPersistOnlyAllowlistedKeysAndReturnNone_whenValidTicklerViewPosted() throws Exception {
        View existing = new View();
        existing.setId(42);
        existing.setView_name(View.TICKLER_VIEW);
        existing.setRole(ROLE);
        existing.setProviderNo(PROVIDER);
        existing.setName("ticklerview");
        existing.setValue("A");

        Map<String, View> existingMap = new HashMap<>();
        existingMap.put("ticklerview", existing);
        when(viewDao.getView(View.TICKLER_VIEW, ROLE, PROVIDER)).thenReturn(existingMap);

        request.addParameter("method", "save");
        request.addParameter("view_name", View.TICKLER_VIEW);
        request.addParameter("userrole", "spoofed_role");
        request.addParameter("providerno", "000001");
        request.addParameter("CSRF-TOKEN", "token123");
        request.addParameter("extraArbitraryKey", "<script>alert(1)</script>");
        request.addParameter("ticklerview", "C");
        request.addParameter("providerview", "999998");
        request.addParameter("assignedTo", "all");

        String result = newController(ProviderViewController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);

        ArgumentCaptor<View> savedCaptor = ArgumentCaptor.forClass(View.class);
        verify(viewDao, times(3)).saveView(savedCaptor.capture());
        assertThat(savedCaptor.getAllValues())
                .allSatisfy(v -> {
                    assertThat(v.getProviderNo()).isEqualTo(PROVIDER);
                    assertThat(v.getRole()).isEqualTo(ROLE);
                    assertThat(v.getView_name()).isEqualTo(View.TICKLER_VIEW);
                })
                .extracting(View::getName, View::getValue)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("ticklerview", "C"),
                        org.assertj.core.groups.Tuple.tuple("providerview", "999998"),
                        org.assertj.core.groups.Tuple.tuple("assignedTo", "all")
                );
        assertThat(existing.getValue()).isEqualTo("C");
    }

    @Test
    void shouldHandleNullDaoMapAndNullParameterValues_whenSavingPartialView() throws Exception {
        when(viewDao.getView(View.TICKLER_VIEW, ROLE, PROVIDER)).thenReturn(null);

        MockHttpServletRequest customRequest = mock(MockHttpServletRequest.class);
        when(customRequest.getMethod()).thenReturn("POST");
        when(customRequest.getParameter("view_name")).thenReturn(View.TICKLER_VIEW);
        when(customRequest.getSession(false)).thenReturn(request.getSession(false));
        Map<String, String[]> params = new HashMap<>();
        params.put("mrpview", new String[]{"999998"});
        params.put("ticklerview", new String[]{});
        params.put("providerview", new String[]{null});
        params.put("assignedTo", null);
        when(customRequest.getParameterMap()).thenReturn(params);

        servletActionContext.when(CurrentRequest::getRequest).thenReturn(customRequest);

        String result = newController(ProviderViewController.class).save();

        assertThat(result).isEqualTo(PageSupport.NONE);
        ArgumentCaptor<View> captor = ArgumentCaptor.forClass(View.class);
        verify(viewDao, times(1)).saveView(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("mrpview");
        assertThat(captor.getValue().getValue()).isEqualTo("999998");
    }

    @Test
    void shouldSkipAllKeys_whenParameterMapIsNull() throws Exception {
        when(viewDao.getView(View.TICKLER_VIEW, ROLE, PROVIDER)).thenReturn(new HashMap<>());

        MockHttpServletRequest customRequest = mock(MockHttpServletRequest.class);
        when(customRequest.getMethod()).thenReturn("POST");
        when(customRequest.getParameter("view_name")).thenReturn(View.TICKLER_VIEW);
        when(customRequest.getSession(false)).thenReturn(request.getSession(false));
        when(customRequest.getParameterMap()).thenReturn(null);

        servletActionContext.when(CurrentRequest::getRequest).thenReturn(customRequest);

        assertThat(newController(ProviderViewController.class).save()).isEqualTo(PageSupport.NONE);
        verify(viewDao, times(0)).saveView(any());
    }
}
