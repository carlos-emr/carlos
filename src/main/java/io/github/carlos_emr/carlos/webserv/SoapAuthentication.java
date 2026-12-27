/**
 * SPDX-License-Identifier: GPL-3.0-or-later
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

import java.util.Set;
import javax.xml.namespace.QName;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.processor.UsernameTokenProcessor;
import org.apache.wss4j.dom.validate.NoOpValidator;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor.FailureAuditBudget;
import io.github.carlos_emr.carlos.log.LogAction;

/** Restricted UsernameToken policy and audit budget shared by the SOAP transports. */
final class SoapAuthentication {
    private static final Logger logger = MiscUtils.getLogger();
    private final FailureAuditBudget failureAuditBudget;

    SoapAuthentication(FailureAuditBudget budget) {
        failureAuditBudget = budget;
    }

    private static final String WS_LOGIN_SUCCESS = "WS_LOGIN_SUCCESS";
    private static final String WS_LOGIN_FAILURE = "WS_LOGIN_FAILURE";
    private static final String WS_LOGIN_FAILURES_SUPPRESSED = "WS_LOGIN_FAILURES_SUPPRESSED";

    /**
     * All default WSS4J 4.0.2 security-header processors disabled on CARLOS SOAP endpoints. Only
     * {@link WSConstants#USERNAME_TOKEN} is permitted by the CARLOS SOAP authentication contract.
     * Note: Kerberos tokens in WS-Security arrive as {@code wsse:BinarySecurityToken}
     * ({@link WSConstants#BINARY_TOKEN}), which is explicitly disabled below.
     */
    static final Set<QName> DISABLED_PROCESSORS = Set.of(
            WSConstants.SAML_TOKEN,
            WSConstants.SAML2_TOKEN,
            WSConstants.ENCRYPTED_ASSERTION,
            WSConstants.ENCRYPTED_KEY,
            WSConstants.SIGNATURE,
            WSConstants.TIMESTAMP,
            WSConstants.REFERENCE_LIST,
            WSConstants.SIGNATURE_CONFIRMATION,
            WSConstants.DERIVED_KEY_TOKEN_05_02,
            WSConstants.DERIVED_KEY_TOKEN_05_12,
            WSConstants.SECURITY_CONTEXT_TOKEN_05_02,
            WSConstants.SECURITY_CONTEXT_TOKEN_05_12,
            WSConstants.BINARY_TOKEN,
            WSConstants.ENCRYPTED_DATA);

    static final Set<QName> DISABLED_VALIDATORS = Set.of(
            WSConstants.SAML_TOKEN,
            WSConstants.SAML2_TOKEN,
            WSConstants.SIGNATURE,
            WSConstants.TIMESTAMP);

    static WSSConfig buildRestrictedWssConfig(boolean utWithCallbacks) {
        WSSConfig wssConfig = WSSConfig.getNewInstance();
        for (QName disabled : DISABLED_PROCESSORS) {
            wssConfig.setProcessor(disabled, (Class<?>) null);
        }
        for (QName disabledValidator : DISABLED_VALIDATORS) {
            wssConfig.setValidator(disabledValidator, (Class<?>) null);
        }
        wssConfig.setProcessor(WSConstants.USERNAME_TOKEN, UsernameTokenProcessor.class);
        if (!utWithCallbacks) {
            wssConfig.setValidator(WSConstants.USERNAME_TOKEN, new NoOpValidator());
        }
        return wssConfig;
    }

    void success(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromRequest(request);
        OscarLog oscarLog = new OscarLog();
        oscarLog.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        oscarLog.setAction(WS_LOGIN_SUCCESS);
        oscarLog.setIp(request.getRemoteAddr());
        LogAction.addLogSynchronous(oscarLog);
    }

    void failure(String ip) {
        FailureAuditBudget.Decision decision = failureAuditBudget.admit(ip);
        if (decision == FailureAuditBudget.Decision.SUPPRESS) {
            return;
        }
        // Guard the audit write so a logging failure cannot replace the mapped 401/400 fault status.
        try {
            OscarLog oscarLog = new OscarLog();
            oscarLog.setIp(ip);
            if (decision == FailureAuditBudget.Decision.AUDIT) {
                oscarLog.setAction(WS_LOGIN_FAILURE);
            } else {
                String scope = decision == FailureAuditBudget.Decision.SUPPRESS_ADDRESS_FROM_NOW
                        ? "per-address limit reached"
                        : "server-wide limit reached";
                oscarLog.setAction(WS_LOGIN_FAILURES_SUPPRESSED);
                oscarLog.setContent(scope);
                logger.warn("Failed SOAP WS-Security authentications exceeded the audit budget ({}); "
                        + "further WS_LOGIN_FAILURE rows are suppressed for up to {}s",
                        scope, FailureAuditBudget.WINDOW_MILLIS / 1000);
            }
            LogAction.addLogSynchronous(oscarLog);
        } catch (Exception auditFailure) {
            logger.error("Failed to write SOAP WS_LOGIN_FAILURE audit entry", auditFailure);
        }
    }

    static int status(WSSecurityException wss) {
        return switch (wss.getErrorCode()) {
            case FAILED_AUTHENTICATION, SECURITY_TOKEN_UNAVAILABLE ->
                    HttpServletResponse.SC_UNAUTHORIZED;
            // FAILED_CHECK is "the signature or decryption was invalid" -- i.e. inbound
            // verification of client-supplied data failed. Mapped to 400 (not 401)
            // deliberately: it avoids disclosing whether the credentials were structurally
            // invalid versus recognized-but-wrong.
            case MESSAGE_EXPIRED, INVALID_SECURITY, INVALID_SECURITY_TOKEN,
                 UNSUPPORTED_SECURITY_TOKEN, UNSUPPORTED_ALGORITHM, FAILED_CHECK ->
                    HttpServletResponse.SC_BAD_REQUEST;
            // FAILED_SIGNATURE ("Signature creation failed"), FAILED_ENCRYPTION, FAILURE,
            // SECURITY_ERROR and anything else are server-side or not reliably attributable
            // to the request -> treat as an unexpected server error.
            default -> HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        };
    }
}
