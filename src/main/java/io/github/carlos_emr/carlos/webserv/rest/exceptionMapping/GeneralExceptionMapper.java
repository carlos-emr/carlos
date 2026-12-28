/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;
import io.github.carlos_emr.carlos.webserv.rest.util.RestExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** Returns a stable client-safe error; diagnostic messages, paths and identifiers stay redacted. */
public class GeneralExceptionMapper implements RestExceptionMapper<Exception> {
    private static final Logger logger = MiscUtils.getLogger();

    private static final String[] DIAGNOSTIC_MARKERS = {
            "JAXBException",
            "UnmarshalException",
            "Wstx",
            "jakarta.xml.bind.",
            "javax.xml.stream.",
            "com.ctc.wstx.",
            "com.fasterxml.aalto.",
            "ParseError at [row,col]",
            "JAXP00010002",
            "JAXP00010005",
            "JAXP00010006",
            "JAXP00010008",
            "com.fasterxml.jackson.",
            "org.apache.",
            "org.hibernate.",
            "org.springframework.",
            "java.lang.",
            "io.github.carlos_emr.",
            "Caused by:",
            "Expected elements are"
    };

    @Override
    public ResponseEntity<?> toResponse(Exception exception) {
        if (exception instanceof RestHttpException responseException) {
            return sanitizeRestHttpException(responseException);
        }
        if (exception instanceof com.fasterxml.jackson.core.exc.StreamReadException
                || exception instanceof com.fasterxml.jackson.databind.exc.MismatchedInputException) {
            RestErrorDiagnostics.log(logger, Level.WARN, exception);
            ErrorResponse body = ErrorResponse.of("INVALID_REQUEST", "Malformed JSON request body.");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body(body);
        }
        RestErrorDiagnostics.log(logger, Level.ERROR, exception);
        ErrorResponse body = ErrorResponse.of("INTERNAL_ERROR", "An unexpected error occurred while processing the request.");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    /**
     * Redacts any internal diagnostic string entity carried by a {@link RestHttpException} while
     * preserving safe structured responses and status codes.
     *
     * @param responseException RestHttpException the HTTP exception to sanitize
     * @return ResponseEntity the sanitized response
     */
    public ResponseEntity<?> sanitizeRestHttpException(RestHttpException responseException) {
        ResponseEntity<?> existing = responseException.getResponse();
        int status = existing.getStatusCode().value();
        Object entity = existing.getBody();
        if (status >= 400 && entity instanceof String text && containsInternalDiagnostic(text)) {
            RestErrorDiagnostics.log(logger, status >= 500 ? Level.ERROR : Level.WARN, responseException);
            ErrorResponse body = status >= 500
                    ? ErrorResponse.of("INTERNAL_ERROR", "An unexpected error occurred while processing the request.")
                    : safeClientError(status);
            return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return existing;
    }

    private static boolean containsInternalDiagnostic(String text) {
        for (String marker : DIAGNOSTIC_MARKERS) {
            if (text.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private static ErrorResponse safeClientError(int status) {
        return switch (status) {
            case 400 -> ErrorResponse.of("VALIDATION_ERROR", "Request payload or parameters are invalid.");
            case 413 -> ErrorResponse.of("PAYLOAD_TOO_LARGE", "Request payload exceeds allowed limits.");
            default -> ErrorResponse.of("CLIENT_ERROR", "The request could not be processed.");
        };
    }
}
