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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.logging.log4j.Logger;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.message.token.UsernameToken;
import org.apache.wss4j.dom.validate.UsernameTokenValidator;

import org.springframework.beans.factory.annotation.Autowired;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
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
    
    // Shared by every authenticated SOAP endpoint. Reserve before the lookup so
    // simultaneous guesses cannot all pass a check against the same failure count.
    private static final Cache<String, AtomicInteger> PASSWORD_FAILURES = Caffeine.newBuilder()
            .maximumSize(10_000).expireAfterWrite(Duration.ofMinutes(1)).build();
    private static final int PASSWORD_LIMIT = 30;

    static final int MAX_NONCE_LENGTH = 256;

    static void clearPasswordFailures() {
        PASSWORD_FAILURES.invalidateAll();
    }

    @Autowired
    private SecurityDao securityDao;

    @Autowired
    private ProviderDao providerDao;

    @Autowired
    private SecurityManager securityManager;

    @Autowired
    private AccountLivenessResolver accountLivenessResolver;

    @Autowired
    private SoapTokenService soapTokenService;

    @Override
    protected void verifyPlaintextPassword(UsernameToken usernameToken, RequestData data) throws WSSecurityException {
        logger.debug("SOAP username-token authentication attempt");
        String nonce = usernameToken.getNonce();
        if (nonce != null && nonce.length() > MAX_NONCE_LENGTH) {
            throw new WSSecurityException(WSSecurityException.ErrorCode.INVALID_SECURITY_TOKEN);
        }

        Integer securityUserId;
        try {
            securityUserId = Integer.valueOf(usernameToken.getName());
        } catch (NumberFormatException e) {
            logger.warn("SOAP username-token account identifier is invalid");
            throw new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
        }
        if (!(data.getMsgContext() instanceof SoapRequestContext context)) {
            throw new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
        }
        HttpServletRequest request = context.request();
        String credential = usernameToken.getPassword();
        AtomicInteger failures = null;
        if (!SoapTokenService.looksLikeToken(credential)) {
            String key = LoginCheckLogin.normalizeLockoutIp(java.util.Objects.toString(request.getRemoteAddr(), ""));
            failures = PASSWORD_FAILURES.get(key, ignored -> new AtomicInteger());
            if (failures.getAndIncrement() >= PASSWORD_LIMIT) {
                failures.decrementAndGet();
                throw new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
            }
        }
        Security security = securityDao.find(securityUserId);
        if (WsUtils.checkAuthenticationAndSetLoggedInInfo(request, "securityId:" + securityUserId, security,
                credential, providerDao, securityManager, accountLivenessResolver, soapTokenService)) {
            if (failures != null) failures.decrementAndGet();
            return;
        }
        throw new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
    }
}
