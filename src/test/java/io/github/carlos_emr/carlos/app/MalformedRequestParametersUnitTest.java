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

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Level;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Pins the answer to a request whose parameters the container could not decode (issue #6991):
 * the container's own client-error status, a session left alone, and nothing of what the user
 * typed in the log.
 *
 * @since 2026-12-07
 */
@Tag("unit")
@Tag("security")
@Tag("filter")
class MalformedRequestParametersUnitTest {

    /** What Tomcat's message quotes: the parameter and the value the user typed. Synthetic. */
    private static final String TYPED = "Jane Roe 1% hydrocortisone";
    private static final String CONTAINER_MESSAGE =
            "Character decoding failed. Parameter [searchString] with value [" + TYPED + "] has been ignored.";

    @Test
    @DisplayName("should find the container's refusal when it is the failure itself")
    void shouldFindRefusal_whenFailureIsTheRefusal() {
        InvalidParameterException refusal = new InvalidParameterException(CONTAINER_MESSAGE);

        assertThat(MalformedRequestParameters.in(refusal)).isSameAs(refusal);
    }

    @Test
    @DisplayName("should find the container's refusal behind the exceptions that wrap it")
    void shouldFindRefusal_whenFailureWrapsIt() {
        InvalidParameterException refusal = new InvalidParameterException(CONTAINER_MESSAGE);
        Exception wrapped = new ServletException("validation failed", new IllegalStateException(refusal));

        assertThat(MalformedRequestParameters.in(wrapped)).isSameAs(refusal);
    }

    @Test
    @DisplayName("should find nothing in a failure that is not a parameter refusal")
    void shouldFindNothing_whenFailureIsNotARefusal() {
        assertThat(MalformedRequestParameters.in(new IllegalStateException("session invalidated"))).isNull();
        assertThat(MalformedRequestParameters.in(new NumberFormatException("not-a-number"))).isNull();
        assertThat(MalformedRequestParameters.in(null)).isNull();
    }

    @Test
    @DisplayName("should stop on a cause chain that loops")
    void shouldFindNothing_whenCauseChainLoops() {
        IllegalStateException first = new IllegalStateException("first");
        IllegalStateException second = new IllegalStateException("second", first);
        first.initCause(second);

        assertThat(MalformedRequestParameters.in(first)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"400,400", "413,413", "499,499", "399,400", "500,400", "0,400", "-1,400"})
    @DisplayName("should answer with the container's status when it is a client error, otherwise with 400")
    void shouldAnswerWithClientErrorStatus_forTheContainersCode(int containerCode, int expected) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/rx/searchAllergy");
        MockHttpServletResponse response = new MockHttpServletResponse();

        MalformedRequestParameters.refuse(new InvalidParameterException(CONTAINER_MESSAGE, containerCode), request,
                response);

        assertThat(response.getStatus()).isEqualTo(expected);
    }

    @Test
    @DisplayName("should leave the session signed in")
    void shouldLeaveSessionAlone_whenRefusing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/rx/searchAllergy");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        request.setSession(session);

        MalformedRequestParameters.refuse(new InvalidParameterException(CONTAINER_MESSAGE), request,
                new MockHttpServletResponse());

        assertThat(session.isInvalid()).isFalse();
        assertThat(session.getAttribute("user")).isEqualTo("999998");
    }

    @Test
    @DisplayName("should not touch a response that is already committed")
    void shouldLeaveResponseAlone_whenAlreadyCommitted() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(HttpServletResponse.SC_OK);
        response.setCommitted(true);

        MalformedRequestParameters.refuse(new InvalidParameterException(CONTAINER_MESSAGE),
                new MockHttpServletRequest("GET", "/carlos/lab/CA/ON/ViewLabValues"), response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @Test
    @DisplayName("should log the path and status, and nothing the user typed")
    void shouldLogPathAndStatusOnly_whenRefusing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/lab/CA/ON/ViewLabValues");
        request.setQueryString("testName=" + TYPED + "&demo=1");

        try (LogCapture capture = LogCapture.forLogger(MalformedRequestParameters.class)) {
            MalformedRequestParameters.refuse(new InvalidParameterException(CONTAINER_MESSAGE), request,
                    new MockHttpServletResponse());

            assertThat(capture.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getThrown()).as("the exception message quotes the typed value").isNull();
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("status=400", "method=GET", "/carlos/lab/CA/ON/ViewLabValues")
                        .doesNotContain("Jane Roe", "hydrocortisone", "testName", "searchString");
            });
        }
    }
}
