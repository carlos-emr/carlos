/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentExtTo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DrugTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ScheduleTemplateCodeTransfer;
import jakarta.jws.WebParam;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.w3c.dom.Element;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unchanged numeric/literal client XML enters the actual SOAP JAXB binding, without a client-side adapter. */
@Tag("integration")
@Tag("xml")
class XmlWireProfileSoapIntegrationTest {
    private static SoapOperations endpoint;

    public static class EchoService {
        public DrugTransfer[] drugs() {
            var drug = new DrugTransfer();
            drug.seteTreatmentType("é<&");
            drug.setUnitName("mg");
            return new DrugTransfer[]{drug, drug};
        }

        public AppointmentExtTo appointment() {
            var row = new AppointmentExtTo();
            row.setAppointmentNo(7);
            row.setDemographicNo(42);
            row.setLastName("Synthetic");
            row.sethPhoneExt("é<&");
            return row;
        }

        public ScheduleTemplateCodeTransfer illegalCode() {
            var result = new ScheduleTemplateCodeTransfer();
            result.setCode((char) 1);
            return result;
        }

        public ScheduleTemplateCodeTransfer echo(ScheduleTemplateCodeTransfer arg0) {
            return arg0;
        }

        /**
         * Echoes the bound arguments to distinguish repeated IDs from a single binary value.
         *
         * @param ids Integer[] the IDs in request order
         * @param contents byte[] the decoded base64 payload
         * @return String the array representations of the IDs followed by the bytes
         */
        public String upload(@WebParam(name = "ids") Integer[] ids, @WebParam(name = "contents") byte[] contents) {
            return Arrays.toString(ids) + Arrays.toString(contents);
        }

        /**
         * Detects dispatch to a public method omitted from the published operations.
         *
         * @throws AssertionError whenever the dispatcher invokes this method
         */
        public void unpublished() {
            throw new AssertionError("An unpublished method was invoked");
        }
    }

    @BeforeAll
    static void start() throws Exception {
        endpoint = new SoapOperations(EchoService.class, new EchoService(), "urn:test:xmlprofiles",
                Set.of("echo", "drugs", "appointment", "illegalCode", "upload"));
    }

    private static Element parse(String xml) throws Exception {
        var factory = XmlUtils.createSecureDocumentBuilderFactory();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)))
                .getDocumentElement();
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
        return SoapRequestContext.bind(context).call(() -> {
            endpoint.invoke(parse(body), response);
            return new Result(response.getStatus(), response.getContentAsString(),
                    response.getHeader(XmlWireProfile.HEADER));
        });
    }

    @Test
    void shouldBindRepeatedIdsAndOneBase64Value_byTheirPublishedNames() throws Exception {
        var result = invoke(null, """
                <p:upload xmlns:p="urn:test:xmlprofiles"><ids>7</ids><ids>42</ids><contents>AAH/</contents></p:upload>
                """);
        assertThat(result.status).isEqualTo(200);
        assertThat(result.body).contains("[7, 42][0, 1, -1]");
    }

    @Test
    void shouldOnlyDispatchPublishedOperations_inTheContractNamespace() {
        assertThat(endpoint.operations()).containsExactlyInAnyOrder("echo", "drugs", "appointment", "illegalCode", "upload");
        for (String body : List.of("<p:unpublished xmlns:p='urn:test:xmlprofiles'/>",
                "<p:echo xmlns:p='urn:other'/>", "<p:getClass xmlns:p='urn:test:xmlprofiles'/>")) {
            assertThatThrownBy(() -> invoke(null, body)).isInstanceOf(SOAPFaultException.class)
                    .hasMessage("Invalid SOAP operation");
        }
    }

    @Test
    void shouldApplyMoxySequence_onlyToTheExplicitSoapProfile() throws Exception {
        String operation = "<p:appointment xmlns:p=\"urn:test:xmlprofiles\"/>";
        Result legacy = invoke("moxy-legacy", operation);
        assertThat(legacy.status).isEqualTo(200);
        assertThat(legacy.profile).isEqualTo("moxy-legacy");
        assertThat(legacy.body).containsSubsequence("<hPhoneExt>", "<lastName>");
        Result normal = invoke(null, operation);
        assertThat(normal.status).isEqualTo(200);
        assertThat(normal.body).containsSubsequence("<lastName>", "<hPhoneExt>");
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
        assertThat(legacy.body).containsSubsequence("<unitName>", "<eTreatmentType>", "<unitName>", "<eTreatmentType>");
        assertThat(legacy.body).contains("é&lt;&amp;");
        Result published = invoke(null, request);
        assertThat(published.status).isEqualTo(200);
        assertThat(published.body.indexOf("<eTreatmentType>")).isLessThan(published.body.indexOf("<unitName>"));
    }

    @Test
    void shouldRejectNumericTextUnderTheLiteralContract_withoutSilentlyReturningNull() throws Exception {
        assertThatThrownBy(() -> call(null, "65"))
                .isInstanceOf(SOAPFaultException.class).hasMessage("Invalid SOAP request");
    }

    @Test
    void shouldRejectUnknownSoapProfiles_beforeBindingTheBody() throws Exception {
        var request = new MockHttpServletRequest("POST", "/ws/ScheduleService");
        request.addHeader(XmlWireProfile.HEADER, "unknown-client-name");
        var response = new MockHttpServletResponse();
        new SoapServlet().doPost(request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("Fault", "Client").doesNotContain("unknown-client-name");
    }
    @Test
    void shouldFaultUnrepresentablePublishedOutput_andRetainExplicitNumericCodeUnits() throws Exception {
        String operation = "<p:illegalCode xmlns:p=\"urn:test:xmlprofiles\"/>";
        assertThatThrownBy(() -> invoke(null, operation))
                .isInstanceOf(SOAPFaultException.class).hasMessageContaining("Character cannot be represented");
        Result numeric = invoke("glassfish-numeric-characters", operation);
        assertThat(numeric.status).isEqualTo(200);
        assertThat(numeric.body).contains("<code>1</code>");
        Result surrogate = call("glassfish-numeric-characters", "55296");
        assertThat(surrogate.status).isEqualTo(200);
        assertThat(surrogate.body).contains("<code>55296</code>");
    }
}
