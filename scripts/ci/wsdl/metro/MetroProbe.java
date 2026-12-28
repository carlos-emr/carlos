/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import jakarta.xml.ws.spi.Provider;
import java.nio.file.Files;
import java.nio.file.Path;

/** Exercise the candidate in a separate JVM without CXF SOAP or wsdl4j. */
public final class MetroProbe {
    /** @param args output directory for the candidate responses */
    public static void main(String[] args) throws Exception {
        long started = System.nanoTime();
        if (!(Provider.provider() instanceof com.sun.xml.ws.spi.ProviderImpl)
                || ClassLoader.getSystemResource("org/apache/cxf/binding/soap/SoapFault.class") != null
                || ClassLoader.getSystemResource("org/glassfish/ha/store/api/BackingStoreException.class") != null) {
            throw new IllegalStateException("Expected only Metro SOAP without CXF or GlassFish HA");
        }
        try (var server = new MetroServer()) {
            String authority = server.start(Files.createTempDirectory("metro"));
            try (var probe = new WireProbe(authority, server.calls, Path.of(args[0]))) {
                probe.run(started, server.operations, server.samples);
                server.samples.checkInvalidInputs();
            }
            LegacyClients.verify(authority, server.calls);
        }
        new MetroIngressChecks().verify();
        MetroProfileChecks.verify();
    }
}
