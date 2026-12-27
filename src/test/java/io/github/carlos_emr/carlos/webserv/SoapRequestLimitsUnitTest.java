/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Adapted from SpringWsBusLimitsUnitTest.java.
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.xml.BoundedXmlInputFactory;
import com.ctc.wstx.api.WstxInputProperties;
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
        var factory = BoundedXmlInputFactory.create();
        assertThat(factory.getProperty(WstxInputProperties.P_MAX_ATTRIBUTES_PER_ELEMENT)).isEqualTo(500);
        assertThat(factory.getProperty(WstxInputProperties.P_MAX_ATTRIBUTE_SIZE)).isEqualTo(65536);
        assertThat(factory.getProperty(WstxInputProperties.P_MAX_TEXT_LENGTH)).isEqualTo((long) LIMIT_BYTES);
        assertThat(factory.getProperty(WstxInputProperties.P_MAX_CHARACTERS)).isEqualTo((long) LIMIT_BYTES);
        assertThat(SoapRequestGuardInInterceptor.MAX_INBOUND_BODY_BYTES).isEqualTo(LIMIT_BYTES);
        assertThat(SoapRequestBody.MEMORY_LIMIT).isEqualTo(1024 * 1024);
        assertThat(SoapRequestGuardInInterceptor.LAB_RECEIVE_TIMEOUT.toMillis()).isEqualTo(300000L);
        assertThat(MetroEndpoints.services()).hasSize(13);
        assertThat(MetroEndpoints.services().values().stream().filter(type -> !MetroEndpoints.requiresAuthentication(type)))
                .containsExactlyInAnyOrder(LoginWs.class, SystemInfoWs.class);
    }

    @Test
    void shouldRejectCompressedRequestsOnEveryOperationBeforeReading() {
        var servlet = new MetroSoapServlet();
        for (var type : MetroEndpoints.services().values()) {
            var request = new org.springframework.mock.web.MockHttpServletRequest();
            request.setServletPath("/ws/" + MetroEndpoints.serviceName(type));
            request.setRemoteAddr("127.0.0.1");
            request.addHeader("Content-Encoding", "gzip");
            var response = new org.springframework.mock.web.MockHttpServletResponse();
            assertThatCode(() -> servlet.doPost(request, response)).doesNotThrowAnyException();
            assertThat(response.getStatus()).as(type.getName()).isEqualTo(415);
        }
    }

    private static void readEnvelope(Reader xml) throws XMLStreamException {
        var reader = BoundedXmlInputFactory.create().createXMLStreamReader(xml);
        try {
            while (reader.hasNext()) reader.next();
        } finally {
            reader.close();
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
        assertThatCode(() -> readEnvelope(nested(100))).doesNotThrowAnyException();
        assertThatThrownBy(() -> readEnvelope(nested(101))).isInstanceOf(XMLStreamException.class);
    }

    @Test
    @DisplayName("should reject an element with more than 10000 children and accept one with 10000")
    void shouldRejectDocument_whenChildrenExceedLimit() {
        assertThatCode(() -> readEnvelope(grouped(1, 10_000))).doesNotThrowAnyException();
        assertThatThrownBy(() -> readEnvelope(grouped(1, 10_001))).isInstanceOf(XMLStreamException.class);
    }

    @Test
    @DisplayName("should reject a document of more than 50000 elements and accept one just under")
    void shouldRejectDocument_whenElementCountExceedsLimit() {
        // 5 x 9,000 + 6 = 45,006 elements; 6 x 9,000 + 7 = 54,007 elements.
        assertThatCode(() -> readEnvelope(grouped(5, 9_000))).doesNotThrowAnyException();
        assertThatThrownBy(() -> readEnvelope(grouped(6, 9_000))).isInstanceOf(XMLStreamException.class);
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
                .isInstanceOf(XMLStreamException.class);
    }
}
