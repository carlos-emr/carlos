/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import ca.ontario.health.edt.EDTService;
import ca.ontario.health.hcv.HCValidationService;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.MetroEbsClients;
import io.github.carlos_emr.carlos.integration.olis.soap.MetroOlisFixture;
import jakarta.xml.ws.BindingProvider;

import java.nio.file.Path;

/** Use local metadata and ephemeral HTTPS peers. Never submit requests to the Ministry. */
final class OntarioClients {
    static void check() throws Exception {
        if (ClassLoader.getSystemResource("org/apache/cxf/jaxws/DispatchImpl.class") != null) {
            throw new IllegalStateException("Metro transport must run without CXF SOAP");
        }
        var snapshots = Path.of("archive/config/MCEDT-WSDL-SNAPSHOT");
        var edt = new EDTService(snapshots.resolve("edt/EDTService_2021-11-05.wsdl").toUri().toURL());
        var hcv = new HCValidationService(snapshots.resolve("hcv/HCValidationService_2021-11-05.wsdl").toUri().toURL());
        // Only port zero has a fixture. Verify that the other generated binding still constructs.
        var secondary = (BindingProvider) hcv.getHCValidationPort1();
        System.out.println("Snapshot port: HCV secondary binding " + secondary.getBinding().getBindingID());
        MetroOlisFixture.verify();
        MetroEbsClients.verify(edt, hcv);
    }
}
