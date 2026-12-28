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


package io.github.carlos_emr.carlos.webserv;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Logger;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.message.token.UsernameToken;
import org.apache.wss4j.dom.validate.UsernameTokenValidator;

import org.springframework.beans.factory.annotation.Autowired;

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.MiscUtils;


/**
 * Validation on a per-request basis is done against the Security table on the ID and password (not username). This is for efficiency purposes and immutability purposes of the ID. To get the ID some one can always use the LoginWs first which should supply
 * you with the ID from the userName. The loginWs may also provide you with a sec token which can then be used in place of the password.
 *
 * <p>The account policy is the one {@link WsUtils#checkAuthenticationAndSetLoggedInInfo} applies to
 * every SOAP sign-in: an inactive provider and an expired account are refused; so are a pending
 * forced password reset while {@code mandatory_password_reset} is on (the default), and an account
 * whose web login demands a second factor unless {@code soap.auth.allow.second.factor.accounts=true}.
 * A failed password counts toward the same lockout as the web login. An unknown id is counted under
 * {@code securityId:<id>}.</p>
 */
public class OscarUsernameTokenValidator extends UsernameTokenValidator {
    private static final Logger logger = MiscUtils.getLogger();
    
    static final int MAX_NONCE_LENGTH = 256;

    @Autowired
    private SecurityDao securityDao;

    @Override
    protected void verifyPlaintextPassword(UsernameToken usernameToken, RequestData data) throws WSSecurityException {
        logger.debug("SOAP username-token authentication attempt");
        String nonce = usernameToken.getNonce();
        if (nonce != null && nonce.length() > MAX_NONCE_LENGTH) {
            throw new WSSecurityException(WSSecurityException.ErrorCode.INVALID_SECURITY_TOKEN);
        }

        try {
            Integer securityUserId = Integer.parseInt(usernameToken.getName());
            Security security = securityDao.find(securityUserId);

            // if it's all good just return
            HttpServletRequest request = ((SoapRequestContext) data.getMsgContext()).request();
            if (WsUtils.checkAuthenticationAndSetLoggedInInfo(request, "securityId:" + securityUserId, security, usernameToken.getPassword())) return;
        } catch (NumberFormatException e) {
            logger.warn("SOAP username-token account identifier is invalid");
        }

        throw new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
    }
}
