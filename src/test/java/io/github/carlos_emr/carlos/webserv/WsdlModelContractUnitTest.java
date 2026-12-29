/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.ws.Service;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Properties;
import javax.xml.namespace.QName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import static org.assertj.core.api.Assertions.assertThat;

/** Pin the packaged contracts, including imported Ministry schemas, and resolve every port in Metro. */
@Tag("unit")
class WsdlModelContractUnitTest {
    @Test
    void shouldLoadPublishedAndMinistryContractsFromClasspath() throws Exception {
        var expected = new Properties();
        try (var stream = getClass().getResourceAsStream("/wsdl/models.properties")) {
            expected.load(stream);
        }
        var published = new ArrayList<String>();
        int ministry = 0;
        for (String resource : expected.stringPropertyNames()) {
            var location = getClass().getResource("/" + resource);
            assertThat(location).as(resource).isNotNull();
            try (var in = location.openStream()) {
                var bytes = in.readAllBytes();
                var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                assertThat(hash).as(resource).isEqualTo(expected.getProperty(resource));
            }
            if (!resource.endsWith(".wsdl")) continue;
            if (resource.startsWith("wsdl/published/")) published.add(resource);
            else ministry++;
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
                    var client = Service.create(location, new QName(ns, service.getAttribute("name")));
                    var declared = service.getElementsByTagNameNS(wsdl, "port");
                    var ports = new ArrayList<QName>();
                    for (int j = 0; j < declared.getLength(); j++) {
                        ports.add(new QName(ns, ((Element) declared.item(j)).getAttribute("name")));
                    }
                    var actual = new ArrayList<QName>();
                    client.getPorts().forEachRemaining(actual::add);
                    assertThat(actual).as(resource).isNotEmpty().containsExactlyInAnyOrderElementsOf(ports);
                }
            }
        }
        assertThat(ministry).isEqualTo(2);
        assertThat(published).containsExactlyInAnyOrderElementsOf(PublishedWsdlContractUnitTest.endpoints()
                .map(endpoint -> (String) endpoint.get()[2]).toList());
    }
}
