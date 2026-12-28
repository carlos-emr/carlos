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

import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;

import org.springframework.http.ResponseEntity;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link AccessDeniedExceptionMapper}.
 *
 * @since 2026-06-21
 */
@Tag("unit")
@Tag("rest")
@Tag("exception")
@DisplayName("AccessDeniedExceptionMapper")
class AccessDeniedExceptionMapperUnitTest {

    private final AccessDeniedExceptionMapper mapper = new AccessDeniedExceptionMapper();

    @Test
    @DisplayName("should return HTTP 403")
    void shouldReturn403Status_forErrorContract() {
        ResponseEntity<?> response = mapper.toResponse(new AccessDeniedException("_rx", "r", 42));

        assertThat(response.getStatusCode().value()).isEqualTo(403);
    }

    @Test
    @DisplayName("should return code ACCESS_DENIED")
    void shouldReturnAccessDeniedErrorCode_forErrorContract() {
        ResponseEntity<?> response = mapper.toResponse(new AccessDeniedException("_rx", "r", 42));

        assertThat(((ErrorResponse) response.getBody()).getCode()).isEqualTo("ACCESS_DENIED");
    }

    @Test
    @DisplayName("should include permission and action in details but not the subject")
    void shouldIncludePermissionInDetails_forErrorContract() {
        ResponseEntity<?> response = mapper.toResponse(new AccessDeniedException("_rx", "r", 42));

        ErrorResponse body = (ErrorResponse) response.getBody();
        assertThat(body.getDetails())
                .containsEntry("permission", "_rx")
                .containsEntry("action", "r")
                .doesNotContainKey("subject");
    }

    @Test
    @DisplayName("should log redacted diagnostic call sites at WARN")
    void shouldLogRedactedCallSites_forErrorContract() {
        try (LogCapture capture = LogCapture.forLogger(AccessDeniedExceptionMapper.class)) {
            mapper.toResponse(new AccessDeniedException("_rx", "r", 42));

            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getThrown()).isNotInstanceOf(AccessDeniedException.class);
                assertThat(event.getThrown().getMessage()).contains("AccessDeniedException").doesNotContain("42");
            });
        }
    }
}
