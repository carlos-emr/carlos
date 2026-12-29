/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.providers.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Tests for {@link ProEditColourController}: a save sent by GET or HEAD is refused before anything is written, a bare GET
 * renders the picker instead of clearing the stored colour, and a posted colour must be a hex colour (#7110).
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("security")
@DisplayName("ProEditColourController method gate and value check")
class ProEditColourControllerUnitTest {

    private static final String PROVIDER_NO = "999998";

    /** The outcome of one run: the action's result, the response, and the property DAO the updater used. */
    private record Run(String result, MockHttpServletRequest request, MockHttpServletResponse response,
                       PropertyDao properties, SecurityInfoManager security) {
    }

    private static Run run(String method, String value, boolean asParameter) throws Exception {
        return run(method, value, asParameter, true, true);
    }

    private static Run run(String method, String value, boolean asParameter, boolean loggedIn) throws Exception {
        return run(method, value, asParameter, loggedIn, true);
    }

    private static Run run(String method, String value, boolean asParameter, boolean loggedIn,
                           boolean hasPrefWrite) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod(method);
        if (asParameter && value != null) {
            request.setParameter("colour", value);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        PropertyDao properties = mock(PropertyDao.class);
        when(properties.findByNameAndProvider(any(String.class), eq(PROVIDER_NO))).thenReturn(List.of());

        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class);
             MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
             MockedStatic<LoggedInInfo> login = mockStatic(LoggedInInfo.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            spring.when(() -> SpringUtils.getBean(any(Class.class))).thenAnswer(call -> {
                Class<?> type = call.getArgument(0);
                if (type.equals(SecurityInfoManager.class)) {
                    return security;
                }
                if (type.equals(PropertyDao.class)) {
                    return properties;
                }
                return mock(type);
            });
            LoggedInInfo user = mock(LoggedInInfo.class);
            when(user.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(loggedIn ? user : null);
            when(security.hasPrivilege(any(LoggedInInfo.class), eq("_pref"), eq("w"), nullable(String.class)))
                    .thenReturn(hasPrefWrite);

            ProEditColourController action = newController(ProEditColourController.class);
            action.setColour(value);
            return new Run(action.execute(), request, response, properties, security);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should refuse a save sent by GET or HEAD with 405 before any lookup or write")
    void shouldRefuseSave_whenSentByGetOrHead(String method) throws Exception {
        Run run = run(method, "#FF0000", true);

        assertThat(run.result()).isEqualTo(PageSupport.NONE);
        assertThat(run.response().getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(run.response().getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(run.properties(), run.security());
    }

    @Test
    @DisplayName("should refuse any other method with the methods the route accepts")
    void shouldRefuseOtherMethods_withAllowedMethods() throws Exception {
        Run run = run("PUT", "#FF0000", true);

        assertThat(run.result()).isEqualTo(PageSupport.NONE);
        assertThat(run.response().getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(run.response().getHeader("Allow")).isEqualTo("GET, HEAD, POST");
        verifyNoInteractions(run.properties());
    }

    @Test
    @DisplayName("should render the editor on a bare GET without writing anything")
    void shouldRenderEditor_whenGetCarriesNoValue() throws Exception {
        Run run = run("GET", null, false);

        assertThat(run.result()).isEqualTo(PageSupport.SUCCESS);
        assertThat(run.request().getAttribute("status")).isNull();
        verifyNoInteractions(run.properties());
    }

    @ParameterizedTest
    @ValueSource(strings = {"red;background:url(x)", "\"><script>alert(1)</script>", "#GGGGGG", "#12345"})
    @DisplayName("should refuse a posted value that is not a hex colour and write nothing")
    void shouldRefusePostedValue_whenMalformed(String value) throws Exception {
        Run run = run("POST", value, true);

        assertThat(run.result()).isEqualTo(PageSupport.ERROR);
        assertThat(run.request().getAttribute("status")).isNull();
        verifyNoInteractions(run.properties());
    }

    @Test
    @DisplayName("should send a request without a logged-in user to the login page and write nothing")
    void shouldEjectAndWriteNothing_whenNoUserIsLoggedIn() throws Exception {
        Run run = run("POST", "#FF0000", true, false);

        assertThat(run.result()).isEqualTo("eject");
        verifyNoInteractions(run.properties(), run.security());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    @DisplayName("should reject GET and POST with SecurityException when _pref write privilege is missing")
    void shouldRejectWithSecurityException_whenPrefWritePrivilegeMissing(String method) {
        boolean isPost = "POST".equals(method);
        assertThatThrownBy(() -> run(method, isPost ? "#FF0000" : null, isPost, true, false))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_pref");
    }

    @ParameterizedTest
    @ValueSource(strings = {"#FF0000", "#0a0", ""})
    @DisplayName("should save a well-formed posted value")
    void shouldSaveValue_whenPostedValueIsWellFormed(String value) throws Exception {
        Run run = run("POST", value, true);

        assertThat(run.result()).isEqualTo(PageSupport.SUCCESS);
        assertThat(run.request().getAttribute("status")).isEqualTo("complete");
        verify(run.properties()).saveEntity(any(Property.class));
    }

    @Test
    @DisplayName("should print a stored colour into the picker through the attribute encoder")
    void shouldEncodeStoredColour_inPickerPage() throws Exception {
        // Colours saved before the server check have no format guarantee.
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/provider/providerColourPicker.jsp"),
                StandardCharsets.UTF_8);

        assertThat(page).contains("value=\"<carlos:encode value='<%= colour %>' context=\"htmlAttribute\"/>\"")
                .doesNotContain("value=\"<%=colour%>\"");
    }
}
