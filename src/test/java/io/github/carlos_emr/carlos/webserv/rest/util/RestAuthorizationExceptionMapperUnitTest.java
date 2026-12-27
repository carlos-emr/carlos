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
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.webserv.rest.RestConfiguration;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;

import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

/**
 * The REST surfaces answer a privilege refusal with HTTP 403 (#2798): the mappers turn the
 * {@code SecurityException} / {@code AccessDeniedException} a guard throws into a 403 without sensitive details and are registered on both REST surfaces.
 *
 * @since 2026-10-08
 */
@Tag("unit")
@Tag("rest")
@DisplayName("REST authorization exception mappers")
class RestAuthorizationExceptionMapperUnitTest {

    @Test
    @DisplayName("should answer a SecurityException with a structured 403 and redact exception message from logs")
    void shouldAnswer403_forSecurityExceptionWithRedactedDiagnostics() {
        try (LogCapture log = LogCapture.forLogger(
                io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper.class)) {
            ResponseEntity<?> response = new io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper()
                    .toResponse(new SecurityException("access to demographic 12345 is locked"));

            assertThat(response.getStatusCode().value()).isEqualTo(403);
            assertThat(response.getBody()).isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse.class);
            assertThat(((io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse) response.getBody()).getCode())
                    .isEqualTo("SECURITY_ERROR");
            assertThat(String.join("\n", log.messages())).doesNotContain("12345");
        }
    }

    @Test
    @DisplayName("should answer AccessDeniedException with a structured 403 without exposing subject id")
    void shouldAnswer403_forAccessDeniedException() {
        ResponseEntity<?> response = new io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.AccessDeniedExceptionMapper()
                .toResponse(new AccessDeniedException("_rx", "w", 4321));
        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody()).isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse.class);
        var body = (io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse) response.getBody();
        assertThat(body.getCode()).isEqualTo("ACCESS_DENIED");
        assertThat(body.getMessage()).doesNotContain("4321");
    }

    @ParameterizedTest(name = "server {0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"jaxrServer", "restServices"})
    @DisplayName("should register application mappers on each REST surface without duplicate Jackson converter")
    void shouldRegisterApplicationMappers_onEachRestSurface(String address) throws Exception {
        List<String> providers = RestConfiguration.classes(address, "providers");
        assertThat(providers).doesNotHaveDuplicates()
                .doesNotContain(
                        "io.github.carlos_emr.carlos.webserv.rest.util.SecurityExceptionMapper",
                        "io.github.carlos_emr.carlos.webserv.rest.util.AccessDeniedExceptionMapper")
                .contains(
                        MappingJackson2HttpMessageConverter.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.AccessDeniedExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.PatientDirectiveExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.IllegalArgumentExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.ConversionExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.GeneralExceptionMapper.class.getName());
        if ("jaxrServer".equals(address)) {
            assertThat(providers).contains(RestCsrfRequestFilter.class.getName(), SessionFormMapReader.class.getName());
        } else {
            assertThat(providers).doesNotContain(RestCsrfRequestFilter.class.getName(), SessionFormMapReader.class.getName());
        }
    }

    @org.junit.jupiter.api.Test
    void shouldRegisterOnlyRxConflictMapper_onBothRestSurfaces() throws Exception {
        for (String id : List.of("jaxrServer", "restServices")) {
            assertThat(RestConfiguration.classes(id, "providers"))
                    .contains(RxConcurrencyExceptionMapper.class.getName())
                    .noneMatch(name -> name.endsWith("RxOptimisticLockExceptionMapper")
                            || name.endsWith("RxJpaOptimisticLockExceptionMapper"));
        }
    }
}
