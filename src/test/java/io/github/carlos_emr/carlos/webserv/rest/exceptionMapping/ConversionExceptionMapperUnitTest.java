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

package io.github.carlos_emr.carlos.webserv.rest.exceptionMapping;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.webserv.rest.conversion.ConversionException;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;

import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ConversionExceptionMapper}.
 *
 * @since 2026-06-21
 */
@Tag("unit")
@Tag("rest")
@Tag("exception")
@DisplayName("ConversionExceptionMapper")
class ConversionExceptionMapperUnitTest {

    private final ConversionExceptionMapper mapper = new ConversionExceptionMapper();

    @Test
    @DisplayName("should return HTTP 400")
    void shouldReturn400Status_forErrorContract() {
        Response response = mapper.toResponse(new ConversionException("cannot convert drug"));

        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should return code CONVERSION_ERROR")
    void shouldReturnConversionErrorCode_forErrorContract() {
        Response response = mapper.toResponse(new ConversionException("cannot convert drug"));

        assertThat(((ErrorResponse) response.getEntity()).getCode()).isEqualTo("CONVERSION_ERROR");
    }
}
