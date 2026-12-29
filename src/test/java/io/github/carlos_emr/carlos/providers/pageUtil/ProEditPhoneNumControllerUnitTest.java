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

import org.mockito.ArgumentCaptor;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link ProEditPhoneNumController} server-side fax-number validation.
 *
 * <p>The browser-side validation is bypassable via a direct POST, so the action constrains the
 * value to telephone punctuation before persisting it (and later rendering it back into the page).
 * A value containing markup is rejected: the action sets the {@code phoneError} request attribute
 * and returns without ever calling {@link UserPropertyDAO#saveProp}. A well-formed value persists.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("ProEditPhoneNumController server-side fax-number validation")
class ProEditPhoneNumControllerUnitTest {

    private static final String PROVIDER_NO = "999998";

    @Test
    @DisplayName("should set phoneError and never persist when POST fax number contains markup")
    void shouldSetPhoneError_whenPostFaxNumberContainsMarkup() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        MockHttpServletResponse response = new MockHttpServletResponse();

        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        UserPropertyDAO propertyDao = mock(UserPropertyDAO.class);

        try (MockedStatic<CurrentRequest> servletCtx = mockStatic(CurrentRequest.class);
             MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
             MockedStatic<LoggedInInfo> loggedInInfo = mockStatic(LoggedInInfo.class)) {

            servletCtx.when(CurrentRequest::getRequest).thenReturn(request);
            servletCtx.when(CurrentRequest::getResponse).thenReturn(response);
            wireBeans(springUtils, securityInfoManager, propertyDao);
            LoggedInInfo sessionInfo = grantSession(loggedInInfo, securityInfoManager);

            ProEditPhoneNumController action = newController(ProEditPhoneNumController.class);
            request.setParameter("faxNumber", "<script>alert(1)</script>");

            String result = action.execute();

            assertThat(result).isEqualTo("phoneError");
            assertThat(request.getAttribute("phoneFormErrors")).isNotNull();
            verify(propertyDao, never()).saveProp(any(UserProperty.class));
        }
    }

    @Test
    @DisplayName("should refuse changed control characters that do not read as a number")
    void shouldRefuseAndSaveNothing_whenControlCharactersBreakTheNumber() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        MockHttpServletResponse response = new MockHttpServletResponse();

        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        UserPropertyDAO propertyDao = mock(UserPropertyDAO.class);

        try (MockedStatic<CurrentRequest> servletCtx = mockStatic(CurrentRequest.class);
             MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
             MockedStatic<LoggedInInfo> loggedInInfo = mockStatic(LoggedInInfo.class)) {

            servletCtx.when(CurrentRequest::getRequest).thenReturn(request);
            servletCtx.when(CurrentRequest::getResponse).thenReturn(response);
            wireBeans(springUtils, securityInfoManager, propertyDao);
            grantSession(loggedInInfo, securityInfoManager);

            ProEditPhoneNumController action = newController(ProEditPhoneNumController.class);
            // CR/LF/tab are control characters (log/response-splitting fodder), never valid in a phone
            // or fax number: the server-side constraint allows only a literal space, not all of \s.
            request.setParameter("faxNumber", "416\r\n555\t0100");

            String result = action.execute();

            assertThat(result).isEqualTo("phoneError");
            assertThat(request.getAttribute("phoneFormErrors")).isNotNull();
            verify(propertyDao, never()).saveProp(any(UserProperty.class));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"6045550123", "(604) 555-0123", "1-604-555-0123 ext. 22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String number) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        MockHttpServletResponse response = new MockHttpServletResponse();

        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        UserPropertyDAO propertyDao = mock(UserPropertyDAO.class);
        // No existing rxPhone property: the action creates and saves a new one.
        when(propertyDao.getProp(PROVIDER_NO, "rxPhone")).thenReturn(null);

        try (MockedStatic<CurrentRequest> servletCtx = mockStatic(CurrentRequest.class);
             MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
             MockedStatic<LoggedInInfo> loggedInInfo = mockStatic(LoggedInInfo.class)) {

            servletCtx.when(CurrentRequest::getRequest).thenReturn(request);
            servletCtx.when(CurrentRequest::getResponse).thenReturn(response);
            wireBeans(springUtils, securityInfoManager, propertyDao);
            grantSession(loggedInInfo, securityInfoManager);

            ProEditPhoneNumController action = newController(ProEditPhoneNumController.class);
            request.setParameter("faxNumber", number);

            String result = action.execute();

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute("phoneError")).isNull();
            assertThat(request.getAttribute("status")).isEqualTo("complete");
            var saved = ArgumentCaptor.forClass(UserProperty.class);
            verify(propertyDao).saveProp(saved.capture());
            assertThat(saved.getValue().valueAsNumber().stored())
                    .isEqualTo("+16045550123" + (number.endsWith("22") ? ";ext=22" : ""));
        }
    }

    @Test
    @DisplayName("should reject GET carrying the faxNumber mutation param with 405 and never persist")
    void shouldReject405_whenGetCarriesFaxNumberMutationIntent() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        // A GET carrying save data is the CSRF-via-GET attempt the gate must stop.
        request.setParameter("faxNumber", "5550100");
        MockHttpServletResponse response = new MockHttpServletResponse();

        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        UserPropertyDAO propertyDao = mock(UserPropertyDAO.class);

        try (MockedStatic<CurrentRequest> servletCtx = mockStatic(CurrentRequest.class);
             MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
             MockedStatic<LoggedInInfo> loggedInInfo = mockStatic(LoggedInInfo.class)) {

            servletCtx.when(CurrentRequest::getRequest).thenReturn(request);
            servletCtx.when(CurrentRequest::getResponse).thenReturn(response);
            wireBeans(springUtils, securityInfoManager, propertyDao);
            grantSession(loggedInInfo, securityInfoManager);

            ProEditPhoneNumController action = newController(ProEditPhoneNumController.class);
            action.setFaxNumber("5550100");

            String result = action.execute();

            // Rejected with 405 before any persist — the method gate runs ahead of the DAO lookup.
            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verifyNoInteractions(propertyDao);
        }
    }

    @Test
    @DisplayName("should render the editor on a GET without mutation intent and never persist")
    void shouldRenderEditor_whenGetWithoutFaxNumber() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        MockHttpServletResponse response = new MockHttpServletResponse();

        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        UserPropertyDAO propertyDao = mock(UserPropertyDAO.class);

        try (MockedStatic<CurrentRequest> servletCtx = mockStatic(CurrentRequest.class);
             MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
             MockedStatic<LoggedInInfo> loggedInInfo = mockStatic(LoggedInInfo.class)) {

            servletCtx.when(CurrentRequest::getRequest).thenReturn(request);
            servletCtx.when(CurrentRequest::getResponse).thenReturn(response);
            wireBeans(springUtils, securityInfoManager, propertyDao);
            grantSession(loggedInInfo, securityInfoManager);

            ProEditPhoneNumController action = newController(ProEditPhoneNumController.class);

            String result = action.execute();

            // GET view: forwards to providerPhone.jsp (success), sets no error/status, never persists.
            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute("phoneError")).isNull();
            assertThat(request.getAttribute("status")).isNull();
            verifyNoInteractions(propertyDao);
        }
    }

    private static void wireBeans(MockedStatic<SpringUtils> springUtils,
            SecurityInfoManager securityInfoManager, UserPropertyDAO propertyDao) {
        springUtils.when(() -> SpringUtils.getBean(any(Class.class)))
                .thenAnswer(inv -> {
                    Class<?> beanType = inv.getArgument(0);
                    if (beanType.equals(SecurityInfoManager.class)) {
                        return securityInfoManager;
                    }
                    if (beanType.equals(UserPropertyDAO.class)) {
                        return propertyDao;
                    }
                    if (beanType.equals(PlatformTransactionManager.class)) {
                        return new RecordingTransactionManager();
                    }
                    return mock(beanType);
                });
    }

    private static LoggedInInfo grantSession(MockedStatic<LoggedInInfo> loggedInInfo,
            SecurityInfoManager securityInfoManager) {
        LoggedInInfo sessionInfo = mock(LoggedInInfo.class);
        when(sessionInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        loggedInInfo.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(sessionInfo);
        when(securityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_pref"), eq("w"), nullable(String.class)))
                .thenReturn(true);
        return sessionInfo;
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        var request = new MockHttpServletRequest("POST", "");
        request.setParameter("faxNumber", "legacy desk");
        var security = mock(SecurityInfoManager.class);
        var dao = mock(UserPropertyDAO.class);
        var row = new UserProperty();
        row.setName("rxPhone");
        row.setValue("legacy desk");
        when(dao.getProp(PROVIDER_NO, "rxPhone")).thenReturn(row);
        try (var servlet = mockStatic(CurrentRequest.class);
             var spring = mockStatic(SpringUtils.class);
             var session = mockStatic(LoggedInInfo.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            wireBeans(spring, security, dao);
            grantSession(session, security);
            assertThat(newController(ProEditPhoneNumController.class).execute()).isEqualTo(PageSupport.SUCCESS);
            verify(dao, never()).saveProp(any(UserProperty.class));
        }
    }

}
