/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.ws.ProtocolException;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.apache.cxf.binding.soap.SoapFault;
import javax.xml.namespace.QName;

/** Construct the same service fault for the active SOAP transport. */
public final class SoapServiceFaults {
    private SoapServiceFaults() { }

    /** Return a SOAP server fault with a safe, caller-visible message. */
    public static RuntimeException server(String message) {
        return server(message, null);
    }

    /** Return a SOAP client fault with a safe, caller-visible message. */
    public static RuntimeException client(String message) {
        return SoapRequestContext.servletDispatch() ? standard("Client", message) : Cxf.client(message);
    }

    static RuntimeException server(String message, Throwable cause) {
        // Never expose an internal exception as Jakarta SOAP fault detail.
        return SoapRequestContext.servletDispatch() ? standard("Server", message) : Cxf.server(message, cause);
    }

    private static SOAPFaultException standard(String code, String message) {
        try {
            return new SOAPFaultException(SOAPFactory.newInstance().createFault(message,
                    new QName("http://schemas.xmlsoap.org/soap/envelope/", code, "soap")));
        } catch (SOAPException failure) {
            throw new ProtocolException(failure);
        }
    }

    // Avoid linking the CXF SOAP binding when the servlet handles this request.
    private static final class Cxf {
        private static RuntimeException server(String message, Throwable cause) {
            return cause == null ? new SoapFault(message, SoapFault.FAULT_CODE_SERVER)
                    : new SoapFault(message, cause, SoapFault.FAULT_CODE_SERVER);
        }

        private static RuntimeException client(String message) {
            return new SoapFault(message, SoapFault.FAULT_CODE_CLIENT);
        }
    }
}
