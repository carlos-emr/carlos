/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.utility.xml.MoxyAppointmentOrderWriter;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ScheduleTemplateCodeTransfer;
import jakarta.jws.WebMethod;
import jakarta.jws.WebService;
import com.sun.xml.ws.api.BindingID;
import com.sun.xml.ws.api.message.Messages;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.server.Container;
import com.sun.xml.ws.api.server.WSEndpoint;
import jakarta.xml.soap.MessageFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.assertThat;

/** Unchanged numeric/literal client XML enters the actual SOAP JAXB binding, without a client-side adapter. */
@Tag("integration")
@Tag("xml")
class XmlWireProfileSoapIntegrationTest {
    private static WSEndpoint<EchoService> endpoint;

    @WebService(targetNamespace = "urn:test:xmlprofiles")
    public static class EchoService {
        @WebMethod
        public io.github.carlos_emr.carlos.webserv.transfer_objects.DrugTransfer[] drugs() {
            var drug = new io.github.carlos_emr.carlos.webserv.transfer_objects.DrugTransfer();
            drug.seteTreatmentType("é<&"); drug.setUnitName("mg");
            return new io.github.carlos_emr.carlos.webserv.transfer_objects.DrugTransfer[]{drug, drug};
        }
        @WebMethod
        public io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentExtTo appointment() {
            var row = new io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentExtTo();
            row.setAppointmentNo(7); row.setDemographicNo(42); row.setLastName("Synthetic"); row.sethPhoneExt("é<&");
            return row;
        }
        @WebMethod
        public ScheduleTemplateCodeTransfer illegalCode() {
            var result = new ScheduleTemplateCodeTransfer(); result.setCode((char) 1); return result;
        }
        @WebMethod
        public ScheduleTemplateCodeTransfer echo(ScheduleTemplateCodeTransfer arg0) {
            return arg0;
        }
    }

    @BeforeAll
    static void start() {
        var binding = BindingID.SOAP11_HTTP.createBinding();
        binding.setHandlerChain(List.of(new MetroSoapHandler.PrescriptionOrder()));
        endpoint = WSEndpoint.create(EchoService.class, false, null, null, null, Container.NONE,
                binding, null, List.of(), null, true);
    }

    @AfterAll
    static void stop() {
        if (endpoint != null) endpoint.dispose();
    }

    private record Result(int status, String body, String profile) {}

    private static Result call(String profile, String code) throws Exception {
        return invoke(profile, "<p:echo xmlns:p=\"urn:test:xmlprofiles\"><arg0><code>" + code
                + "</code></arg0></p:echo>");
    }

