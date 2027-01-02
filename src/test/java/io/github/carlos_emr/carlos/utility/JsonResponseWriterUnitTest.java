/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 * <p>
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

@DisplayName("JsonResponseWriter")
@Tag("unit")
@Tag("utility")
class JsonResponseWriterUnitTest {
    @Test
    @DisplayName("writes UTF-8 JSON with JSON content type")
    void shouldWriteObjectBody_withUtf8JsonContentType() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setCharacterEncoding(StandardCharsets.ISO_8859_1.name());

        JsonResponseWriter.write(response, Map.of("message", "Jose 東京"));

        assertThat(response.getContentType()).isEqualTo(JsonResponseWriter.CONTENT_TYPE);
        assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.UTF_8.name());
        assertThat(new String(response.getContentAsByteArray(), StandardCharsets.UTF_8))
                .isEqualTo("{\"message\":\"Jose 東京\"}");
    }

    @Test
    @DisplayName("writes pre-serialized JSON strings without double serialization")
    void shouldWriteStringBody_withoutDoubleSerialization() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        JsonResponseWriter.write(response, "{\"success\":true}");

        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true}");
    }

    @Test
    @DisplayName("writes the status with the answer")
    void shouldSetStatus_withAnswer() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        JsonResponseWriter.write(response, 409, Map.of("error", "stale"));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentType()).isEqualTo(JsonResponseWriter.CONTENT_TYPE);
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"stale\"}");
    }

    @Test
    @DisplayName("leaves the response alone when the object cannot be serialized")
    void shouldLeaveResponseUnchanged_whenSerializationFails() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> JsonResponseWriter.write(response, 409, new Object())).isInstanceOf(IOException.class);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isNull();
    }

    @Test
    @DisplayName("uses servlet writer instead of output stream")
    void shouldUseWriter_forServletResponseCompatibility() throws Exception {
        MockHttpServletResponse response = spy(new MockHttpServletResponse());

        JsonResponseWriter.write(response, Map.of("success", true));

        verify(response).getWriter();
        verify(response, never()).getOutputStream();
        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true}");
    }
}
