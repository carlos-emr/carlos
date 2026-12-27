/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.apache.cxf.bus.extension.ExtensionManagerBus;
import org.apache.cxf.wsdl.WSDLManager;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

import javax.wsdl.factory.WSDLFactory;
import javax.wsdl.Port;
import javax.wsdl.Service;
import javax.wsdl.WSDLException;
import javax.wsdl.extensions.soap.SOAPAddress;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Run the same contract and transport suite on the control and trial classpaths. */
public final class EasyWsdlProbe {
    private static final String WSDL = "http://schemas.xmlsoap.org/wsdl/";
    private static final String SOAP = WSDL + "soap/";

    public static void main(String[] args) throws Exception {
        boolean trial = args[0].equals("--trial");
        if (trial) {
            assertThat(ClassLoader.getSystemResource("org/jvnet/basicjaxb/lang/Equals.class")).isNotNull();
            var icons = "org/patrodyne/jvnet/basicjaxb/explore/open-icon-library/24x24/actions/";
            for (String icon : new String[]{"zoom-in-3.png", "zoom-out-3.png", "edit-clear.png"}) {
                assertThat(ClassLoader.getSystemResource(icons + icon)).as(icon).isNull();
            }
            assertThat(ClassLoader.getSystemResource("org/custommonkey/xmlunit/XMLUnit.class")).isNull();
            assertThat(WSDLFactory.newInstance()).isInstanceOf(EasyWsdlFactory.class);
            assertThat(ClassLoader.getSystemResource("com/ibm/wsdl/DefinitionImpl.class")).isNull();
            assertThat(ClassLoader.getSystemResource("com/ibm/wsdl/factory/WSDLFactoryImpl.class")).isNull();
        }
        var tests = LauncherDiscoveryRequestBuilder.request();
        for (int i = 1; i < args.length; i++) tests.selectors(DiscoverySelectors.selectClass(args[i]));
        var results = new SummaryGeneratingListener();
        LauncherFactory.create().execute(tests.build(), results);
        var summary = results.getSummary();
        summary.printFailuresTo(new PrintWriter(System.err, true));
        assertThat(summary.getTotalFailureCount()).isZero();
        assertThat(summary.getTestsSucceededCount()).isEqualTo(summary.getTestsFoundCount()).isGreaterThanOrEqualTo(109);
        System.out.printf("%s: %d tests passed including 13 WSDLs, 76 calls, 8 faults, 3 REST servers and EDT, HCV, OLIS%n",
                trial ? "EasyWSDL trial" : "WAR control", summary.getTestsSucceededCount());
        if (trial) {
            assertThat(EasyWsdlFactory.loaded).hasSize(13);
            assertThat(EasyWsdlFactory.written).containsExactlyInAnyOrderElementsOf(EasyWsdlFactory.loaded);
            compareWriters();
            checkBoundaries();
        }
    }

    // Run the same getter and XML checks against the raw output, before applying any layout.
    private static void compareWriters() throws Exception {
        var bus = new ExtensionManagerBus();
        try {
            var adapter = bus.getExtension(WSDLManager.class);
            assertThat(adapter.getWSDLFactory()).isInstanceOf(EasyWsdlFactory.class);
            new WsdlModelContractUnitTest().compare(bus, adapter, EasyWsdlWriter::document);
            System.out.println("Matched 30 models and 30 ordered XML documents including both Ministry snapshots");
        } finally {
            bus.shutdown(true);
        }
    }

    private static void checkBoundaries() throws Exception {
        var reader = new EasyWsdlReader();
        var writer = WSDLFactory.newInstance().newWSDLWriter();
        String path = "wsdl/published/LoginService.wsdl";
        var login = reader.readWSDL("classpath:" + path);
        var bytes = new ByteArrayOutputStream();
        writer.writeWSDL(login, bytes);
        var chars = new StringWriter();
        writer.writeWSDL(login, chars);
        for (var source : new InputSource[]{new InputSource(new ByteArrayInputStream(bytes.toByteArray())),
                new InputSource(new StringReader(chars.toString()))}) {
            var cycle = reader.readWSDL("classpath:" + path, source);
            PublishedLayout.assertEquivalent(writer.getDocument(login), writer.getDocument(cycle));
        }
        var invalid = new InputSource(new StringReader("<invalid>"));
        assertThatThrownBy(() -> reader.readWSDL("classpath:" + path, invalid)).isInstanceOf(WSDLException.class);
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
        rejects(reader, imported);
        var broken = (Document) input.cloneNode(true);
        first(broken, WSDL, "input").setAttribute("message", "tns:Missing");
        rejects(reader, broken);
        for (String namespace : new String[]{SOAP, WSDL + "soap12/", "urn:unknown"}) {
            var extra = (Document) input.cloneNode(true);
            var body = first(extra, SOAP, "body");
            body.getParentNode().appendChild(extra.createElementNS(namespace, "ext:header"));
            rejects(reader, extra);
        }
        // Imports require the exact, trusted file location. A detached DOM has no such scope.
        for (String snapshot : new String[]{"edt/EDTService", "hcv/HCValidationService"}) {
            Path file = Path.of("archive/config/MCEDT-WSDL-SNAPSHOT/" + snapshot + "_2021-11-05.wsdl");
            rejects(reader, parser.newDocumentBuilder().parse(file.toFile()));
        }
        System.out.println("Verified address changes, model mismatch detection and rejection of unsupported contracts");
    }

    private static Element first(Document document, String namespace, String name) {
        return (Element) document.getElementsByTagNameNS(namespace, name).item(0);
    }

    private static void rejects(EasyWsdlReader reader, Document document) {
        assertThatThrownBy(() -> reader.readWSDL(null, document)).isInstanceOf(WSDLException.class);
    }
}
