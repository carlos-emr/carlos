/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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

package io.github.carlos_emr.carlos.webserv.rest.exceptionMapping;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;

import jakarta.ws.rs.core.Response;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for {@link GeneralExceptionMapper}, the catch-all exception mapper.
 *
 * @since 2026-06-21
 */
@Tag("unit")
@Tag("rest")
@Tag("exception")
@DisplayName("GeneralExceptionMapper")
class GeneralExceptionMapperUnitTest {

    private final GeneralExceptionMapper mapper = new GeneralExceptionMapper();

    @Test
    void shouldPreserveSafeErrorBodies_whenNoParserDiagnosticIsPresent() {
        for (Object entity : java.util.List.of("Invalid XML document", ErrorResponse.of("VALIDATION_ERROR", "Invalid XML"))) {
            Response safe = Response.status(400).entity(entity).build();
            assertThat(mapper.toResponse(new jakarta.ws.rs.BadRequestException(safe))).isSameAs(safe);
        }
    }

    @Test
    @DisplayName("should return HTTP 500")
    void shouldReturn500Status_forErrorContract() {
        Response response = mapper.toResponse(new RuntimeException("boom"));

        assertThat(response.getStatus()).isEqualTo(500);
    }

    @Test
    @DisplayName("should return code INTERNAL_ERROR")
    void shouldReturnInternalErrorCode_forErrorContract() {
        Response response = mapper.toResponse(new RuntimeException("boom"));

        assertThat(((ErrorResponse) response.getEntity()).getCode()).isEqualTo("INTERNAL_ERROR");
    }

    @Test
    @DisplayName("should not expose the exception message to the client")
    void shouldNotExposeExceptionMessage_forErrorContract() {
        Response response = mapper.toResponse(new RuntimeException("secret internal detail"));

        assertThat(((ErrorResponse) response.getEntity()).getMessage())
                .doesNotContain("secret internal detail");
    }

