/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Adapted from SpringWsBusLimitsUnitTest.java.
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.xml.BoundedXmlInputFactory;
import io.github.carlos_emr.carlos.utility.xml.XmlLimitException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.Reader;
import java.io.StringReader;
import javax.xml.stream.XMLStreamException;
import static org.assertj.core.api.Assertions.*;

@Tag("unit")
@Tag("security")
class SoapRequestLimitsUnitTest {
    private static final int LIMIT_BYTES = 64 * 1024 * 1024;
    private static final int FRONT_DOOR_BODY_BYTES = 50 * 1024 * 1024;

    @Test
    void shouldKeepExplicitLimitsAcrossAllPublishedEndpoints() {
        assertThat(SoapRequestGuardInInterceptor.MAX_INBOUND_BODY_BYTES).isEqualTo(LIMIT_BYTES);
        assertThat(SoapRequestBody.MEMORY_LIMIT).isEqualTo(1024 * 1024);
        assertThat(SoapRequestGuardInInterceptor.LAB_RECEIVE_TIMEOUT.toMillis()).isEqualTo(300000L);
        assertThat(SoapEndpoints.services()).hasSize(13);
        assertThat(SoapEndpoints.services().values().stream().filter(type -> !SoapEndpoints.requiresAuthentication(type)))
                .containsExactlyInAnyOrder(LoginWs.class, SystemInfoWs.class);
    }

    @Test
    void shouldRejectCompressedRequestsOnEveryOperationBeforeReading() {
        var servlet = new SoapServlet();
        for (var type : SoapEndpoints.services().values()) {
            var request = new org.springframework.mock.web.MockHttpServletRequest();
            request.setServletPath("/ws/" + SoapEndpoints.serviceName(type));
            request.setRemoteAddr("127.0.0.1");
            request.addHeader("Content-Encoding", "gzip");
            var response = new org.springframework.mock.web.MockHttpServletResponse();
            assertThatCode(() -> servlet.doPost(request, response)).doesNotThrowAnyException();
            assertThat(response.getStatus()).as(type.getName()).isEqualTo(415);
        }
    }

    private static void readEnvelope(Reader xml) throws XMLStreamException {
        try (var reader = BoundedXmlInputFactory.createReader(xml)) {
            while (reader.hasNext()) reader.next();
        }
    }

    private static Reader nested(int depth) {
        StringBuilder xml = new StringBuilder(depth * 8);
        xml.append("<e>".repeat(depth));
        xml.append("</e>".repeat(depth));
        return new StringReader(xml.toString());
    }

    /** A root holding {@code groups} elements of {@code perGroup} empty children each. */
    private static Reader grouped(int groups, int perGroup) {
        StringBuilder xml = new StringBuilder(groups * (perGroup * 4 + 8) + 8);
        xml.append("<r>");
        String children = "<a/>".repeat(perGroup);
        for (int i = 0; i < groups; i++) {
            xml.append("<g>").append(children).append("</g>");
        }
        xml.append("</r>");
        return new StringReader(xml.toString());
    }

    /** Streams {@code <r>xxx...</r>} with {@code textChars} characters of text, without holding it in memory. */
    private static Reader textDocument(long textChars) {
        String head = "<r>";
        String tail = "</r>";
        long total = head.length() + textChars + tail.length();
        return new Reader() {
            private long position;

            @Override
            public int read(char[] buffer, int offset, int length) {
                if (position >= total) {
                    return -1;
                }
                int count = 0;
                while (count < length && position < total) {
                    char next;
                    if (position < head.length()) {
                        next = head.charAt((int) position);
                    } else if (position < head.length() + textChars) {
                        next = 'x';
                    } else {
                        next = tail.charAt((int) (position - head.length() - textChars));
                    }
                    buffer[offset + count++] = next;
                    position++;
                }
                return count;
            }

            @Override
            public void close() {
                // nothing to release
            }
        };
    }

    @Test
    @DisplayName("should reject a document nested deeper than 100 elements and accept one at 100")
    void shouldRejectDocument_whenNestedBeyondDepthLimit() {
        assertThatCode(() -> readEnvelope(nested(99))).doesNotThrowAnyException();
        assertThatCode(() -> readEnvelope(nested(100))).doesNotThrowAnyException();
        assertThatThrownBy(() -> readEnvelope(nested(101))).isInstanceOf(XmlLimitException.class);
    }

