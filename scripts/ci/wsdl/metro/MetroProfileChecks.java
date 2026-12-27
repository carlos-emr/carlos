/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.managers.AppointmentUpdatePage;
import io.github.carlos_emr.carlos.utility.xml.StrictXmlValidationHandler;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentExtTo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DrugTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ScheduleTemplateCodeTransfer;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.UnmarshalException;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.springframework.mock.web.MockHttpServletResponse;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.namespace.QName;
import java.util.Date;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Exercise populated SOAP values on the Metro runtime, separately from the synthetic dispatch replay. */
final class MetroProfileChecks {
    static void verify() throws Exception {
        var context = JAXBContext.newInstance(ScheduleTemplateCodeTransfer.class, DrugTransfer.class, AppointmentExtTo.class);
        for (var profile : XmlWireProfile.values()) {
            var input = new MessageImpl();
            new ExchangeImpl().setInMessage(input);
            if (profile != XmlWireProfile.PUBLISHED) {
                input.put(Message.PROTOCOL_HEADERS, Map.of(XmlWireProfile.HEADER, List.of(profile.wireName())));
            }
            new XmlProfileInInterceptor().handleMessage(input);
            SoapRequestContext.bind(input).call(() -> {
                assertThat(XmlWireProfile.current()).isEqualTo(profile);
                var row = new ScheduleTemplateCodeTransfer();
                row.setCode('A');
                var payload = payload(context, ScheduleTemplateCodeTransfer.class, row);
                var code = payload.getElementsByTagName("code").item(0);
                boolean numeric = profile == XmlWireProfile.GLASSFISH_NUMERIC_CHARACTERS || profile == XmlWireProfile.GLASSFISH_LEGACY;
                assertThat(code.getTextContent()).isEqualTo(numeric ? "65" : "A");
                var reader = context.createUnmarshaller();
                reader.setEventHandler(new StrictXmlValidationHandler());
                var value = reader.unmarshal(payload.getFirstChild(), ScheduleTemplateCodeTransfer.class);
                assertThat(value.getValue().getCode()).isEqualTo('A');
                code.setTextContent(numeric ? "A" : "65");
                assertThatThrownBy(() -> reader.unmarshal(payload.getFirstChild(), ScheduleTemplateCodeTransfer.class))
                        .isInstanceOf(UnmarshalException.class);
                if (profile == XmlWireProfile.PUBLISHED) checkHeaders(input);
                if (profile == XmlWireProfile.GLASSFISH_LEGACY) {
                    var drug = new DrugTransfer();
                    drug.seteTreatmentType("é<&");
                    drug.setUnitName("mg");
                    checkOrder(payload(context, DrugTransfer.class, drug), "eTreatmentType", "unitName");
                }
                if (profile == XmlWireProfile.MOXY_LEGACY) {
                    var appointment = new AppointmentExtTo();
                    appointment.setAppointmentNo(7);
                    appointment.setDemographicNo(42);
                    appointment.setLastName("Synthetic");
                    appointment.sethPhoneExt("é<&");
                    checkOrder(payload(context, AppointmentExtTo.class, appointment), "lastName", "hPhoneExt");
                }
                return null;
            });
            assertThat(SoapRequestContext.servletDispatch()).isFalse();
        }
        System.out.println("Metro profiles: JAXB character round trips, legacy field order and paging headers verified");
    }

    private static <T> Element payload(JAXBContext context, Class<T> type, T value) throws Exception {
        var body = MessageFactory.newInstance().createMessage().getSOAPBody();
        var response = body.addBodyElement(new QName("http://ws.oscarehr.org/", "probeResponse", "op"));
        context.createMarshaller().marshal(new JAXBElement<>(new QName("return"), type, value), response);
        return response;
    }

    private static void checkOrder(Element payload, String first, String second) throws Exception {
        var body = payload.getParentNode();
        assertBefore(payload, first, second);
        MetroSoapHandler.reorder(payload, XmlWireProfile.current());
        var ordered = (Element) body.getFirstChild();
        assertBefore(ordered, second, first);
        assertThat(ordered.getTextContent()).contains("é<&");
    }

    private static void assertBefore(Element response, String first, String second) {
        var left = response.getElementsByTagName(first).item(0);
        var right = response.getElementsByTagName(second).item(0);
        assertThat(left.compareDocumentPosition(right)).isEqualTo(Node.DOCUMENT_POSITION_FOLLOWING);
    }

    private static void checkHeaders(Message input) {
        var response = new MockHttpServletResponse();
        input.put(AbstractHTTPDestination.HTTP_RESPONSE, response);
        assertThat(DocumentListProfile.current()).isEqualTo(DocumentListProfile.PUBLISHED_DEFAULT);
        input.put(Message.PROTOCOL_HEADERS, Map.of(DocumentListProfile.HEADER, List.of("metadata"),
                ScheduleSyncHeaders.PROFILE, List.of("timestamp-id")));
        assertThat(DocumentListProfile.current()).isEqualTo(DocumentListProfile.METADATA);
        var selection = ScheduleSyncHeaders.select(null, "getAppointmentsUpdatedAfterDate", new Date(0), 1);
        ScheduleSyncHeaders.complete(selection, new AppointmentUpdatePage<>(List.of(7), true, 123L, 7, 124L),
                id -> new Date(123), id -> id);
        MetroSoapServlet.responseHeaders(input);
        assertThat(response.getHeader(DocumentListProfile.HEADER)).isEqualTo("metadata");
        assertThat(response.getHeader(ScheduleSyncHeaders.PROFILE)).isEqualTo("timestamp-id");
        assertThat(response.getHeader(ScheduleSyncHeaders.MORE)).isEqualTo("true");
        assertThat(response.getHeader(ScheduleSyncHeaders.NEXT)).isNotBlank();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        input.put(Message.PROTOCOL_HEADERS, Map.of(DocumentListProfile.HEADER, List.of("invalid"),
                ScheduleSyncHeaders.CURSOR, List.of("unexpected")));
        assertThatThrownBy(DocumentListProfile::current).isInstanceOf(SOAPFaultException.class)
                .hasMessage("Unsupported document list profile");
        assertThatThrownBy(() -> ScheduleSyncHeaders.select(null, "getAppointmentsUpdatedAfterDate", new Date(0), 1))
                .isInstanceOf(SOAPFaultException.class).hasMessage("Schedule cursor requires the timestamp-id sync profile");
    }
}
