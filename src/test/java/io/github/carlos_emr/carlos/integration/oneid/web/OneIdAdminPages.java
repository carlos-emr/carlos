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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Map;
import java.util.function.Function;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * One controller of the ONE ID administration behind the page servlet, in a clinic in Ontario. The user is account 42
 * of provider 999998 and has the rights that the test grants.
 */
final class OneIdAdminPages implements AutoCloseable {

    static final String PROVIDER_NO = "999998";
    static final int SECURITY_NO = 42;
    static final String REMOTE_ADDR = "10.1.2.3";
    private static final String REGION = "billregion";

    final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    /** The last request and what it was answered. */
    MockHttpServletRequest request;
    MockHttpServletResponse response;

    private final PageServletFixture pages;
    private final String regionBefore = CarlosProperties.getInstance().getProperty(REGION);
    private Security account = account(SECURITY_NO, PROVIDER_NO);

    /** @param controller builds one with these rights */
    <T> OneIdAdminPages(Class<T> type, Function<SecurityInfoManager, T> controller) {
        pages = PageServletFixture.with(rights, type, () -> controller.apply(rights));
        inProvince("ON");
    }

    void inProvince(String region) {
        CarlosProperties.getInstance().setProperty(REGION, region);
    }

    /** Makes the session belong to this account instead of the made-up one. */
    void signInAs(Security user) {
        account = user;
    }

    /** Grants exactly one object and right and nothing else. */
    void grantOnly(String object, String right) {
        when(rights.hasPrivilege(any(), anyString(), anyString(), isNull()))
                .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
    }

    /** Grants every object and right except one. */
    void grantEverythingBut(String object, String right) {
        when(rights.hasPrivilege(any(), anyString(), anyString(), isNull()))
                .thenAnswer(call -> !(object.equals(call.getArgument(1)) && right.equals(call.getArgument(2))));
    }

    MockHttpServletResponse get(String address) throws Exception {
        return send("GET", address, Map.of());
    }

    MockHttpServletResponse post(String address, Map<String, ?> form) throws Exception {
        return send("POST", address, form);
    }

    MockHttpServletResponse send(String method, String address, Map<String, ?> form) throws Exception {
        request = pages.signedIn(method, address);
        request.setRemoteAddr(REMOTE_ADDR);
        request.setParameters(form);
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        Provider provider = new Provider();
        provider.setProviderNo(account.getProviderNo());
        provider.setLastName("FAKE-Signedin");
        provider.setFirstName("FAKE");
        user.setLoggedInProvider(provider);
        user.setLoggedInSecurity(account);
        response = pages.send(request);
        return response;
    }

    /** What the last answer gave its page. */
    Object shown(String name) {
        return request.getAttribute(name);
    }

    private static Security account(int securityNo, String providerNo) {
        Security account = new Security();
        account.setSecurityNo(securityNo);
        account.setProviderNo(providerNo);
        return account;
    }

    @Override
    public void close() {
        inProvince(regionBefore == null ? "" : regionBefore);
        pages.close();
    }
}
