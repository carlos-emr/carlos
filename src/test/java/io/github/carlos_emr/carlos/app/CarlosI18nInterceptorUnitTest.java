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
package io.github.carlos_emr.carlos.app;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionInvocation;
import org.apache.struts2.ActionProxy;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.dispatcher.HttpParameters;
import org.apache.struts2.interceptor.I18nInterceptor;
import org.apache.struts2.locale.DefaultLocaleProviderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CarlosI18nInterceptor} verifying request-scoped locale handling for
 * unauthenticated requests and session-persisted locale storage only for existing authenticated
 * sessions (issues #6587 / #6854).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@DisplayName("CarlosI18nInterceptor session-creation guard")
class CarlosI18nInterceptorUnitTest extends CarlosUnitTestBase {

    private CarlosI18nInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new CarlosI18nInterceptor();
        interceptor.setLocaleProviderFactory(new DefaultLocaleProviderFactory());
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
    }

    @Test
    @DisplayName("should apply requested locale for current request without creating a session when caller is anonymous")
    void shouldUseRequestScopeWithoutCreatingSession_whenCallerHasNoSession() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/status/SessionHeartbeat");
        request.setParameter("request_locale", "fr");
        ActionContext context = bindActionContext(request, Map.of("request_locale", new String[]{"fr"}));
        ActionInvocation invocation = mockInvocation(context);

        String result = interceptor.intercept(invocation);

        assertThat(result).isEqualTo("success");
        assertThat(request.getSession(false))
                .as("anonymous ?request_locale=fr must never mint an HttpSession")
                .isNull();
        assertThat(context.getLocale()).isEqualTo(Locale.FRENCH);
    }

    @Test
    @DisplayName("should apply request_only_locale without creating a session when caller is anonymous")
    void shouldUseRequestOnlyLocaleWithoutCreatingSession_whenCallerHasNoSession() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/logoutPage");
        ActionContext context = bindActionContext(request, Map.of("request_only_locale", new String[]{"es"}));
        ActionInvocation invocation = mockInvocation(context);

        interceptor.intercept(invocation);

        assertThat(request.getSession(false)).isNull();
        assertThat(context.getLocale()).isEqualTo(Locale.forLanguageTag("es"));
    }

    @Test
    @DisplayName("should keep existing locale and never touch session when anonymous request omits locale params")
    void shouldPreserveContextLocaleWithoutSession_whenNoLocaleParamProvided() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/loginfailed");
        ActionContext context = bindActionContext(request, Map.of());
        context.withLocale(Locale.CANADA_FRENCH);
        ActionInvocation invocation = mockInvocation(context);

        interceptor.intercept(invocation);

        assertThat(request.getSession(false)).isNull();
        assertThat(context.getLocale()).isEqualTo(Locale.CANADA_FRENCH);
    }

    @Test
    @DisplayName("should not store locale into an existing pre-authentication session lacking a user attribute")
    void shouldNotPersistLocaleIntoSession_whenSessionIsUnauthenticated() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "   ");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/index");
        request.setSession(session);
        Map<String, Object> sessionMap = new HashMap<>();
        ActionContext context = bindActionContext(request, Map.of("request_locale", new String[]{"fr"}));
        context.withSession(sessionMap);
        ActionInvocation invocation = mockInvocation(context);

        interceptor.intercept(invocation);

        assertThat(context.getLocale()).isEqualTo(Locale.FRENCH);
        assertThat(sessionMap).doesNotContainKey(I18nInterceptor.DEFAULT_SESSION_ATTRIBUTE);
        assertThat(session.getAttribute(I18nInterceptor.DEFAULT_SESSION_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should persist locale in session when an authenticated session already exists")
    void shouldPersistLocaleInSession_whenSessionIsAuthenticated() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/provider/providercontrol");
        request.setSession(session);
        Map<String, Object> sessionMap = new HashMap<>();
        ActionContext context = bindActionContext(request, Map.of("request_locale", new String[]{"fr"}));
        context.withSession(sessionMap);
        ActionInvocation invocation = mockInvocation(context);

        interceptor.intercept(invocation);

        assertThat(context.getLocale()).isEqualTo(Locale.FRENCH);
        assertThat(sessionMap).containsEntry(I18nInterceptor.DEFAULT_SESSION_ATTRIBUTE, Locale.FRENCH);
    }

    @Test
    @DisplayName("should delegate directly when explicit request localeStorage is configured")
    void shouldDelegateToRequestStorage_whenConfiguredAsRequest() throws Exception {
        interceptor.setLocaleStorage("request");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/index");
        request.setSession(session);
        Map<String, Object> sessionMap = new HashMap<>();
        ActionContext context = bindActionContext(request, Map.of("request_only_locale", new String[]{"en"}));
        context.withSession(sessionMap);
        ActionInvocation invocation = mockInvocation(context);

        interceptor.intercept(invocation);

        assertThat(context.getLocale()).isEqualTo(Locale.ENGLISH);
        assertThat(sessionMap).doesNotContainKey(I18nInterceptor.DEFAULT_SESSION_ATTRIBUTE);
    }

    @Test
    @DisplayName("should report unauthenticated when invocation has no request")
    void shouldReportUnauthenticated_whenInvocationHasNoRequest() {
        assertThat(CarlosI18nInterceptor.hasAuthenticatedSession(null)).isFalse();
        ActionInvocation invocation = mock(ActionInvocation.class);
        when(invocation.getInvocationContext()).thenReturn(ActionContext.of());
        assertThat(CarlosI18nInterceptor.hasAuthenticatedSession(invocation)).isFalse();
    }

    private static ActionContext bindActionContext(HttpServletRequest request, Map<String, String[]> params) {
        ActionContext context = ActionContext.of()
                .withServletRequest(request)
                .withParameters(HttpParameters.create(params).build())
                .withLocale(Locale.ENGLISH)
                .bind();
        ServletActionContext.setRequest(request);
        return context;
    }

    private static ActionInvocation mockInvocation(ActionContext context) throws Exception {
        ActionInvocation invocation = mock(ActionInvocation.class);
        ActionProxy proxy = mock(ActionProxy.class);
        when(proxy.getNamespace()).thenReturn("/");
        when(proxy.getActionName()).thenReturn("SessionHeartbeat");
        when(invocation.getProxy()).thenReturn(proxy);
        when(invocation.getInvocationContext()).thenReturn(context);
        when(invocation.invoke()).thenReturn("success");
        return invocation;
    }
}
