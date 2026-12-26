/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.hcv.HCValidation;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilder;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilderConfig;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransportIntegrationTest;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.bus.extension.ExtensionManagerBus;
import org.apache.cxf.jaxws.support.JaxWsServiceFactoryBean;
import org.apache.cxf.wsdl.WSDLManager;
import org.apache.cxf.wsdl11.ServiceWSDLBuilder;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.wsdl.Definition;
import javax.wsdl.Port;
import javax.wsdl.Service;
import javax.wsdl.WSDLException;
import javax.wsdl.extensions.soap.SOAPAddress;
import javax.wsdl.factory.WSDLFactory;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Run the transport test again with EasyWSDL reading and writing each published contract. */
public final class EasyWsdlProbe extends PublishedSoapWireIntegrationTest {
    private static final String WSDL = "http://schemas.xmlsoap.org/wsdl/";
    private static final String SOAP = WSDL + "soap/";
    private EasyWsdlManager manager;

    @Override
    void configureBus(Bus bus) throws Exception {
        super.configureBus(bus);
        manager = new EasyWsdlManager();
        manager.setBus(bus);
        bus.setExtension(manager, WSDLManager.class);
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--control")) {
            var control = new PublishedSoapWireIntegrationTest();
            try {
                control.start(Files.createTempDirectory("wsdl-tomcat-").toAbsolutePath());
                control.shouldPreservePublishedContractsAndDispatch_whenUsingTheConfiguredWsdlProvider();
                System.out.println("WAR control: 13 WSDLs, 76 calls, 8 faults, 3 REST checks passed");
            } finally {
                control.stop();
            }
            return;
        }
        var probe = new EasyWsdlProbe();
        try {
            probe.start(Files.createTempDirectory("wsdl-tomcat-").toAbsolutePath());
            assertThat(probe.manager.loaded()).hasSize(13);
            probe.shouldPreservePublishedContractsAndDispatch_whenUsingTheConfiguredWsdlProvider();
            assertThat(probe.manager.written()).hasSize(13);
            System.out.println("EasyWSDL reader and writer with CXF model: 13 WSDLs, 76 calls, 8 faults, 3 REST checks passed");
        } finally {
            probe.stop();
        }
        checkClients();
        compareWriters();
        checkBoundaries();
    }

    private static void checkClients() throws Exception {
        var previous = BusFactory.getThreadDefaultBus(false);
        var bus = new ExtensionManagerBus();
        try {
            var adapter = new EasyWsdlManager();
            adapter.setBus(bus);
            bus.setExtension(adapter, WSDLManager.class);
            BusFactory.setThreadDefaultBus(bus);
            var config = new EdtClientBuilderConfig();
            config.setServiceUrl("https://127.0.0.1/fixture");
            config.setConformanceKey("fixture");
            config.setServiceId("fixture");
            config.setKeystoreUser("fixture");
            config.setKeystorePassword("fixture");
            config.setUserNameTokenUser("fixture");
            config.setUserNameTokenPassword("fixture");
            for (var contract : new Class<?>[]{EDTDelegate.class, HCValidation.class}) {
                config.setMtomEnabled(contract == EDTDelegate.class);
                var port = new EdtClientBuilder(config).build(contract);
                var client = ClientProxy.getClient(port);
                try {
                    assertThat(client.getBus()).isSameAs(bus);
                    assertThat(client.getEndpoint().getBinding()).isNotNull();
                } finally {
                    client.destroy();
                }
            }
            new OlisSoapTransportIntegrationTest().shouldPreserveSignedRequestsAndBoundBothResponsePaths_whenUsingCxfDispatch();
            System.out.println("Constructed EDT and HCV proxies and exercised OLIS over local mutual TLS");
        } finally {
            BusFactory.setThreadDefaultBus(previous);
            bus.shutdown(true);
        }
    }

    // Use the current provider as a reference for generated documents.
    // Exercise the raw EasyWSDL output before applying any published layout.
    private static void compareWriters() throws Exception {
        var manager = new EasyWsdlManager();
        for (var endpoint : PublishedWsdlContractUnitTest.endpoints().toList()) {
            var args = endpoint.get();
            compare(manager.getDefinition("classpath:" + args[2]));
            compareGenerated((Class<?>) args[1]);
        }
        compareGenerated(EDTDelegate.class);
        compareGenerated(HCValidation.class);
        System.out.println("Matched ordered XML for 13 published and 15 Java-generated models including EDT and HCV");
    }

    private static void compareGenerated(Class<?> service) throws Exception {
        var bus = new ExtensionManagerBus();
        try {
            var factory = new JaxWsServiceFactoryBean();
            factory.setBus(bus);
            factory.setServiceClass(service);
            var info = factory.create().getServiceInfos().getFirst();
            compare(new ServiceWSDLBuilder(bus, info).build());
        } finally {
            bus.shutdown(true);
        }
    }

    private static void compare(Definition definition) throws Exception {
        var actual = EasyWsdlWriter.document(definition);
        var control = WSDLFactory.newInstance().newWSDLWriter().getDocument(definition);
        PublishedLayout.assertEquivalent(control, actual);
    }

    private static void checkBoundaries() throws Exception {
        var manager = new EasyWsdlManager();
        var writer = manager.getWSDLFactory().newWSDLWriter();
        String path = "wsdl/published/LoginService.wsdl";
        var login = manager.getDefinition("classpath:" + path);
        var service = (Service) login.getServices().values().iterator().next();
        var port = (Port) service.getPorts().values().iterator().next();
        var address = (SOAPAddress) port.getExtensibilityElements().getFirst();
        String location = "http://localhost/changed";
        address.setLocationURI(location);
        assertThat(first(writer.getDocument(login), SOAP, "address").getAttribute("location")).isEqualTo(location);
        port.getBinding().getPortType().getOperation("login", null, null).setName("different");
        assertThatThrownBy(() -> writer.getDocument(login)).isInstanceOf(WSDLException.class)
                .hasMessageContaining("Model mismatch");

        var parser = XmlUtils.createSecureDocumentBuilderFactory();
        parser.setNamespaceAware(true);
        Document input;
        try (var stream = EasyWsdlProbe.class.getResourceAsStream("/" + path)) {
            input = parser.newDocumentBuilder().parse(stream);
        }
        var imported = (Document) input.cloneNode(true);
        imported.getDocumentElement().appendChild(imported.createElementNS(WSDL, "wsdl:import"));
        rejects(manager, imported);
        var broken = (Document) input.cloneNode(true);
        first(broken, WSDL, "input").setAttribute("message", "tns:Missing");
        rejects(manager, broken);
        for (String namespace : new String[]{SOAP, WSDL + "soap12/", "urn:unknown"}) {
            var extra = (Document) input.cloneNode(true);
            var body = first(extra, SOAP, "body");
            body.getParentNode().appendChild(extra.createElementNS(namespace, "ext:header"));
            rejects(manager, extra);
        }
        for (String snapshot : new String[]{"edt/EDTService", "hcv/HCValidationService"}) {
            Path file = Path.of("archive/config/MCEDT-WSDL-SNAPSHOT/" + snapshot + "_2021-11-05.wsdl");
            rejects(manager, parser.newDocumentBuilder().parse(file.toFile()));
        }
        System.out.println("Verified address changes, model mismatch detection and rejection of unsupported contracts");
    }

    private static Element first(Document document, String namespace, String name) {
        return (Element) document.getElementsByTagNameNS(namespace, name).item(0);
    }

    private static void rejects(EasyWsdlManager manager, Document document) {
        assertThatThrownBy(() -> manager.adapt(document)).isInstanceOf(WSDLException.class);
    }
}
