/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import org.apache.cxf.message.Message;
import org.apache.cxf.phase.PhaseInterceptorChain;

/**
 * Supply the existing XML and paging adapters with an exchange during synchronous
 * servlet dispatch. CXF owns its own exchange for all other requests.
 */
public final class SoapRequestContext {
    private static final ScopedValue<Message> SERVLET = ScopedValue.newInstance();

    private SoapRequestContext() { }

    static ScopedValue.Carrier bind(Message message) {
        return ScopedValue.where(SERVLET, message);
    }

    static boolean servletDispatch() {
        return SERVLET.isBound();
    }

    /** Return the message for this call, or null outside a service invocation. */
    public static Message current() {
        return SERVLET.isBound() ? SERVLET.get() : PhaseInterceptorChain.getCurrentMessage();
    }
}