    private static Result invoke(String profile, String body) throws Exception {
        var request = new MockHttpServletRequest("POST", "/ws/ScheduleService");
        var response = new MockHttpServletResponse();
        if (profile != null) request.addHeader(XmlWireProfile.HEADER, profile);
        var context = new SoapRequestContext(request, response);
        context.selectProfile();
        String input = "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body>"
                + body + "</soap:Body></soap:Envelope>";
        return SoapRequestContext.bind(context).call(() -> {
            var soap = MessageFactory.newInstance().createMessage(null,
                    new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            var packet = new Packet(Messages.create(soap));
            var reply = endpoint.createPipeHead().process(packet, null, null).getMessage();
            MetroSoapServlet.responseHeaders(context);
            var output = new ByteArrayOutputStream();
            var writer = javax.xml.stream.XMLOutputFactory.newFactory().createXMLStreamWriter(output, "UTF-8");
            // Only this synthetic endpoint returns the REST AppointmentExtTo type over SOAP.
            if (context.profile() == XmlWireProfile.MOXY_LEGACY) writer = MoxyAppointmentOrderWriter.wrap(writer);
            reply.writeTo(writer);
            writer.flush();
            return new Result(reply.isFault() ? 500 : 200, output.toString(StandardCharsets.UTF_8),
                    response.getHeader(XmlWireProfile.HEADER));
        });
    }

    @Test
    void shouldApplyMoxySequence_onlyToTheExplicitSoapProfile() throws Exception {
        String operation = "<p:appointment xmlns:p=\"urn:test:xmlprofiles\"/>";
        Result legacy = invoke("moxy-legacy", operation);
        assertThat(legacy.status).isEqualTo(200);
        assertThat(legacy.body.indexOf("<hPhoneExt>")).isLessThan(legacy.body.indexOf("<lastName>"));
        Result normal = invoke(null, operation);
        assertThat(normal.status).isEqualTo(200);
        assertThat(normal.body.indexOf("<hPhoneExt>")).isGreaterThan(normal.body.indexOf("<lastName>"));
    }

    @Test
    void shouldPreserveNumericSoapCodes_withAnExplicitProfile() throws Exception {
        Result response = call("glassfish-numeric-characters", "65");
        assertThat(response.status).isEqualTo(200);
        assertThat(response.body).contains("<code>65</code>");
        assertThat(response.profile).isEqualTo("glassfish-numeric-characters");
        Result published = call(null, "A");
        assertThat(published.status).isEqualTo(200);
        assertThat(published.body).contains("<code>A</code>");
    }

    @Test
    void shouldPreserveBulkDrugSequence_onTheActualSoapWriter() throws Exception {
        String request = "<p:drugs xmlns:p=\"urn:test:xmlprofiles\"/>";
        Result legacy = invoke("glassfish-legacy", request);
        assertThat(legacy.status).isEqualTo(200);
        assertThat(legacy.profile).isEqualTo("glassfish-legacy");
        for (String drug : legacy.body.split("<return>")) {
            if (!drug.contains("<eTreatmentType>")) continue;
            assertThat(drug.indexOf("<eTreatmentType>")).isGreaterThan(drug.indexOf("<unitName>"));
        }
        assertThat(legacy.body).contains("é&lt;&amp;");
        Result published = invoke(null, request);
        assertThat(published.status).isEqualTo(200);
        assertThat(published.body.indexOf("<eTreatmentType>")).isLessThan(published.body.indexOf("<unitName>"));
    }

    @Test
    void shouldRejectNumericTextUnderTheLiteralContract_withoutSilentlyReturningNull() throws Exception {
        // Character codes are output-only in the published SOAP operations. For this synthetic
        // input, exercise the strict reader directly at the SOAP argument boundary.
        var message = MessageFactory.newInstance().createMessage();
        var argument = message.getSOAPBody().addBodyElement(new javax.xml.namespace.QName("urn:test:xmlprofiles", "echo", "p"))
                .addChildElement("arg0");
        argument.addChildElement("code").addTextNode("65");
        var reader = jakarta.xml.bind.JAXBContext.newInstance(ScheduleTemplateCodeTransfer.class).createUnmarshaller();
        reader.setEventHandler(new io.github.carlos_emr.carlos.utility.xml.StrictXmlValidationHandler());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> reader.unmarshal(argument, ScheduleTemplateCodeTransfer.class))
                .isInstanceOf(jakarta.xml.bind.UnmarshalException.class);
    }

    @Test
    void shouldRejectUnknownSoapProfiles_beforeBindingTheBody() throws Exception {
        var request = new MockHttpServletRequest("POST", "/ws/ScheduleService");
        request.addHeader(XmlWireProfile.HEADER, "unknown-client-name");
        var response = new MockHttpServletResponse();
        new MetroSoapServlet().doPost(request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("Fault", "Client").doesNotContain("unknown-client-name");
    }
    @Test
    void shouldFaultUnrepresentablePublishedOutput_andRetainExplicitNumericCodeUnits() throws Exception {
        String operation = "<p:illegalCode xmlns:p=\"urn:test:xmlprofiles\"/>";
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> invoke(null, operation))
                .isInstanceOf(jakarta.xml.ws.WebServiceException.class)
                .hasRootCauseInstanceOf(io.github.carlos_emr.carlos.utility.xml.XmlCompatibilityValueException.class);
        Result numeric = invoke("glassfish-numeric-characters", operation);
        assertThat(numeric.status).isEqualTo(200);
        assertThat(numeric.body).contains("<code>1</code>");
        Result surrogate = call("glassfish-numeric-characters", "55296");
        assertThat(surrogate.status).isEqualTo(200);
        assertThat(surrogate.body).contains("<code>55296</code>");
    }
}
