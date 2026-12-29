/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.ws.ProtocolException;
import jakarta.xml.ws.soap.SOAPFaultException;
import javax.xml.namespace.QName;

/** Construct safe SOAP 1.1 faults for application failures. */
public final class SoapServiceFaults {
    private SoapServiceFaults() { }

    /** Return a SOAP server fault with a safe, caller-visible message. */
    public static RuntimeException server(String message) {
        return standard("Server", message);
    }

    /** Return a SOAP client fault with a safe, caller-visible message. */
    public static RuntimeException client(String message) {
        return standard("Client", message);
    }

    static RuntimeException server(String message, Throwable cause) {
        // Never expose an internal exception as Jakarta SOAP fault detail.
        return server(message);
    }

    private static SOAPFaultException standard(String code, String message) {
        try {
            return new SOAPFaultException(SOAPFactory.newInstance().createFault(message,
                    new QName("http://schemas.xmlsoap.org/soap/envelope/", code, "soap")));
        } catch (SOAPException failure) {
            throw new ProtocolException(failure);
        }
    }
}
