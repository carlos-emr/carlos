/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import com.sun.xml.ws.developer.JAXWSProperties;
import io.github.carlos_emr.carlos.integration.MetroHttpsTransport;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPBinding;
import jakarta.xml.ws.soap.SOAPFaultException;

import javax.xml.namespace.QName;

import java.net.InetAddress;
import java.net.URI;
import java.time.Clock;

/**
 * Optional Metro dispatch for the OLIS SOAP 1.1 client. Reuse the established signer, endpoint
 * validation, pinned TLS socket factory, credential handling and response decoder.
 */
public final class MetroOlisSoapClient extends CxfOlisSoapClient {
    /** @param clock clock used for request timing */
    public MetroOlisSoapClient(Clock clock) {
        super(clock);
    }

    MetroOlisSoapClient(Clock clock, boolean enforcePublicDns) {
        super(clock, enforcePublicDns);
    }

    @Override SOAPMessage invoke(SOAPMessage request, URI endpoint, InetAddress[] addresses,
            OlisDecryptedSoapCredentials credentials, int cap) {
        if ((addresses == null || addresses.length == 0) && !"127.0.0.1".equals(endpoint.getHost())) {
            throw new IllegalArgumentException("Expected the loopback OLIS test peer");
        }
        var container = new MetroHttpsTransport(endpoint, cap);
        var service = container.create(null, new QName(OlisSoapEnvelopeCodec.HIAL_NS, "OLISService"));
        var port = new QName(OlisSoapEnvelopeCodec.HIAL_NS, "OLISPort");
        service.addPort(port, SOAPBinding.SOAP11HTTP_BINDING, endpoint.toString());
        var dispatch = service.createDispatch(port, SOAPMessage.class, Service.Mode.MESSAGE);
        var context = dispatch.getRequestContext();
        context.put(BindingProvider.SOAPACTION_USE_PROPERTY, true);
        context.put(BindingProvider.SOAPACTION_URI_PROPERTY, OlisSoapEnvelopeCodec.OLIS_SOAP_ACTION);
        context.put(JAXWSProperties.CONNECT_TIMEOUT, Math.multiplyExact(credentials.getConnectTimeoutSeconds(), 1000));
        context.put(JAXWSProperties.REQUEST_TIMEOUT, Math.multiplyExact(credentials.getReadTimeoutSeconds(), 1000));
        context.put(JAXWSProperties.SSL_SOCKET_FACTORY,
                buildTlsClientParameters(credentials, endpoint.getHost(), addresses).getSSLSocketFactory());
        try {
            return dispatch.invoke(request);
        } catch (RuntimeException failure) {
            if (!container.overLimit()) throw failure;
            // The existing CXF transport exposes a local Server fault, including for oversized remote faults.
            try {
                throw new SOAPFaultException(SOAPFactory.newInstance().createFault("Response exceeded configured limit",
                        new QName(OlisSoapEnvelopeCodec.SOAP_11_NS, "Server", "s")));
            } catch (SOAPException e) {
                throw new WebServiceException(e);
            }
        }
    }
}
