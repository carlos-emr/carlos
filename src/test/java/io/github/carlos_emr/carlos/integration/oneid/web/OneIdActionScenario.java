/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import java.util.function.Supplier;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * One request, one mocked privilege manager and the static mock of {@code LoggedInInfo} every OneId
 * action reads. The actions under test take their
 * collaborators through the constructor, so nothing here touches {@code SpringUtils}.
 *
 * <p>FAKE data only: the signed-in user is a made-up provider {@code 999998} with security number 42.</p>
 */
final class OneIdActionScenario implements AutoCloseable {

    static final String PROVIDER_NO = "999998";
    static final int SECURITY_NO = 42;
    static final String REMOTE_ADDR = "10.1.2.3";

    final MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();
    /** The billing region in the settings of CARLOS. */
    String region = "ON";
    final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

    OneIdActionScenario(String method) {
        request.setMethod(method);
        request.setContextPath("/carlos");
        request.setRemoteAddr(REMOTE_ADDR);
        Security security = mock(Security.class);
        when(security.getSecurityNo()).thenReturn(SECURITY_NO);
        when(loggedInInfo.getLoggedInSecurity()).thenReturn(security);
        withProvider(PROVIDER_NO);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    /** Makes the session belong to this user instead of the made-up default one. */
    void signInAs(Security user) {
        when(loggedInInfo.getLoggedInSecurity()).thenReturn(user);
        withProvider(user.getProviderNo());
    }

    /** The provider number of a login is always that of its provider. */
    private void withProvider(String providerNo) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setLastName("FAKE-Signedin");
        provider.setFirstName("FAKE");
        when(loggedInInfo.getLoggedInProvider()).thenReturn(provider);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(providerNo);
    }

    /** Makes the session carry no signed-in user at all. */
    void withNoSignedInUser() {
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
    }

    /** Grants exactly one object and right and nothing else. */
    void grantOnly(String object, String right) {
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), anyString(), anyString(), isNull()))
                .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
    }

    /** Grants every object and right except one. */
    void grantEverythingBut(String object, String right) {
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), anyString(), anyString(), isNull()))
                .thenAnswer(call -> !(object.equals(call.getArgument(1)) && right.equals(call.getArgument(2))));
    }

    /**
     * Lets the page servlet answer {@link #request} at this address.
     *
     * @param controller builds the controller, whose declared rights are asked of {@link #securityInfoManager}
     * @return the page that is shown, or {@code null}
     */
    <T> String send(Class<T> type, Supplier<T> controller, String address) throws Exception {
        CarlosProperties settings = CarlosProperties.getInstance();
        String before = settings.getProperty("billregion");
        settings.setProperty("billregion", region);
        try (PageServletFixture pages = PageServletFixture.with(securityInfoManager, type, controller)) {
            request.setRequestURI(PageServletFixture.CONTEXT_PATH + address);
            request.setServletPath(address);
            response = pages.send(request);
            return response.getForwardedUrl();
        } finally {
            settings.setProperty("billregion", before == null ? "" : before);
        }
    }

    /** An availability that says the deployment is in the Ontario billing region. */
    static OneIdFeatureAvailability ontario() {
        return new OneIdFeatureAvailability(() -> "ON");
    }

    /** An availability that says the deployment is not in the Ontario billing region. */
    static OneIdFeatureAvailability notOntario() {
        return new OneIdFeatureAvailability(() -> "BC");
    }

    @Override
    public void close() {
        loggedInInfoStatic.close();
    }
}
