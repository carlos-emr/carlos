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
package io.github.carlos_emr.carlos.status.action;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * The session heartbeat the encounter's Sign &amp; Save preflight polls before it submits.
 *
 * @since 2026-11-26
 */
@Tag("unit")
@Tag("security")
@DisplayName("SessionHeartbeatController")
class SessionHeartbeatControllerUnitTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/status/SessionHeartbeat");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private MockedStatic<CurrentRequest> servletActionContext;

    @BeforeEach
    void setUp() {
        servletActionContext = mockStatic(CurrentRequest.class);
        servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        servletActionContext.close();
    }

    private MockHttpSession signedInSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        request.setSession(session);
        return session;
    }

    @Test
    @DisplayName("should report validity for a signed-in session")
    void shouldReportValidOnly_whenSignedInSession() throws Exception {
        signedInSession();

        String result = new SessionHeartbeatController().execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).isEqualTo("{\"valid\":true}");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store, no-cache, must-revalidate");
        assertThat(response.getContentType()).startsWith("application/json");
    }

    @Test
    @DisplayName("should report invalid when the session has no signed-in user")
    void shouldReportInvalid_whenSessionHasNoUser() throws Exception {
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);

        new SessionHeartbeatController().execute();

        assertThat(response.getContentAsString()).isEqualTo("{\"valid\":false}");
    }

    @Test
    @DisplayName("should report invalid without creating a session when the request has none")
    void shouldReportInvalidWithoutCreatingSession_whenRequestHasNoSession() throws Exception {
        new SessionHeartbeatController().execute();

        assertThat(response.getContentAsString()).isEqualTo("{\"valid\":false}");
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    @DisplayName("should refuse a POST with 405 and an Allow header")
    void shouldRefuseWith405_forPost() throws Exception {
        request.setMethod("POST");

        new SessionHeartbeatController().execute();

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }
}
