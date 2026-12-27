/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import org.apache.cxf.binding.soap.SoapFault;

/**
 * Keep CXF exception construction out of the endpoint signatures and bytecode
 * verified when a JAX-WS provider loads the service classes for publication.
 * @since 2026-12-27
 */
public final class SoapServiceFaults {
    private SoapServiceFaults() { }

    /** Return the existing SOAP server fault with a safe, caller-visible message. */
    public static RuntimeException server(String message) {
        return new SoapFault(message, SoapFault.FAULT_CODE_SERVER);
    }

    /** Return the existing SOAP client fault with a safe, caller-visible message. */
    public static RuntimeException client(String message) {
        return new SoapFault(message, SoapFault.FAULT_CODE_CLIENT);
    }

    static RuntimeException server(String message, Throwable cause) {
        return new SoapFault(message, cause, SoapFault.FAULT_CODE_SERVER);
    }
}