    @Test
    @DisplayName("should log redacted diagnostic call sites at ERROR")
    void shouldLogRedactedCallSites_forErrorContract() {
        try (LogCapture capture = LogCapture.forLogger(GeneralExceptionMapper.class)) {
            RuntimeException boom = new RuntimeException("boom");
            mapper.toResponse(boom);

            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getThrown()).isNotSameAs(boom);
                assertThat(event.getThrown().getMessage()).doesNotContain("boom");
            });
        }
    }

    @Test
    @DisplayName("should redact raw JAXB and Jackson parser diagnostics carried in WebApplicationException")
    void shouldRedactParserDiagnostics_whenWebApplicationExceptionHasDiagnosticBody() {
        var raw = new jakarta.ws.rs.BadRequestException(
                Response.status(400)
                        .type(jakarta.ws.rs.core.MediaType.TEXT_PLAIN)
                        .entity("JAXBException occurred : unexpected element. Expected elements are <{}secret>")
                        .build());

        Response sanitized = mapper.toResponse(raw);

        assertThat(sanitized.getStatus()).isEqualTo(400);
        assertThat(sanitized.getEntity()).isInstanceOf(ErrorResponse.class);
        ErrorResponse body = (ErrorResponse) sanitized.getEntity();
        assertThat(body.getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.getMessage()).doesNotContain("JAXBException").doesNotContain("secret");

        var raw413 = new jakarta.ws.rs.WebApplicationException(
                Response.status(413).entity("javax.xml.stream.XMLStreamException limit").build());
        Response sanitized413 = mapper.toResponse(raw413);
        assertThat(sanitized413.getStatus()).isEqualTo(413);
        assertThat(((ErrorResponse) sanitized413.getEntity()).getCode()).isEqualTo("PAYLOAD_TOO_LARGE");

        var raw415 = new jakarta.ws.rs.WebApplicationException(
                Response.status(415).entity("com.fasterxml.jackson.databind.exc.MismatchedInputException").build());
        Response sanitized415 = mapper.toResponse(raw415);
        assertThat(sanitized415.getStatus()).isEqualTo(415);
        assertThat(((ErrorResponse) sanitized415.getEntity()).getCode()).isEqualTo("CLIENT_ERROR");

        // Non-error WebApplicationException status passes through unchanged
        Response redirect = Response.status(302).entity("JAXBException").build();
        assertThat(mapper.toResponse(new jakarta.ws.rs.WebApplicationException(redirect))).isSameAs(redirect);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "com.fasterxml.aalto.WFCException", "ParseError at [row,col]:[1,5]",
            "JAXP00010002", "JAXP00010005", "JAXP00010006", "JAXP00010008"
    })
    @DisplayName("should redact raw Aalto and JDK XML diagnostics in client errors")
    void shouldRedactStaxDiagnostics_whenClientErrorContainsParserMessage(String diagnostic) {
        var raw = new jakarta.ws.rs.BadRequestException(
                Response.status(400).entity(diagnostic + ": secret").build());

        try (Response sanitized = mapper.toResponse(raw)) {
            assertThat(sanitized.getStatus()).isEqualTo(400);
            ErrorResponse body = (ErrorResponse) sanitized.getEntity();
            assertThat(body.getCode()).isEqualTo("VALIDATION_ERROR");
            assertThat(body.getMessage()).doesNotContain(diagnostic, "secret");
        }
    }

    @Test
    @DisplayName("should redact raw 5xx entity carried in WebApplicationException")
    void shouldRedactServerErrorBody_whenWebApplicationExceptionIs5xx() {
        var raw = new jakarta.ws.rs.WebApplicationException(
                Response.status(500).entity("Internal class io.github.carlos_emr.secret failed").build());

        Response sanitized = mapper.toResponse(raw);

        assertThat(sanitized.getStatus()).isEqualTo(500);
        assertThat(sanitized.getEntity()).isInstanceOf(ErrorResponse.class);
        assertThat(((ErrorResponse) sanitized.getEntity()).getMessage()).doesNotContain("secret");
    }

    @Test
    @DisplayName("should pass through structured ErrorResponse and clean client responses")
    void shouldPreserveSafeResponses_forWebApplicationException() {
        ErrorResponse existingError = ErrorResponse.of("VALIDATION_ERROR", "Malformed XML request payload.");
        var structured = new jakarta.ws.rs.BadRequestException(
                Response.status(400).type(jakarta.ws.rs.core.MediaType.APPLICATION_JSON).entity(existingError).build());
        assertThat(mapper.toResponse(structured).getEntity()).isSameAs(existingError);

        var cleanNotFound = new jakarta.ws.rs.NotFoundException();
        assertThat(mapper.toResponse(cleanNotFound).getStatus()).isEqualTo(404);
    }

    @Test
    @DisplayName("should map malformed JSON Jackson exceptions to HTTP 400 INVALID_REQUEST without echoing token snippets")
    void shouldReturn400InvalidRequestWithoutEchoingSnippet_forMalformedJsonExceptions() {
        com.fasterxml.jackson.core.JsonParseException parseFailure =
                new com.fasterxml.jackson.core.JsonParseException(null, "Unexpected token PHI-SECRET-123");
        com.fasterxml.jackson.databind.exc.MismatchedInputException mismatchFailure =
                com.fasterxml.jackson.databind.exc.MismatchedInputException.from(
                        null, Object.class, "Cannot deserialize PHI-SECRET-456");

        for (Exception malformed : java.util.List.of(parseFailure, mismatchFailure)) {
            try (LogCapture capture = LogCapture.forLogger(GeneralExceptionMapper.class)) {
                Response response = mapper.toResponse(malformed);

                assertThat(response.getStatus()).isEqualTo(400);
                ErrorResponse entity = (ErrorResponse) response.getEntity();
                assertThat(entity.getCode()).isEqualTo("INVALID_REQUEST");
                assertThat(entity.getMessage()).doesNotContain("PHI-SECRET");
                assertThat(capture.events())
                        .anySatisfy(event -> assertThat(event.getLevel()).isEqualTo(Level.WARN))
                        .allSatisfy(event -> {
                            assertThat(event.getMessage().getFormattedMessage()).doesNotContain("PHI-SECRET");
                            for (Throwable cause = event.getThrown(); cause != null; cause = cause.getCause()) {
                                if (cause.getMessage() != null) {
                                    assertThat(cause.getMessage()).doesNotContain("PHI-SECRET");
                                }
                            }
                        });
            }
        }
    }
}
