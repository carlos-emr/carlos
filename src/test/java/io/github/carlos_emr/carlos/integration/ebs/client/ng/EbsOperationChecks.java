/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.ebs.EbsFault;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.UpdateRequest;
import ca.ontario.health.hcv.HCValidation;
import ca.ontario.health.hcv.ResponseID;
import jakarta.xml.bind.JAXBContext;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Observable outcomes for Ontario SOAP clients using the existing Ministry-generated ports. */
final class EbsOperationChecks {
    /** Exercise schema constraints that the JAXB bindings alone do not enforce. */
    static void rejectMalformedXml() throws Exception {
        var doc = EbsHttpsTestFixture.parse("""
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
                  <s:Header>
                    <e:EBS xmlns:e="http://ebs.health.ontario.ca/">
                      <SoftwareConformanceKey>fixture</SoftwareConformanceKey><AuditId>audit</AuditId>
                    </e:EBS>
                    <i:IDP xmlns:i="http://idp.ebs.health.ontario.ca/"><ServiceUserMUID>TEST0001</ServiceUserMUID></i:IDP>
                  </s:Header>
                  <s:Body><h:validate xmlns:h="http://hcv.health.ontario.ca/"><requests>
                    <hcvRequest><healthNumber>1234567890</healthNumber><versionCode>AB</versionCode></hcvRequest>
                  </requests></h:validate></s:Body>
                </s:Envelope>
                """.getBytes(StandardCharsets.UTF_8));
        var request = (Element) doc.getElementsByTagNameNS("http://hcv.health.ontario.ca/", "validate").item(0);
        EbsFixtureContracts.validateRequest(request, Map.of());
        for (var field : Map.of("ServiceUserMUID", "fixture-service", "healthNumber", "abc", "requests", "",
                "versionCode", "ABC", "SoftwareConformanceKey", "x".repeat(37), "AuditId", "x".repeat(129)).entrySet()) {
            var malformed = (org.w3c.dom.Document) doc.cloneNode(true);
            malformed.getElementsByTagName(field.getKey()).item(0).setTextContent(field.getValue());
            var operation = (Element) malformed.getElementsByTagNameNS(request.getNamespaceURI(), "validate").item(0);
            assertThatThrownBy(() -> EbsFixtureContracts.validateRequest(operation, Map.of()))
                    .as(field.getKey()).isInstanceOf(SAXException.class);
        }
        var download = doc.createElementNS("http://edt.health.ontario.ca/", "edt:download");
        for (int i = 1; i <= 5; i++) {
            download.appendChild(doc.createElement("resourceIDs")).setTextContent(Integer.toString(i));
        }
        EbsFixtureContracts.validateRequest(download, Map.of());
        download.appendChild(doc.createElement("resourceIDs")).setTextContent("6");
        assertThatThrownBy(() -> EbsFixtureContracts.validateRequest(download, Map.of()))
                .as("more than five download IDs").isInstanceOf(SAXException.class);

        var binding = JAXBContext.newInstance(ca.ontario.health.edt.ObjectFactory.class,
                ca.ontario.health.hcv.ObjectFactory.class);
        for (var op : List.of("validate", "download")) {
            var body = doc.createElementNS(EbsHttpsTestFixture.SOAP, "s:Body");
            EbsFixtureContracts.respond(binding, body, op, List.of(EbsHttpsTestFixture.PAYLOAD));
            var response = (Element) body.getFirstChild();
            var required = "validate".equals(op) ? response.getElementsByTagName("results").item(1)
                    : response.getElementsByTagName("result").item(0);
            required.getParentNode().removeChild(required);
            assertThatThrownBy(() -> EbsFixtureContracts.validateResponse(op, response))
                    .as(op + " without result").isInstanceOf(SAXException.class);
        }
    }

    static void validation(HCValidation client, EbsHttpsTestFixture peer) throws Exception {
        var results = client.validate(EbsFixtureContracts.request(), "en");
        assertThat(results.getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        assertThat(results.getResults()).hasSize(1);
        var row = results.getResults().getFirst();
        assertThat(row.getHealthNumber()).isEqualTo("1234567890");
        assertThat(row.getVersionCode()).isEqualTo("AB");
        assertThat(row.getResponseID()).isEqualTo(ResponseID.SUCCESS);
        assertThat(row.getResponseCode()).isEqualTo("50");
        peer.mode = EbsHttpsTestFixture.Mode.DECLARED_FAULT;
        try {
            assertThatThrownBy(() -> client.validate(EbsFixtureContracts.request(), "en"))
                    .isInstanceOfSatisfying(ca.ontario.health.hcv.Faultexception.class, ex -> fault(ex.getFaultInfo()));
        } finally {
            peer.mode = EbsHttpsTestFixture.Mode.NORMAL;
        }
    }

    static void mailbox(EDTDelegate edt, EbsHttpsTestFixture peer) throws Exception {
        var ids = List.of(BigInteger.ONE);
        var types = edt.getTypeList();
        assertThat(types.getData().getFirst().getDescriptionFr()).isEqualTo("Synthétique");
        var resources = edt.list("fixture", ResourceStatus.DOWNLOADABLE, BigInteger.ONE);
        assertThat(resources.getResultSize()).isEqualTo(BigInteger.ONE);
        assertThat(resources.getData().getFirst().getResourceID()).isEqualTo(BigInteger.ONE);
        assertThat(edt.info(ids).getData().getFirst().getStatus()).isEqualTo(ResourceStatus.DOWNLOADABLE);
        var update = new UpdateRequest();
        update.setResourceID(BigInteger.ONE);
        update.setContent(EbsHttpsTestFixture.SECOND_PAYLOAD);
        receipt(edt.update(List.of(update)), ResourceStatus.UPLOADED);
        var request = peer.requests.stream().filter(item -> "update".equals(item.operation())).findFirst().orElseThrow();
        assertThat(request.multipart()).isTrue();
        assertThat(request.attachments()).hasSize(1);
        assertThat(request.attachments().getFirst()).containsExactly(EbsHttpsTestFixture.SECOND_PAYLOAD);
        receipt(edt.submit(ids), ResourceStatus.SUBMITTED);
        receipt(edt.delete(ids), ResourceStatus.DELETED);
        peer.mode = EbsHttpsTestFixture.Mode.DECLARED_FAULT;
        try {
            assertThatThrownBy(() -> edt.info(ids))
                    .isInstanceOfSatisfying(ca.ontario.health.edt.Faultexception.class, ex -> fault(ex.getFaultInfo()));
        } finally {
            peer.mode = EbsHttpsTestFixture.Mode.NORMAL;
        }
    }

    static void receipt(ResourceResult result, ResourceStatus status) {
        assertThat(result.getAuditID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        assertThat(result.getResponse()).hasSize(1);
        var row = result.getResponse().getFirst();
        assertThat(row.getResourceID()).isEqualTo(BigInteger.ONE);
        assertThat(row.getResult().getCode()).isEqualTo("IEDTS0001");
        assertThat(row.getStatus()).isEqualTo(status);
    }

    private static void fault(EbsFault fault) {
        assertThat(fault.getCode()).isEqualTo("FIXTURE-001");
        assertThat(fault.getMessage()).isEqualTo("Synthetic processing error");
    }
}