    @Test
    @DisplayName("should reject an element with more than 10000 children and accept one with 10000")
    void shouldRejectDocument_whenChildrenExceedLimit() {
        assertThatCode(() -> readEnvelope(grouped(1, 9_999))).doesNotThrowAnyException();
        assertThatCode(() -> readEnvelope(grouped(1, 10_000))).doesNotThrowAnyException();
        assertThatThrownBy(() -> readEnvelope(grouped(1, 10_001))).isInstanceOf(XmlLimitException.class);
    }

    @Test
    @DisplayName("should reject a document of more than 50000 elements and accept one just under")
    void shouldRejectDocument_whenElementCountExceedsLimit() {
        // 5 x 9,000 + 6 = 45,006 elements; 6 x 9,000 + 7 = 54,007 elements.
        assertThatCode(() -> readEnvelope(grouped(5, 9_000))).doesNotThrowAnyException();
        assertThatThrownBy(() -> readEnvelope(grouped(6, 9_000))).isInstanceOf(XmlLimitException.class);
    }

    @Test
    @DisplayName("should accept a document as large as the front door admits")
    void shouldAcceptDocument_atFrontDoorBodyLimit() {
        assertThatCode(() -> readEnvelope(textDocument(FRONT_DOOR_BODY_BYTES))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should reject a document longer than 64 MiB of characters")
    void shouldRejectDocument_whenLargerThanCharacterLimit() {
        assertThatThrownBy(() -> readEnvelope(textDocument(LIMIT_BYTES + 1L)))
                .isInstanceOf(XmlLimitException.class);
    }

    @Test
    void shouldEnforceProductionBoundaries_beforeDispatch() throws Exception {
        var servlet = new SoapServlet();
        for (int delta : new int[]{-1, 0, 1}) {
            String attributes = java.util.stream.IntStream.range(0, 500 + delta)
                    .mapToObj(i -> " a" + i + "=''").collect(java.util.stream.Collectors.joining());
            String group = "<g>" + "<a/>".repeat(10_000) + "</g>";
            for (String xml : java.util.List.of(
                    "<r" + attributes + "/>",
                    "<r xmlns:p='" + "x".repeat(65_536 + delta) + "'/>",
                    "<r a='" + "x".repeat(65_536 + delta) + "'/>",
                    "<r>" + group.repeat(4) + "<g>" + "<a/>".repeat(9994 + delta) + "</g></r>",
                    "<r>" + "<a/>".repeat(10_000 + delta) + "</r>",
                    "<r>".repeat(100 + delta) + "</r>".repeat(100 + delta))) {
                byte[] bytes = xml.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                if (delta <= 0) {
                    try (var reader = SoapServlet.envelopeReader(new java.io.ByteArrayInputStream(bytes), null)) {
                        while (reader.hasNext()) reader.next();
                    }
                } else {
                    // No dispatcher is initialized, so dispatch would itself fail this test.
                    // LabUpload permits these synthetic messages through its transport limit.
                    var request = new org.springframework.mock.web.MockHttpServletRequest("POST", "/ws/LabUploadService");
                    request.setServletPath("/ws/LabUploadService");
                    request.setContentType("text/xml");
                    request.setContent(bytes);
                    var response = new org.springframework.mock.web.MockHttpServletResponse();
                    servlet.doPost(request, response);
                    assertThat(response.getStatus()).isEqualTo(500);
                    assertThat(response.getContentAsString()).contains("Client", "Problems creating SAAJ object model")
                            .doesNotContain("JAXP");
                }
            }
        }
    }

    @Test
    void shouldCountMarkup_atDecodedDocumentBoundary() throws XMLStreamException {
        readEnvelope(textDocument(LIMIT_BYTES - 8L));
        readEnvelope(textDocument(LIMIT_BYTES - 7L));
        assertThatThrownBy(() -> readEnvelope(textDocument(LIMIT_BYTES - 6L))).isInstanceOf(XmlLimitException.class);
    }
}
