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
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportAccessService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.RequestMapping;

/** Action gates must remain effective when the finer application-service gate is mocked. */
class CdsImportActionPrivilegesUnitTest extends CarlosUnitTestBase {
    private final CdsWebService web =
            new CdsWebService(org.mockito.Mockito.mock(CdsImportAccessService.class));
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    static Stream<Arguments> actions() {
        return Stream.concat(
                Stream.of(CdsUploadController.class, CdsImportRunController.class)
                        .flatMap(CdsImportActionPrivilegesUnitTest::handlers),
                Stream.of(
                        Arguments.of(ViewCdsSourceFieldsController.class, "execute", false),
                        Arguments.of(CdsSourceFieldContentController.class, "execute", false)));
    }

    /** Every handler of an operator's controller, so that a new one cannot be forgotten here. */
    private static Stream<Arguments> handlers(Class<?> type) {
        var handlers = Arrays.stream(type.getDeclaredMethods())
                .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class))
                .map(method -> Arguments.of(type, method.getName(), true)).toList();
        assertThat(handlers).hasSizeGreaterThan(6);
        return handlers.stream();
    }

    static Stream<Arguments> operatorGrants() {
        return actions()
                .filter(row -> (Boolean) row.get()[2])
                .flatMap(
                        row ->
                                Stream.of(
                                        Arguments.of(row.get()[0], row.get()[1], "_admin"),
                                        Arguments.of(row.get()[0], row.get()[1], "_cds_import")));
    }

    @ParameterizedTest
    @MethodSource("operatorGrants")
    void shouldAcceptEitherOperatorGrant_andRetainFinerAuthorization(
            Class<?> type, String handler, String grant) throws Exception {
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), (String) isNull()))
                .thenReturn(true);
        when(security.hasPrivilege(any(), eq(grant), eq("w"), (String) isNull())).thenReturn(true);
        List<Object> services = new ArrayList<>();
        Object action = action(type, security, services);
        PageRequests.call(action, handler, request, response);
        var access =
                services.stream()
                        .filter(
                                io.github.carlos_emr.carlos.demographic.cdsimport.service
                                                .CdsImportAccessService.class
                                        ::isInstance)
                        .map(
                                io.github.carlos_emr.carlos.demographic.cdsimport.service
                                                .CdsImportAccessService.class
                                        ::cast)
                        .findFirst()
                        .orElseThrow();
        org.mockito.Mockito.verify(access).requireOperatorSession(any());
    }

    @ParameterizedTest
    @MethodSource("actions")
    void shouldDenyMissingDemographicPrivilege_beforeCallingAnyService(
            Class<?> type, String handler, boolean operator) throws Exception {
        var security = mock(SecurityInfoManager.class);
        List<Object> services = new ArrayList<>();
        Object action = action(type, security, services);
        assertThatThrownBy(() -> PageRequests.answer(action, handler, security, request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(services.toArray());
    }

    @ParameterizedTest
    @MethodSource("actions")
    void shouldRequireOperatorPrivilege_onlyForImportOperations(
            Class<?> type, String handler, boolean operator) throws Exception {
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(
                        any(), eq("_demographic"), eq(operator ? "w" : "r"), (String) isNull()))
                .thenReturn(true);
        List<Object> services = new ArrayList<>();
        Object action = action(type, security, services);
        if (operator) {
            assertThatThrownBy(() -> PageRequests.call(action, handler, request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_cds_import)");
            verifyNoInteractions(services.toArray());
        } else {
            // Source-field routes use the chart service's patient/category gate, not
            // import-operator access.
            PageRequests.answer(action, handler, security, request, response);
            org.mockito.Mockito.verify(security)
                    .hasPrivilege(any(), eq("_demographic"), eq("r"), (String) isNull());
            org.mockito.Mockito.verifyNoMoreInteractions(security);
        }
    }

    private Object action(
            Class<?> type,
            SecurityInfoManager security,
            List<Object> services)
            throws Exception {
        request = new MockHttpServletRequest();
        request.addParameter(
                CdsWebService.API_VERSION_PARAMETER, Integer.toString(CdsWebService.API_VERSION));
        var actor = mock(LoggedInInfo.class);
        var login = new Security();
        login.setSecurityNo(42);
        when(actor.getLoggedInSecurity()).thenReturn(login);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        request.getSession()
                .setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", actor);
        response = new MockHttpServletResponse();
        var constructor = type.getConstructors()[0];
        List<Object> arguments = new ArrayList<>();
        for (Class<?> dependency : constructor.getParameterTypes()) {
            if (dependency == SecurityInfoManager.class) arguments.add(security);
            else if (dependency == CdsWebService.class) {
                var access =
                        mock(
                                io.github.carlos_emr.carlos.demographic.cdsimport.service
                                        .CdsImportAccessService.class);
                var webService = org.mockito.Mockito.spy(new CdsWebService(access));
                services.add(access);
                services.add(webService);
                arguments.add(webService);
            } else {
                Object service = mock(dependency);
                services.add(service);
                arguments.add(service);
            }
        }
        return constructor.newInstance(arguments.toArray());
    }
}
