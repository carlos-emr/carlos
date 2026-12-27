/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import org.springframework.test.util.ReflectionTestUtils;
import javax.wsdl.factory.WSDLFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Queue;
import java.util.Set;

/** Reuse the current Tomcat control, with an independent HTTP client shared with Metro. */
public final class CxfControl {
    /** @param args response directory and provider (control or easy) */
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        long started = System.nanoTime();
        boolean easy = args[1].equals("easy");
        String factory = WSDLFactory.newInstance().getClass().getName();
        String expected = easy ? EasyWsdlFactory.class.getName() : "com.ibm.wsdl.factory.WSDLFactoryImpl";
        if (!factory.equals(expected) || (easy && ClassLoader.getSystemResource("com/ibm/wsdl/DefinitionImpl.class") != null)) {
            throw new IllegalStateException("Unexpected WSDL provider " + factory);
        }
        var server = new PublishedSoapWireIntegrationTest();
        var samples = new CompatibilityProbe();
        server.sample = samples::reply;
        try {
            server.start(Files.createTempDirectory("cxf"));
            try (var probe = new WireProbe((String) ReflectionTestUtils.getField(server, "authority"),
                    (Queue<String>) ReflectionTestUtils.getField(server, "invocations"), Path.of(args[0]))) {
                probe.run(started, (Set<String>) ReflectionTestUtils.getField(server, "operations"), samples);
            }
            if (easy && (EasyWsdlFactory.loaded.size() != 13 || !EasyWsdlFactory.written.equals(EasyWsdlFactory.loaded))) {
                throw new IllegalStateException("Adapter did not read and write all 13 WSDLs");
            }
        } finally {
            server.stop();
        }
    }
}
