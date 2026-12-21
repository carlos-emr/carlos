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
package io.github.carlos_emr.carlos.utility.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import javax.xml.stream.XMLStreamException;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.UnmarshalException;

import org.apache.cxf.staxutils.DepthExceededStaxException;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.test.logging.LogCapture;

/**
 * Unit tests for {@link CompatibilityJaxbProvider} error redaction and HTTP 413 StAX limit
 * preservation.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@Tag("rest")
@DisplayName("CompatibilityJaxbProvider")
class CompatibilityJaxbProviderUnitTest {

    private final CompatibilityJaxbProvider provider = new CompatibilityJaxbProvider();

    @Test
    @DisplayName("should return safe 400 JSON body and redacted log on read JAXBException")
    void shouldReturnSafe400Json_whenReadJaxbExceptionOccurs() {
        UnmarshalException failure = new UnmarshalException(
                "unexpected element (uri:\"\", local:\"evil\"). Expected elements are <{}demographic>,<{}tickler>");

        try (LogCapture capture = LogCapture.forLogger(CompatibilityJaxbProvider.class)) {
            assertThatThrownBy(() -> provider.handleJAXBException(failure, true))
                    .isInstanceOf(BadRequestException.class)
                    .satisfies(ex -> {
                        Response response = ((BadRequestException) ex).getResponse();
                        assertThat(response.getStatus()).isEqualTo(400);
                        assertThat(response.getMediaType()).isEqualTo(MediaType.APPLICATION_JSON_TYPE);
                        assertThat(response.getEntity()).isInstanceOf(String.class);
                        String body = (String) response.getEntity();
                        assertThat(body)
                                .contains("\"code\":\"VALIDATION_ERROR\"")
                                .doesNotContain("Expected elements")
                                .doesNotContain("demographic")
                                .doesNotContain("JAXBException");
                    });

            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getThrown().getMessage())
                        .contains("UnmarshalException")
                        .doesNotContain("Expected elements")
                        .doesNotContain("demographic");
            });
        }
    }

    @Test
    @DisplayName("should preserve HTTP 413 when JAXBException links DepthExceededStaxException")
    void shouldPreserve413_whenReadJaxbWrapsDepthExceededStaxException() {
        JAXBException failure = new JAXBException("failed", new DepthExceededStaxException());

        assertThatThrownBy(() -> provider.handleJAXBException(failure, true))
                .isInstanceOf(WebApplicationException.class)
                .satisfies(ex -> {
                    Response response = ((WebApplicationException) ex).getResponse();
                    assertThat(response.getStatus()).isEqualTo(413);
                    assertThat((String) response.getEntity()).contains("\"code\":\"PAYLOAD_TOO_LARGE\"");
                });
    }

    @Test
    @DisplayName("should preserve HTTP 413 when XMLStreamException reports any StAX Maximum limit")
    void shouldPreserve413_whenReadXmlStreamExceedsMaximumLimits() {
        for (String limitMessage : new String[]{
                "Maximum Number of Child Elements limit (50000) Exceeded",
                "Maximum Element Depth limit (15) Exceeded",
                "Maximum Attribute Size limit (65536) Exceeded",
                "Maximum Document Characters limit (67108864) Exceeded",
                "Maximum Text Length limit (67108864) Exceeded"
        }) {
            XMLStreamException failure = new XMLStreamException(limitMessage);

            assertThatThrownBy(() -> provider.handleXMLStreamException(failure, true))
                    .isInstanceOf(WebApplicationException.class)
                    .satisfies(ex -> {
                        Response response = ((WebApplicationException) ex).getResponse();
                        assertThat(response.getStatus()).isEqualTo(413);
                        assertThat((String) response.getEntity())
                                .contains("\"code\":\"PAYLOAD_TOO_LARGE\"");
                    });
        }

        // Null message XMLStreamException maps to safe 400
        assertThatThrownBy(() -> provider.handleXMLStreamException(new XMLStreamException((String) null), true))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getResponse().getStatus()).isEqualTo(400));
    }

    @Test
    @DisplayName("should return safe 400 JSON body on read XMLStreamException syntax error")
    void shouldReturnSafe400Json_whenReadXmlStreamSyntaxErrorOccurs() {
        XMLStreamException failure = new XMLStreamException("com.ctc.wstx.exc.WstxParsingException: Unexpected EOF");

        assertThatThrownBy(() -> provider.handleXMLStreamException(failure, true))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> {
                    Response response = ((BadRequestException) ex).getResponse();
                    assertThat(response.getStatus()).isEqualTo(400);
                    String body = (String) response.getEntity();
                    assertThat(body)
                            .contains("\"code\":\"VALIDATION_ERROR\"")
                            .doesNotContain("Wstx")
                            .doesNotContain("EOF");
                });
    }

    @Test
    @DisplayName("should return safe 500 JSON body on marshalling JAXBException or XMLStreamException")
    void shouldReturnSafe500Json_whenWriteFailureOccurs() {
        assertThatThrownBy(() -> provider.handleJAXBException(new JAXBException("internal marshaller state"), false))
                .isInstanceOf(InternalServerErrorException.class)
                .satisfies(ex -> {
                    Response response = ((InternalServerErrorException) ex).getResponse();
                    assertThat(response.getStatus()).isEqualTo(500);
                    String body = (String) response.getEntity();
                    assertThat(body)
                            .contains("\"code\":\"INTERNAL_ERROR\"")
                            .doesNotContain("internal marshaller state");
                });

        assertThatThrownBy(() -> provider.handleXMLStreamException(new XMLStreamException("write stream failed"), false))
                .isInstanceOf(InternalServerErrorException.class)
                .satisfies(ex -> {
                    Response response = ((InternalServerErrorException) ex).getResponse();
                    assertThat(response.getStatus()).isEqualTo(500);
                    assertThat((String) response.getEntity()).contains("\"code\":\"INTERNAL_ERROR\"");
                });
    }
}
