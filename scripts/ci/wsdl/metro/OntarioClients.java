/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.EDTService;
import ca.ontario.health.hcv.HCValidation;
import ca.ontario.health.hcv.HCValidationService;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEnvelopeCodec;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPBinding;
import javax.xml.namespace.QName;
import java.nio.file.Path;

/** Construct clients against local metadata only. Never submit requests to the Ministry. */
final class OntarioClients {
    private static final String LOCAL = "https://127.0.0.1:1/unused";

    static void check() throws Exception {
        var snapshots = Path.of("archive/config/MCEDT-WSDL-SNAPSHOT");
        var edt = new EDTService(snapshots.resolve("edt/EDTService_2021-11-05.wsdl").toUri().toURL());
        var hcv = new HCValidationService(snapshots.resolve("hcv/HCValidationService_2021-11-05.wsdl").toUri().toURL());
        for (var client : new Object[]{edt.getEDTPort(), hcv.getHCValidationPort0(), hcv.getHCValidationPort1()}) {
            var binding = (BindingProvider) client;
            binding.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, LOCAL);
            System.out.println("Snapshot port: " + binding.getBinding().getBindingID());
        }
        addressOnly(EDTService.SERVICE, EDTService.EDTPort, EDTDelegate.class);
        addressOnly(HCValidationService.SERVICE, HCValidationService.HCValidationPort0, HCValidation.class);
        var service = Service.create(new QName(OlisSoapEnvelopeCodec.HIAL_NS, "OLISService"));
        var port = new QName(OlisSoapEnvelopeCodec.HIAL_NS, "OLISPort");
        service.addPort(port, SOAPBinding.SOAP11HTTP_BINDING, LOCAL);
        var dispatch = service.createDispatch(port, SOAPMessage.class, Service.Mode.MESSAGE);
        System.out.println("OLIS dispatch: " + dispatch.getClass().getName());
        System.out.println("CXF DispatchImpl available for OLIS conduit: "
                + (ClassLoader.getSystemResource("org/apache/cxf/jaxws/DispatchImpl.class") != null));
    }

    private static void addressOnly(QName name, QName port, Class<?> type) {
        var service = Service.create(name);
        service.addPort(port, SOAPBinding.SOAP11HTTP_BINDING, LOCAL);
        try {
            service.getPort(port, type);
            System.out.println(name.getLocalPart() + " address-only port constructed");
        } catch (WebServiceException unavailable) {
            System.out.println(name.getLocalPart() + " address-only failure: " + unavailable.getMessage());
        }
    }
}
