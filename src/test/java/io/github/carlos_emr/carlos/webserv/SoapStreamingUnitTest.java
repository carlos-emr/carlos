/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DocumentTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.PrescriptionTransfer;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.MimeHeaders;
import org.codehaus.stax2.util.StreamWriterDelegate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.xml.namespace.QName;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.StringWriter;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Bulk results must start reaching the response before JAXB reads the last row. */
@Tag("unit")
class SoapStreamingUnitTest {
    private static final String NAMESPACE = "http://ws.oscarehr.org/";

    @Test
    void shouldBatchUtf8Writes_toTheServletStream() throws Exception {
        var sink = new ByteArrayOutputStream() {
            int writes;
            @Override public void write(int value) {
                writes++;
                super.write(value);
            }
            @Override public void write(byte[] bytes, int offset, int length) {
                writes++;
                super.write(bytes, offset, length);
            }
        };
        var writer = new SoapTextWriter(sink, "UTF-8");
        writer.writeStartElement("fileContents");
        String chunk = "A".repeat(8192);
        for (int i = 0; i < 128; i++) writer.writeCharacters(chunk);
        writer.writeEndElement();
        writer.flush();
        assertThat(sink.size()).isEqualTo(1_048_576 + "<fileContents></fileContents>".length());
        assertThat(sink.writes).isLessThan(1024);
    }

    @Test
    void shouldKeepInlineFileContents_whenUsingTheLegacyJaxbProvider() throws Exception {
        var document = new DocumentTransfer();
        document.setStatus('A');
        document.setFileContents(new byte[]{1, 2, 3});
        var context = JAXBContext.newInstance(new Class<?>[]{DocumentTransfer.class},
                Map.of(JAXBContext.JAXB_CONTEXT_FACTORY, "org.eclipse.persistence.jaxb.JAXBContextFactory"));
        var marshaller = context.createMarshaller();
        marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
        var xml = new StringWriter();
        var writer = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(xml);
        SoapOperations.writeReturn(writer, marshaller, DocumentTransfer.class, document);
        writer.flush();
        assertThat(xml.toString()).contains("<fileContents>AQID</fileContents>");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 6144, 6145, 65537})
    void shouldWriteLargeDocuments_inBoundedBase64Chunks(int size) throws Exception {
        var file = new byte[size];
        new java.util.Random(42).nextBytes(file);
        var document = new DocumentTransfer();
        document.setStatus('A');
        document.setFileContents(file);
        var xml = new StringWriter();
        var writer = new StreamWriterDelegate(XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(xml)) {
            @Override public void writeCharacters(String text) throws XMLStreamException {
                assertThat(text.length()).isLessThanOrEqualTo(8192);
                super.writeCharacters(text);
            }

            @Override public void writeCharacters(char[] chars, int start, int length) throws XMLStreamException {
                assertThat(length).isLessThanOrEqualTo(8192);
                super.writeCharacters(chars, start, length);
            }
        };
        var marshaller = JAXBContext.newInstance(DocumentTransfer.class).createMarshaller();
        marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
        SoapOperations.writeReturn(writer, marshaller, DocumentTransfer.class, document);
        writer.flush();
        assertThat(xml.toString()).contains("<fileContents>" + Base64.getEncoder().encodeToString(file) + "</fileContents>");
    }

    @ParameterizedTest
    @EnumSource(XmlWireProfile.class)
    void shouldStreamInlineDocuments_withEachXmlWireProfile(XmlWireProfile profile) throws Exception {
        var response = new MockHttpServletResponse();
        var service = mock(DocumentWs.class);
        var first = new DocumentTransfer();
        first.setFileContents(new byte[32768]);
        first.setStatus('A');
        var last = mock(DocumentTransfer.class);
        when(last.getStatus()).thenReturn('A');
        when(last.getFileContents()).thenAnswer(call -> {
            assertThat(response.getContentAsByteArray().length).isGreaterThan(32768);
            return new byte[]{1, 2, 3};
        });
        when(service.getDocumentsByDemographicIdAfter(null, null)).thenReturn(new DocumentTransfer[]{first, last});
        stream(DocumentWs.class, service, "getDocumentsByDemographicIdAfter", profile, response);
        assertThat(response.getContentAsString()).contains("<fileContents>AQID</fileContents>");
    }

    @ParameterizedTest
    @EnumSource(XmlWireProfile.class)
    void shouldStreamBulkPrescriptions_withEachXmlWireProfile(XmlWireProfile profile) throws Exception {
        var response = new MockHttpServletResponse();
        var service = mock(PrescriptionWs.class);
        var first = new PrescriptionTransfer();
        first.setTextView("x".repeat(32768));
        var last = mock(PrescriptionTransfer.class);
        when(last.getTextView()).thenAnswer(call -> {
            assertThat(response.getContentAsByteArray().length).isGreaterThan(16384);
            return "last";
        });
        when(service.getPrescriptionsByDemographicIdAfter(null, null)).thenReturn(new PrescriptionTransfer[]{first, last});
        stream(PrescriptionWs.class, service, "getPrescriptionsByDemographicIdAfter", profile, response);
        assertThat(response.getContentAsString()).contains("<textView>last</textView>");
    }

    @ParameterizedTest
    @EnumSource(XmlWireProfile.class)
    void shouldPreserveValidTextAndReplaceIllegalControls_whenClientsParsePrescriptionText(XmlWireProfile profile) throws Exception {
        var response = new MockHttpServletResponse();
        var service = mock(PrescriptionWs.class);
        var prescription = new PrescriptionTransfer();
        String text = "one\rtwo\r\nthree\nfour\t& <five> 😎\r";
        prescription.setTextView(text + "A" + (char) 11 + "B" + (char) 0 + "C");
        when(service.getPrescriptionsByDemographicIdAfter(null, null)).thenReturn(new PrescriptionTransfer[]{prescription});
        stream(PrescriptionWs.class, service, "getPrescriptionsByDemographicIdAfter", profile, response);

        var headers = new MimeHeaders();
        headers.setHeader("Content-Type", response.getContentType());
        var message = MessageFactory.newInstance().createMessage(headers, new ByteArrayInputStream(response.getContentAsByteArray()));
        assertThat(message.getSOAPBody().getElementsByTagName("textView").item(0).getTextContent()).isEqualTo(text + "A B C");
    }

    private static void stream(Class<?> type, Object bean, String name, XmlWireProfile profile,
                               MockHttpServletResponse response) throws Exception {
        var request = new MockHttpServletRequest();
        request.addHeader(XmlWireProfile.HEADER, profile.wireName());
        var context = new SoapRequestContext(request, response);
        context.selectProfile();
        var binding = new SoapOperations(type, bean, NAMESPACE, Set.of(name));
        var body = MessageFactory.newInstance().createMessage().getSOAPBody();
        var operation = body.addBodyElement(new QName(NAMESPACE, name, "ws"));
        SoapRequestContext.bind(context).call(() -> {
            binding.invoke(operation, response);
            return null;
        });
    }
}
