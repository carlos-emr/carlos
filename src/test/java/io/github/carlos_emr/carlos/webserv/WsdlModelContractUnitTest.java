/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import ca.ontario.health.edt.EDTService;
import ca.ontario.health.hcv.HCValidationService;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.OntarioTestContracts;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.ws.Service;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Properties;
import javax.xml.namespace.QName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import static org.assertj.core.api.Assertions.assertThat;

/** Check published WSDLs and exercise Ontario port discovery offline with Metro. */
@Tag("unit")
class WsdlModelContractUnitTest {
    @Test
    void shouldLoadOnlyPublishedContractsFromClasspath() throws Exception {
        var expected = new Properties();
        try (var stream = getClass().getResourceAsStream("/wsdl/models.properties")) {
            expected.load(stream);
        }
        var published = new ArrayList<String>();
        int external = 0;
        for (String resource : expected.stringPropertyNames()) {
            var location = getClass().getResource("/" + resource);
            if (resource.startsWith(OntarioTestContracts.PREFIX)) {
                assertThat(location).as(resource).isNull();
                external++;
                continue;
            }
            assertThat(location).as(resource).isNotNull();
            try (var in = location.openStream()) {
                var bytes = in.readAllBytes();
                var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                assertThat(hash).as(resource).isEqualTo(expected.getProperty(resource));
            }
            published.add(resource);
            var parser = XmlUtils.createSecureDocumentBuilderFactory();
            parser.setNamespaceAware(true);
            try (var in = location.openStream()) {
                var root = parser.newDocumentBuilder().parse(in).getDocumentElement();
                String ns = root.getAttribute("targetNamespace");
                String wsdl = "http://schemas.xmlsoap.org/wsdl/";
                var services = root.getElementsByTagNameNS(wsdl, "service");
                assertThat(services.getLength()).as(resource).isPositive();
                for (int i = 0; i < services.getLength(); i++) {
                    var service = (Element) services.item(i);
                    var name = new QName(ns, service.getAttribute("name"));
                    var declared = service.getElementsByTagNameNS(wsdl, "port");
                    var ports = new ArrayList<QName>();
                    for (int j = 0; j < declared.getLength(); j++) {
                        ports.add(new QName(ns, ((Element) declared.item(j)).getAttribute("name")));
                    }
                    assertThat(ports).as(resource).isNotEmpty();
                    assertPorts(location, name, ports.toArray(QName[]::new));
                }
            }
        }
        assertThat(external).isEqualTo(12);
        assertThat(published).containsExactlyInAnyOrderElementsOf(PublishedWsdlContractUnitTest.endpoints()
                .map(endpoint -> (String) endpoint.get()[2]).toList());
    }

    @Test
    void shouldResolveBothServicesAndAllDeclaredOntarioPorts() throws Exception {
        var contracts = OntarioTestContracts.load();
        assertPorts(contracts.select("edt.wsdl", "edt/EDTService_2021-11-05.wsdl"),
                EDTService.SERVICE, EDTService.EDTPort, new QName(EDTService.SERVICE.getNamespaceURI(), "EDTPort.2"));
        assertPorts(contracts.select("hcv.wsdl", "hcv/HCValidationService_2021-11-05.wsdl"),
                HCValidationService.SERVICE, HCValidationService.HCValidationPort0, HCValidationService.HCValidationPort1);
    }

    private static void assertPorts(URL location, QName service, QName... expected) {
        var actual = new ArrayList<QName>();
        Service.create(location, service).getPorts().forEachRemaining(actual::add);
        assertThat(actual).as(service.toString()).containsExactlyInAnyOrder(expected);
    }
}
