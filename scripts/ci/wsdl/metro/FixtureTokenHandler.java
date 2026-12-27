/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.ws.ProtocolException;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPHandler;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.apache.wss4j.common.ext.WSPasswordCallback;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.engine.WSSecurityEngine;

import javax.xml.namespace.QName;
import java.util.Set;

/** Test only. Authenticate the synthetic UsernameToken used by the CXF control. */
final class FixtureTokenHandler implements SOAPHandler<SOAPMessageContext> {
    @Override public Set<QName> getHeaders() {
        return Set.of(new QName(WSConstants.WSSE_NS, "Security"));
    }
    @Override public boolean handleMessage(SOAPMessageContext context) {
        if (Boolean.TRUE.equals(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY))) return true;
        int status = 400;
        try {
            var results = new WSSecurityEngine().processSecurityHeader(context.getMessage().getSOAPPart(),
                    null, callbacks -> {
                        for (var callback : callbacks) {
                            if (callback instanceof WSPasswordCallback password && "42".equals(password.getIdentifier())) {
                                password.setPassword("fixture-only");
                            }
                        }
                    }, null);
            if (results != null && results.getResults().size() == 1 && results.getActionResults().containsKey(WSConstants.UT)) {
                return true;
            }
        } catch (WSSecurityException rejected) {
            status = 401;
        }
        try {
            context.put(MessageContext.HTTP_RESPONSE_CODE, status);
            throw new SOAPFaultException(SOAPFactory.newInstance().createFault(
                    "A security error was encountered when verifying the message",
                    new QName("http://ws.apache.org/wss4j", "SecurityError", "wsse")));
        } catch (SOAPException failure) {
            throw new ProtocolException(failure);
        }
    }
    @Override public boolean handleFault(SOAPMessageContext context) { return true; }
    @Override public void close(MessageContext context) { }
}
