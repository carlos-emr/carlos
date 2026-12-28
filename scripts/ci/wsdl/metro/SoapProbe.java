/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import java.nio.file.Files;
import java.nio.file.Path;

/** Exercise the candidate in a separate JVM without a Metro runtime. */
public final class SoapProbe {
    /** @param args output directory for the candidate responses */
    public static void main(String[] args) throws Exception {
        long started = System.nanoTime();
        if (ClassLoader.getSystemResource("org/springframework/web/servlet/DispatcherServlet.class") == null
                || ClassLoader.getSystemResource("com/sun/xml/ws/spi/ProviderImpl.class") != null
                || ClassLoader.getSystemResource("org/apache/cxf/binding/soap/SoapFault.class") != null
                || ClassLoader.getSystemResource("org/glassfish/ha/store/api/BackingStoreException.class") != null) {
            throw new IllegalStateException("Expected Spring MVC SOAP without Metro, CXF or GlassFish HA");
        }
        try (var server = new SoapServer()) {
            String authority = server.start(Files.createTempDirectory("soap"));
            try (var probe = new WireProbe(authority, server.calls, Path.of(args[0]))) {
                probe.run(started, server.operations, server.samples);
                server.samples.checkInvalidInputs();
            }
            LegacyClients.verify(authority, server.calls);
        }
        new SoapIngressChecks().verify();
        SoapProfileChecks.verify();
    }
}
