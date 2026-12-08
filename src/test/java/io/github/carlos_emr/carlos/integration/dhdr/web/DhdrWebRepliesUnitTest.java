/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How every DHDR route answers: never cached or referred onward, JSON that cannot close a script
 * block, and a page policy whose nonce the CSRF bootstrap and logout broadcast can reuse.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrWebRepliesUnitTest {

    @Test
    @DisplayName("should write JSON with markup characters escaped and the sensitive headers set")
    void shouldEscapeMarkup_whenWritingJson() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        DhdrWebReplies.writeJson(response, 200, Map.of("text", "</script><b>&"));

        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("<").doesNotContain(">").doesNotContain("&");
        assertThat(body).contains("\\u003c/script\\u003e\\u003cb\\u003e\\u0026");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentLength()).isEqualTo(body.getBytes(StandardCharsets.UTF_8).length);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    @DisplayName("should send an error with the sensitive headers set")
    void shouldSetHeaders_whenSendingError() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        DhdrWebReplies.sendError(response, 404);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Pragma")).isEqualTo("no-cache");
    }

    @Test
    @DisplayName("should publish the page's nonce and allow only its own scripts")
    void shouldPublishNonce_forPagePolicy() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        String nonce = DhdrWebReplies.applyPagePolicy(request, response, List.of());

        assertThat(nonce).matches("[A-Za-z0-9_-]{24}");
        assertThat(request.getAttribute(DhdrWebReplies.NONCE_ATTRIBUTE)).isEqualTo(nonce);
        assertThat(response.getHeader("Content-Security-Policy")).isEqualTo(
                "script-src 'self' 'nonce-" + nonce + "'; frame-src 'none'; object-src 'none'; base-uri 'self'");
        assertThat(DhdrWebReplies.applyPagePolicy(request, response, List.of())).isNotEqualTo(nonce);
    }

    @Test
    @DisplayName("should allow frames only from the origins it is given")
    void shouldListFrameOrigins_whenGiven() {
        assertThat(DhdrWebReplies.contentSecurityPolicy("n", List.of("https://a.example", "https://b.example")))
                .contains("frame-src https://a.example https://b.example;");
        assertThat(DhdrWebReplies.contentSecurityPolicy("n", null)).contains("frame-src 'none';");
    }
}
