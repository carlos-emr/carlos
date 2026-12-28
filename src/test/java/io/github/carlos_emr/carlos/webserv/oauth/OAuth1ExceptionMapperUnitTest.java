/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.webserv.oauth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("OAuth1ExceptionMapper")
@Tag("unit")
@Tag("security")
class OAuth1ExceptionMapperUnitTest {

    private final OAuth1ExceptionMapper mapper = new OAuth1ExceptionMapper();

    @Test
    @DisplayName("should map a replay rejection to its carried 401 status")
    void shouldMapToCarriedStatus_whenNonceReplayed() {
        ResponseEntity<String> response = mapper.toResponse(new OAuth1Exception(401, "nonce_replayed"));

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(response.getBody()).isEqualTo("nonce_replayed");
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.TEXT_PLAIN);
    }

    @Test
    @DisplayName("should map a bad-request OAuth error to its carried 400 status")
    void shouldMapToCarriedStatus_whenParametersInvalid() {
        ResponseEntity<String> response = mapper.toResponse(new OAuth1Exception(400, "invalid_oauth_parameters"));

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).isEqualTo("invalid_oauth_parameters");
    }
}
