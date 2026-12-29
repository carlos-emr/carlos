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

import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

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
            ResponseEntity<?> safe = ResponseEntity.badRequest().body(entity);
            assertThat(mapper.toResponse(new RestBadRequestException(safe))).isSameAs(safe);
        }
    }

    @Test
    @DisplayName("should return HTTP 500")
    void shouldReturn500Status_forErrorContract() {
        ResponseEntity<?> response = mapper.toResponse(new RuntimeException("boom"));

        assertThat(response.getStatusCode().value()).isEqualTo(500);
    }

    @Test
    @DisplayName("should return code INTERNAL_ERROR")
    void shouldReturnInternalErrorCode_forErrorContract() {
        ResponseEntity<?> response = mapper.toResponse(new RuntimeException("boom"));

        assertThat(((ErrorResponse) response.getBody()).getCode()).isEqualTo("INTERNAL_ERROR");
    }

    @Test
    @DisplayName("should not expose the exception message to the client")
    void shouldNotExposeExceptionMessage_forErrorContract() {
        ResponseEntity<?> response = mapper.toResponse(new RuntimeException("secret internal detail"));

        assertThat(((ErrorResponse) response.getBody()).getMessage())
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
    @DisplayName("should redact raw JAXB and Jackson parser diagnostics carried in RestHttpException")
    void shouldRedactParserDiagnostics_whenWebApplicationExceptionHasDiagnosticBody() {
        var raw = new RestBadRequestException(
                ResponseEntity.status(400)
                        .contentType(MediaType.TEXT_PLAIN)
                        .body("JAXBException occurred : unexpected element. Expected elements are <{}secret>"));

        ResponseEntity<?> sanitized = mapper.toResponse(raw);

        assertThat(sanitized.getStatusCode().value()).isEqualTo(400);
        assertThat(sanitized.getBody()).isInstanceOf(ErrorResponse.class);
        ErrorResponse body = (ErrorResponse) sanitized.getBody();
        assertThat(body.getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.getMessage()).doesNotContain("JAXBException").doesNotContain("secret");

        var raw413 = new RestHttpException(
                ResponseEntity.status(413).body("javax.xml.stream.XMLStreamException limit"));
        ResponseEntity<?> sanitized413 = mapper.toResponse(raw413);
        assertThat(sanitized413.getStatusCode().value()).isEqualTo(413);
        assertThat(((ErrorResponse) sanitized413.getBody()).getCode()).isEqualTo("PAYLOAD_TOO_LARGE");

        var raw415 = new RestHttpException(
                ResponseEntity.status(415).body("com.fasterxml.jackson.databind.exc.MismatchedInputException"));
        ResponseEntity<?> sanitized415 = mapper.toResponse(raw415);
        assertThat(sanitized415.getStatusCode().value()).isEqualTo(415);
        assertThat(((ErrorResponse) sanitized415.getBody()).getCode()).isEqualTo("CLIENT_ERROR");

        // Non-error RestHttpException status passes through unchanged
        ResponseEntity<?> redirect = ResponseEntity.status(302).body("JAXBException");
        assertThat(mapper.toResponse(new RestHttpException(redirect))).isSameAs(redirect);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "com.fasterxml.aalto.WFCException", "ParseError at [row,col]:[1,5]",
            "JAXP00010002", "JAXP00010005", "JAXP00010006", "JAXP00010008"
    })
    @DisplayName("should redact raw Aalto and JDK XML diagnostics in client errors")
    void shouldRedactStaxDiagnostics_whenClientErrorContainsParserMessage(String diagnostic) {
        var raw = new RestBadRequestException(ResponseEntity.badRequest().body(diagnostic + ": secret"));
        ResponseEntity<?> sanitized = mapper.toResponse(raw);
        assertThat(sanitized.getStatusCode().value()).isEqualTo(400);
        ErrorResponse body = (ErrorResponse) sanitized.getBody();
        assertThat(body.getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.getMessage()).doesNotContain(diagnostic, "secret");
    }

    @Test
    @DisplayName("should redact raw 5xx entity carried in RestHttpException")
    void shouldRedactServerErrorBody_whenWebApplicationExceptionIs5xx() {
        var raw = new RestHttpException(
                ResponseEntity.status(500).body("Internal class io.github.carlos_emr.secret failed"));

        ResponseEntity<?> sanitized = mapper.toResponse(raw);

        assertThat(sanitized.getStatusCode().value()).isEqualTo(500);
        assertThat(sanitized.getBody()).isInstanceOf(ErrorResponse.class);
        assertThat(((ErrorResponse) sanitized.getBody()).getMessage()).doesNotContain("secret");
    }

    @Test
    @DisplayName("should pass through structured ErrorResponse and clean client responses")
    void shouldPreserveSafeResponses_forWebApplicationException() {
        ErrorResponse existingError = ErrorResponse.of("VALIDATION_ERROR", "Malformed XML request payload.");
        var structured = new RestBadRequestException(
                ResponseEntity.status(400).contentType(MediaType.APPLICATION_JSON).body(existingError));
        assertThat(mapper.toResponse(structured).getBody()).isSameAs(existingError);

        var cleanNotFound = new RestNotFoundException();
        assertThat(mapper.toResponse(cleanNotFound).getStatusCode().value()).isEqualTo(404);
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
                ResponseEntity<?> response = mapper.toResponse(malformed);

                assertThat(response.getStatusCode().value()).isEqualTo(400);
                ErrorResponse entity = (ErrorResponse) response.getBody();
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
