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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import javax.xml.stream.XMLStreamException;

import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.UnmarshalException;
import jakarta.xml.bind.annotation.XmlRootElement;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.http.MockHttpOutputMessage;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.DrugXmlContextResolver;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestInternalServerErrorException;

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

    private static final ParameterizedTypeReference<List<DrugTo1>> DRUGS = new ParameterizedTypeReference<>() { };

    @XmlRootElement
    public static class Item {
        public String value;
    }

    private Object readList(ParameterizedTypeReference<?> list, MediaType media, byte[] xml) {
        return readList(list, media, new ByteArrayInputStream(xml));
    }

    private Object readList(ParameterizedTypeReference<?> list, MediaType media, InputStream xml) {
        return provider.readStream(List.class, list.getType(), media, xml);
    }

    @Test
    void shouldRoundTripStandaloneXml_whenThereIsNoServletRequest() throws Exception {
        var input = new MockHttpInputMessage("<item><value>café</value></item>".getBytes(StandardCharsets.UTF_8));
        Item item = (Item) provider.read(Item.class, input);
        assertThat(item.value).isEqualTo("café");

        for (MediaType requested : List.of(MediaType.ALL, MediaType.parseMediaType("application/*"))) {
            var response = new MockHttpOutputMessage();
            provider.write(item, requested, response);
            assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_XML);
            assertThat(response.getBodyAsString(StandardCharsets.UTF_8)).contains("<value>café</value>");
        }
        var fallback = new MockHttpOutputMessage();
        provider.write(item, null, null, fallback);
        assertThat(fallback.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_XML);
        assertThat(fallback.getBodyAsString(StandardCharsets.UTF_8)).contains("<value>café</value>");
    }

    @Test
    void shouldReturnSafe400Json_whenSpringSkipsConversionForAnEmptyXmlBody() {
        var empty = new MockHttpInputMessage(new byte[0]);
        empty.getHeaders().setContentType(MediaType.APPLICATION_XML);
        assertThatThrownBy(() -> provider.handleEmptyBody(null, empty, null, Item.class, CompatibilityJaxbProvider.class))
                .isInstanceOfSatisfying(RestBadRequestException.class, failure -> {
                    assertThat(failure.getStatus()).isEqualTo(400);
                    var response = failure.getResponse();
                    assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
                    assertThat((String) response.getBody()).contains("VALIDATION_ERROR", "Malformed XML request payload.");
                });
    }

    @Test
    void shouldDeclineUnboundListElementsButAcceptDeclaredXmlElements() {
        var parameter = List.class.getTypeParameters()[0];
        assertThat(provider.canRead(parameter, List.class, MediaType.APPLICATION_XML)).isFalse();
        assertThat(provider.canRead(parameter, null, MediaType.APPLICATION_XML)).isFalse();
        assertThat(provider.canWrite(parameter, null, MediaType.APPLICATION_XML)).isFalse();
        assertThat(provider.canWrite(DRUGS.getType(), null, MediaType.APPLICATION_XML)).isTrue();
    }

    @Test
    void shouldRejectInvalidContextConfiguration_whenThereAreBindingsToInitialize() {
        provider.setSingleJaxbContext(true);
        provider.setContextProperties(Map.of("unsupported.binding.property", true));
        provider.initialize(List.of());
        provider.setExtraClass(List.of(Item.class));
        assertThatThrownBy(() -> provider.initialize(List.of()))
                .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(JAXBException.class);
    }

    @Test
    void shouldLimitApplicationWildcardToXmlReadersAndWriters() {
        assertThat(provider.getSupportedMediaTypes()).containsExactly(
                MediaType.APPLICATION_XML, MediaType.TEXT_XML, MediaType.parseMediaType("application/*+xml"));
        assertThat(provider.canRead(Item.class, null)).isTrue();
        assertThat(provider.canRead(Item.class, Item.class, MediaType.TEXT_XML)).isTrue();
        var vendorXml = MediaType.parseMediaType("application/vnd.carlos.rx+XML;charset=UTF-8");
        assertThat(provider.canRead(Item.class, Item.class, vendorXml)).isTrue();
        assertThat(provider.canWrite(Item.class, Item.class, vendorXml)).isTrue();
        for (String type : List.of("application/json", "application/vnd.carlos.rx+json",
                "application/octet-stream", "application/pdf", "application/nonxml", "text/example+xml")) {
            var media = MediaType.parseMediaType(type);
            assertThat(provider.canRead(Item.class, Item.class, media)).as(type).isFalse();
            assertThat(provider.canWrite(Item.class, Item.class, media)).as(type).isFalse();
        }
    }

    @Test
    void shouldWriteExplicitJaxbRootsForVendorXmlOnly() {
        var xml = MediaType.parseMediaType("application/vnd.carlos+XML");
        var type = jakarta.xml.bind.JAXBElement.class;
        assertThat(provider.canWrite(type, type, xml)).isTrue();
        assertThat(provider.canWrite(type, type, MediaType.APPLICATION_JSON)).isFalse();
        assertThat(provider.canWrite(Object.class, Object.class, xml)).isFalse();
        var root = new jakarta.xml.bind.JAXBElement<>(new javax.xml.namespace.QName("result"), String.class, "a & b");
        var bytes = new ByteArrayOutputStream();
        provider.writeStream(root, type, type, xml, bytes);
        assertThat(bytes.toString(java.nio.charset.StandardCharsets.UTF_8)).contains("<result>a &amp; b</result>");
    }

    @Test
    void shouldUseResolverOrFallBackToLocalBindings_whenReadingXml() throws Exception {
        var resolver = new DrugXmlContextResolver();
        provider.setContextResolver(resolver);
        var shared = resolver.getContext(DrugTo1.class);
        assertThat(provider.getJAXBContext(DrugTo1.class)).isSameAs(shared);
        assertThat(provider.getJAXBContext(Item.class)).isNotSameAs(shared);
    }

    @Test
    void shouldRejectAndCloseInput_ifTheParserUnexpectedlyReportsADoctype() throws Exception {
        var xml = org.mockito.Mockito.mock(BoundedXmlInputFactory.ReaderHandle.class);
        org.mockito.Mockito.when(xml.hasNext()).thenReturn(true);
        org.mockito.Mockito.when(xml.next()).thenReturn(javax.xml.stream.XMLStreamConstants.DTD);
        try (var factory = org.mockito.Mockito.mockStatic(BoundedXmlInputFactory.class);
             var input = InputStream.nullInputStream()) {
            factory.when(() -> BoundedXmlInputFactory.createReader(input, null, XmlLimits.DEFAULT)).thenReturn(xml);
            assertThatThrownBy(() -> readList(DRUGS, MediaType.APPLICATION_XML, input))
                    .isInstanceOf(RestBadRequestException.class);
            org.mockito.Mockito.verify(xml).close();
        }
    }

    @Test
    void shouldKeepListItemsInOrder_whenSeparatedByXmlWhitespace() {
        var items = new ParameterizedTypeReference<List<Item>>() { };
        String xml = "<items><item><value>first</value></item>\n  <item><value>second</value></item></items>";
        var result = (List<?>) readList(items, MediaType.APPLICATION_XML, xml.getBytes(StandardCharsets.UTF_8));
        assertThat(result).extracting(Item.class::cast).extracting(item -> item.value)
                .containsExactly("first", "second");
    }

    @Test
    void shouldRejectNilAndStrayText_whenReadingXmlLists() {
        var items = new ParameterizedTypeReference<List<Item>>() { };
        String start = "<items xmlns:xsi='http://www.w3.org/2001/XMLSchema-instance'>";
        String valid = start + "<item xsi:nil='false'/><!--split--> <item xsi:nil='0'/></items>";
        assertThat((List<?>) readList(items, MediaType.APPLICATION_XML, valid.getBytes(StandardCharsets.UTF_8)))
                .hasSize(2);
        for (String invalid : List.of("<item xsi:nil='true'/>", "<item/>stray", "<item/><![CDATA[stray]]>")) {
            byte[] input = (start + invalid + "</items>").getBytes(StandardCharsets.UTF_8);
            assertThatThrownBy(() -> readList(items, MediaType.APPLICATION_XML, input))
                    .isInstanceOf(RestBadRequestException.class);
        }
    }

    @Test
    void shouldAcceptOnlyListsWithKnownXmlItemTypes() {
        var media = MediaType.APPLICATION_XML;
        assertThat(provider.canRead(DRUGS.getType(), null, media)).isTrue();
        assertThat(provider.canRead(List.class, null, media)).isFalse();
        assertThat(provider.canRead(new ParameterizedTypeReference<List<?>>() { }.getType(), null, media)).isFalse();
        assertThat(provider.canRead(new ParameterizedTypeReference<List<String>>() { }.getType(), null, media)).isFalse();
        assertThat(provider.canRead(DrugTo1[].class, null, media)).isFalse();
    }

    @Test
    void shouldRoundTripDrugListWithAnExplicitCharset() {
        provider.setMarshallerProperties(Map.of(jakarta.xml.bind.Marshaller.JAXB_FORMATTED_OUTPUT, true));
        var drug = new DrugTo1();
        drug.setBrandName("Synthétique");
        var media = MediaType.parseMediaType("application/xml;charset=ISO-8859-1");
        var bytes = new ByteArrayOutputStream();
        provider.writeStream(List.of(drug), List.class, DRUGS.getType(), media, bytes);
        var drugs = (List<?>) readList(DRUGS, media, bytes.toByteArray());
        assertThat(drugs).singleElement().isInstanceOfSatisfying(DrugTo1.class,
                item -> assertThat(item.getBrandName()).isEqualTo("Synthétique"));
    }

    @Test
    void shouldFailBeforeWritingXmlWhenResponseCharsetIsUnsupported() {
        var output = new ByteArrayOutputStream();
        assertThatThrownBy(() -> provider.writeStream(new Item(), Item.class, Item.class, "unknown-charset", output))
                .isInstanceOf(RestInternalServerErrorException.class);
        assertThat(output.size()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ISO-8859-1", "ISO8859_1", "windows-1252", "US-ASCII", "UTF-16", "UTF-8"})
    void shouldRoundTripSupplementaryCharactersInDemographicResponses(String charset) throws Exception {
        var media = MediaType.parseMediaType("application/xml;charset=" + charset);
        var patient = new DemographicTo1();
        patient.setLastName("𠮷田 & García");
        var bytes = new ByteArrayOutputStream();
        provider.writeStream(patient, DemographicTo1.class, DemographicTo1.class, media, bytes);
        var reader = provider.getJAXBContext(DemographicTo1.class).createUnmarshaller();
        var decoded = (DemographicTo1) reader.unmarshal(new ByteArrayInputStream(bytes.toByteArray()));
        assertThat(decoded.getLastName()).isEqualTo(patient.getLastName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"windows-1252", "ISO-8859-15"})
    void shouldPreserveSupplementaryCharactersInXmlListsAndLegacyProfiles(String charset) {
        var media = MediaType.parseMediaType("application/xml;charset=" + charset);
        var drug = new DrugTo1();
        drug.setBrandName("Synthétique 𠮷");
        drug.setInstructions("First\rSecond\r\nThird\n");
        var bytes = new ByteArrayOutputStream();
        XmlWireProfile.bind(XmlWireProfile.MOXY_LEGACY).run(() -> provider.writeStream(
                List.of(drug), List.class, DRUGS.getType(), media, bytes));
        var drugs = (List<?>) readList(DRUGS, media, bytes.toByteArray());
        assertThat(drugs).singleElement().isInstanceOfSatisfying(DrugTo1.class, item -> {
            assertThat(item.getBrandName()).isEqualTo(drug.getBrandName());
            assertThat(item.getInstructions()).isEqualTo(drug.getInstructions());
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTF-32", "utf32", "UTF_32"})
    void shouldReadBothByteOrdersWithOrWithoutBomForGenericUtf32(String charset) {
        var media = MediaType.parseMediaType("application/xml;charset=" + charset);
        String xml = "<?xml version='1.0' encoding='UTF-32'?>"
                + "<drugs><drug><brandName>Hôpital</brandName></drug></drugs>";
        for (var order : List.of(StandardCharsets.UTF_32BE, StandardCharsets.UTF_32LE)) {
            for (String body : List.of("\uFEFF" + xml, xml)) {
                var drugs = (List<?>) readList(DRUGS, media, body.getBytes(order));
                assertThat(drugs).as(order.name()).singleElement().isInstanceOfSatisfying(DrugTo1.class,
                        item -> assertThat(item.getBrandName()).isEqualTo("Hôpital"));
            }
        }
    }

    @Test
    void shouldReportARequestErrorWhenTheUtf32StreamFailsBeforeItsFirstByte() throws Exception {
        var media = MediaType.parseMediaType("application/xml;charset=UTF-32");
        var closed = InputStream.nullInputStream();
        closed.close();
        assertThatThrownBy(() -> readList(DRUGS, media, closed)).isInstanceOf(RestBadRequestException.class);
    }

    @Test
    void shouldReturnSafe400_whenDetectedEncodingContradictsTheXmlDeclaration() {
        String xml = "\ufeff<?xml version='1.0' encoding='UTF-8'?><drugs><drug/></drugs>";
        byte[] bytes = xml.getBytes(StandardCharsets.UTF_16BE);
        assertThatThrownBy(() -> readList(DRUGS, MediaType.APPLICATION_XML, bytes))
                .isInstanceOfSatisfying(RestBadRequestException.class, failure -> {
                    assertThat(failure.getStatus()).isEqualTo(400);
                    assertThat((String) failure.getResponse().getBody()).contains("Malformed XML request payload.")
                            .doesNotContain("Inconsistent XML encoding", "UTF-8", "UTF-16", "XMLStreamException");
                });
    }

    @Test
    void shouldReturnSafe400_whenTheDocumentIsXml11() {
        byte[] bytes = "<?xml version='1.1' encoding='UTF-8'?><drugs><drug/></drugs>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> readList(DRUGS, MediaType.APPLICATION_XML, bytes))
                .isInstanceOfSatisfying(RestBadRequestException.class, failure -> {
                    assertThat(failure.getStatus()).isEqualTo(400);
                    assertThat((String) failure.getResponse().getBody()).contains("Malformed XML request payload.")
                            .doesNotContain("Unsupported XML version", "XMLStreamException");
                });
    }

    @Test
    void shouldRejectUtf8WhenTheHeaderDeclaresUtf32() {
        var media = MediaType.parseMediaType("application/xml;charset=UTF-32");
        byte[] xml = "<drugs><drug/></drugs>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> readList(DRUGS, media, xml)).isInstanceOf(RestBadRequestException.class);
    }

    @Test
    void shouldRejectOtherBoundRootsInAList_whenSharingTheSessionContext() {
        provider.setSingleJaxbContext(true);
        provider.setExtraClass(List.of(Item.class, DrugTo1.class));
        provider.initialize(List.of());
        var media = MediaType.APPLICATION_XML;
        var bytes = new ByteArrayOutputStream();
        provider.writeStream(new Item[]{new Item()}, Item[].class, Item[].class, media, bytes);
        assertThat(bytes.toString(java.nio.charset.StandardCharsets.UTF_8)).startsWith("<items>");
        assertThat((List<?>) readList(new ParameterizedTypeReference<List<Item>>() { }, media, bytes.toByteArray())).hasSize(1);
        assertThatThrownBy(() -> readList(DRUGS, media, bytes.toByteArray())).isInstanceOf(RestBadRequestException.class);
    }

    @Test
    @DisplayName("should return safe 400 JSON body and redacted log on read JAXBException")
    void shouldReturnSafe400Json_whenReadJaxbExceptionOccurs() {
        UnmarshalException failure = new UnmarshalException(
                "unexpected element (uri:\"\", local:\"evil\"). Expected elements are <{}demographic>,<{}tickler>");

        try (LogCapture capture = LogCapture.forLogger(CompatibilityJaxbProvider.class)) {
            assertThatThrownBy(() -> { throw provider.buildXmlFailure(failure, true); })
                    .isInstanceOf(RestBadRequestException.class)
                    .satisfies(ex -> {
                        ResponseEntity<?> response = ((RestBadRequestException) ex).getResponse();
                        assertThat(response.getStatusCode().value()).isEqualTo(400);
                        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
                        assertThat(response.getBody()).isInstanceOf(String.class);
                        String body = (String) response.getBody();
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
    @DisplayName("should preserve HTTP 413 when JAXBException links ElementDepthLimit")
    void shouldPreserve413_whenReadJaxbWrapsElementDepthLimit() {
        JAXBException failure = new JAXBException("failed", new XmlLimitException("XML element depth exceeded"));

        assertThatThrownBy(() -> { throw provider.buildXmlFailure(failure, true); })
                .isInstanceOf(RestHttpException.class)
                .satisfies(ex -> {
                    ResponseEntity<?> response = ((RestHttpException) ex).getResponse();
                    assertThat(response.getStatusCode().value()).isEqualTo(413);
                    assertThat((String) response.getBody()).contains("\"code\":\"PAYLOAD_TOO_LARGE\"");
                });
    }

    @Test
    void shouldPreserve413_whenAnyXmlLimitIsExceededDuringBinding() {
        // Isolate each control. A root, two items and their children exactly fill five elements.
        var limits = new XmlLimits(3, 2, 5, 2, 4, 4, 128);
        var bounded = new CompatibilityJaxbProvider(limits);
        ParameterizedTypeReference<List<Item>> items = new ParameterizedTypeReference<>() { };
        for (int delta : List.of(-1, 0, 1)) {
            String value = "x".repeat(4 + delta);
            String pair = "<item><value/></item>";
            for (String xml : List.of(
                    "<items><item>" + "<value>".repeat(1 + delta) + "</value>".repeat(1 + delta) + "</item></items>",
                    "<items>" + "<item/>".repeat(2 + delta) + "</items>",
                    "<items>" + pair + "<item>" + "<value/>".repeat(1 + delta) + "</item></items>",
                    "<items a='1'" + (delta >= 0 ? " b='2'" : "") + (delta > 0 ? " c='3'" : "") + "/>",
                    "<items><item a='" + value + "'/></items>",
                    "<items xmlns:p='" + value + "'/>",
                    "<items><item><value>" + value + "</value></item></items>",
                    "<items/>" + " ".repeat(120 + delta))) {
                var input = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
                java.util.function.Supplier<Object> read = () -> bounded.readStream(
                        List.class, items.getType(), MediaType.APPLICATION_XML, input);
                if (delta <= 0) {
                    assertThat(read.get()).as(xml).isInstanceOf(List.class);
                } else {
                    assertThatThrownBy(read::get).as(xml).isInstanceOfSatisfying(RestHttpException.class, failure -> {
                        assertThat(failure.getStatus()).isEqualTo(413);
                        assertThat((String) failure.getResponse().getBody()).contains("PAYLOAD_TOO_LARGE")
                                .doesNotContain("JAXP", "limit (", xml);
                    });
                }
            }
        }
    }

    @Test
    void shouldWalkCausesSafely_whenParserExceptionsAreDeeplyNested() {
        Exception limit = new XmlLimitException("XML element count exceeded");
        Exception syntax = new XMLStreamException("Unexpected character");
        for (int i = 0; i < 15; i++) {
            limit = new IOException(limit);
            syntax = new IOException(syntax);
        }
        assertThat(provider.buildXmlFailure(limit, true).getStatus()).isEqualTo(413);
        assertThat(provider.buildXmlFailure(new JAXBException("parse failed", syntax), true))
                .isInstanceOf(RestBadRequestException.class);
    }

    @Test
    void shouldReturn400_whenParserMessagesAreNotTypedLimits() {
        assertThat(provider.buildXmlFailure(new XMLStreamException("Maximum Number of words"), true))
                .isInstanceOf(RestBadRequestException.class);
        // Null message XMLStreamException maps to safe 400
        assertThatThrownBy(() -> { throw provider.buildXmlFailure(new XMLStreamException((String) null), true); })
                .isInstanceOf(RestBadRequestException.class)
                .satisfies(ex -> assertThat(((RestBadRequestException) ex).getStatus()).isEqualTo(400));
    }

    @Test
    @DisplayName("should return safe 400 JSON body on read XMLStreamException syntax error")
    void shouldReturnSafe400Json_whenReadXmlStreamSyntaxErrorOccurs() {
        XMLStreamException failure = new XMLStreamException("com.ctc.wstx.exc.WstxParsingException: Unexpected EOF");

        assertThatThrownBy(() -> { throw provider.buildXmlFailure(failure, true); })
                .isInstanceOf(RestBadRequestException.class)
                .satisfies(ex -> {
                    ResponseEntity<?> response = ((RestBadRequestException) ex).getResponse();
                    assertThat(response.getStatusCode().value()).isEqualTo(400);
                    String body = (String) response.getBody();
                    assertThat(body)
                            .contains("\"code\":\"VALIDATION_ERROR\"")
                            .doesNotContain("Wstx")
                            .doesNotContain("EOF");
                });
    }

    @Test
    @DisplayName("should return safe 500 JSON body on marshalling JAXBException or XMLStreamException")
    void shouldReturnSafe500Json_whenWriteFailureOccurs() {
        assertThatThrownBy(() -> { throw provider.buildXmlFailure(new JAXBException("internal marshaller state"), false); })
                .isInstanceOf(RestInternalServerErrorException.class)
                .satisfies(ex -> {
                    ResponseEntity<?> response = ((RestInternalServerErrorException) ex).getResponse();
                    assertThat(response.getStatusCode().value()).isEqualTo(500);
                    String body = (String) response.getBody();
                    assertThat(body)
                            .contains("\"code\":\"INTERNAL_ERROR\"")
                            .doesNotContain("internal marshaller state");
                });

        assertThatThrownBy(() -> { throw provider.buildXmlFailure(new XMLStreamException("write stream failed"), false); })
                .isInstanceOf(RestInternalServerErrorException.class)
                .satisfies(ex -> {
                    ResponseEntity<?> response = ((RestInternalServerErrorException) ex).getResponse();
                    assertThat(response.getStatusCode().value()).isEqualTo(500);
                    assertThat((String) response.getBody()).contains("\"code\":\"INTERNAL_ERROR\"");
                });
    }
}
