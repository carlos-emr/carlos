/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.utility;

import jakarta.xml.ws.ProtocolException;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPHandler;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.message.WSSecHeader;
import org.apache.wss4j.dom.message.WSSecUsernameToken;

import javax.security.auth.callback.Callback;
import javax.security.auth.callback.CallbackHandler;
import javax.xml.namespace.QName;
import org.apache.wss4j.common.ext.WSPasswordCallback;
import java.util.Objects;
import java.util.Set;

/** Add one PasswordText UsernameToken to outbound JAX-WS requests. */
public class AuthenticationOutWSS4JInterceptor implements SOAPHandler<SOAPMessageContext>, CallbackHandler {
    private final String user;
    private final String password;

    public AuthenticationOutWSS4JInterceptor(Object user, String password) {
        this.user = Objects.requireNonNull(user).toString();
        this.password = Objects.requireNonNull(password);
    }

    /** Preserve the WSS4J callback contract for callers constructing their own SOAP handlers. */
    @Override public void handle(Callback[] callbacks) {
        for (Callback callback : callbacks) {
            if (callback instanceof WSPasswordCallback token) token.setPassword(password);
        }
    }

    @Override public boolean handleMessage(SOAPMessageContext context) {
        if (!Boolean.TRUE.equals(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY))) return true;
        try {
            var header = new WSSecHeader(context.getMessage().getSOAPPart());
            header.insertSecurityHeader();
            var token = new WSSecUsernameToken(header);
            token.setUserInfo(user, password);
            token.setPasswordType(WSConstants.PASSWORD_TEXT);
            token.build();
            return true;
        } catch (WSSecurityException failure) {
            throw new ProtocolException("Could not create SOAP UsernameToken", failure);
        }
    }

    @Override public Set<QName> getHeaders() { return Set.of(); }
    @Override public boolean handleFault(SOAPMessageContext context) { return true; }
    @Override public void close(MessageContext context) { }
}
