/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Adapted from PublishedSoapWireIntegrationTest.java.
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.message.token.UsernameToken;

/** Substitute only the synthetic account lookup used by the CXF control. */
final class FixtureTokenValidator extends OscarUsernameTokenValidator {
    @Override protected void verifyPlaintextPassword(UsernameToken token, RequestData data) throws WSSecurityException {
        if (!"42".equals(token.getName()) || !"fixture-only".equals(token.getPassword())) {
            throw new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
        }
        var request = ((SoapRequestContext) data.getMsgContext()).request();
        LoggedInInfo.setLoggedInInfoIntoRequest(request, new LoggedInInfo());
    }
}
