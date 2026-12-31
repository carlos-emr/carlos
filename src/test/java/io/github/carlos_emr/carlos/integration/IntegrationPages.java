/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.mockito.Mockito.mockStatic;

import java.util.Collections;
import java.util.Objects;
import java.util.function.Consumer;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.commons.lang3.ArrayUtils;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The pages of one controller for a service of the province, asked through the page servlet: in Ontario and by provider 999998, unless
 * the test says otherwise. As in CARLOS, every answer names UTF-8, a PDF too.
 *
 * @since 2026-12-31
 */
public final class IntegrationPages {

    private static final String REGION = "billregion";

    private final SecurityInfoManager rights;
    private final Object controller;
    private LoggedInInfo user = new LoggedInInfo();
    private String region = "ON";
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private String refusal;

    private IntegrationPages(SecurityInfoManager rights, Object controller) {
        this.rights = rights;
        this.controller = controller;
        user.setLoggedInProvider(new Provider("999998"));
    }

    /**
     * @param rights        decides for the address, and for the controller and its services where they ask as well
     * @param collaborators what the controller and its services take beside the rights
     */
    public static IntegrationPages of(Class<?> controller, SecurityInfoManager rights, Object... collaborators) {
        return new IntegrationPages(rights, build(controller, rights, collaborators));
    }

    private static Object build(Class<?> controller, SecurityInfoManager rights, Object... collaborators) {
        try {
            return newController(controller, ArrayUtils.add(collaborators, rights));
        } catch (AssertionError nobodyTakesTheRights) {
            // The address is asked alone. A collaborator that nobody takes still fails here.
            return newController(controller, collaborators);
        }
    }

    /**
     * For a controller that the test has built itself.
     *
     * @param rights decides for the address; the controller does not ask itself
     */
    public static IntegrationPages around(Object controller, SecurityInfoManager rights) {
        return new IntegrationPages(rights, controller);
    }

    public IntegrationPages as(LoggedInInfo clinician) {
        user = clinician;
        return this;
    }

    public IntegrationPages in(String province) {
        region = province;
        return this;
    }

    /** @param parameters names and values in turn */
    public MockHttpServletResponse get(String address, String... parameters) throws Exception {
        return send("GET", address, parameters);
    }

    /** @param parameters names and values in turn */
    public MockHttpServletResponse post(String address, String... parameters) throws Exception {
        return send("POST", address, parameters);
    }

    /** @param parameters names and values in turn; a name may come more than once */
    public MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        return send(method, address, prepared -> {
            LoggedInInfo.setLoggedInInfoIntoSession(prepared.getSession(), user);
            for (int i = 0; i < parameters.length; i += 2) {
                if (parameters[i + 1] != null) {
                    prepared.addParameter(parameters[i], parameters[i + 1]);
                }
            }
        });
    }

    /**
     * Sends what the test has put together: the method, the session with its user, the values, the languages and the
     * body. Afterwards {@code example} has the attributes that the page got.
     */
    public MockHttpServletResponse send(String address, MockHttpServletRequest example) throws Exception {
        send(example.getMethod(), address, prepared -> {
            prepared.setSession(example.getSession());
            prepared.setParameters(example.getParameterMap());
            prepared.setPreferredLocales(Collections.list(example.getLocales()));
            if (example.getContentType() != null) {
                prepared.setContentType(example.getContentType());
                prepared.setContent(example.getContentAsByteArray());
            }
        });
        Collections.list(request.getAttributeNames())
                .forEach(name -> example.setAttribute(name, request.getAttribute(name)));
        return response;
    }

    private MockHttpServletResponse send(String method, String address, Consumer<MockHttpServletRequest> preparation)
            throws Exception {
        CarlosProperties settings = CarlosProperties.getInstance();
        String before = settings.getProperty(REGION);
        settings.setProperty(REGION, region);
        refusal = null;
        try (PageServletFixture pages = servlet(controller);
             MockedStatic<IncidentLog> _ = mockStatic(IncidentLog.class, this::noteRefusal)) {
            request = pages.signedIn(method, address);
            preparation.accept(request);
            response = pages.send(request);
            return response;
        } finally {
            settings.setProperty(REGION, Objects.toString(before, ""));
        }
    }

    @SuppressWarnings("unchecked") // The class of an object is the class it is an object of.
    private <T> PageServletFixture servlet(T page) {
        return PageServletFixture.with(rights, (Class<T>) page.getClass(), () -> page);
    }

    /** Keeps the reason of a refusal: the page never gives it, and the log withholds some. */
    private Object noteRefusal(InvocationOnMock call) throws Throwable {
        if (call.getMethod().getName().equals("refusal")) {
            refusal = call.<Throwable>getArgument(0).getMessage();
        }
        return call.callRealMethod();
    }

    /** What the last request was answered with. */
    public MockHttpServletResponse response() {
        return response;
    }

    /** The name of the page that the last request led to, or {@code null}. */
    public String page() {
        String page = response.getForwardedUrl();
        return page == null ? null : page.replaceFirst("^/WEB-INF/jsp/(.*)\\.jsp$", "$1");
    }

    /** What the last request has given to its page under this name. */
    public Object attribute(String name) {
        return request.getAttribute(name);
    }

    public MockHttpServletRequest request() {
        return request;
    }

    /** Why the last request got the page for a missing right; {@code null} when it did not. */
    public String refusal() {
        return response.getStatus() == 403 ? refusal : null;
    }
}
