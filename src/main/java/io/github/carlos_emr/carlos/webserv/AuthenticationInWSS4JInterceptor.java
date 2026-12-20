/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.util.HashMap;
import java.util.Set;

import javax.security.auth.callback.Callback;
import javax.security.auth.callback.CallbackHandler;
import javax.xml.namespace.QName;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.cxf.binding.soap.SoapFault;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.apache.cxf.ws.security.wss4j.WSS4JInInterceptor;
import org.apache.logging.log4j.Logger;
import org.apache.wss4j.common.WSS4JConstants;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.engine.WSSecurityEngine;
import org.apache.wss4j.dom.handler.WSHandlerConstants;
import org.apache.wss4j.dom.processor.UsernameTokenProcessor;
import org.apache.wss4j.dom.validate.NoOpValidator;
import org.springframework.beans.factory.annotation.Autowired;
import jakarta.annotation.PostConstruct;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor.FailureAuditBudget;

import io.github.carlos_emr.carlos.log.LogAction;

/**
 * Inbound WS-Security interceptor enforcing UsernameToken authentication on CARLOS SOAP
 * services.
 *
 * <p>Hardened against pre-authentication parser and database exhaustion (issues #6592 / #6854):</p>
 * <ul>
 *   <li>Uses a restricted {@link WSSConfig} registering only {@link UsernameTokenProcessor} and
 *       disabling SAML, XML Signature, EncryptedKey, EncryptedData, BinarySecurityToken,
 *       Timestamp, and derived/context token processors so untrusted pre-auth headers cannot
 *       invoke OpenSAML or XML crypto processors.</li>
 *   <li>Bounds synchronous {@code WS_LOGIN_FAILURE} audit inserts per client address and
 *       server-wide with {@link FailureAuditBudget}, matching {@code OAuthInterceptor} and
 *       {@code AuthenticationInInterceptor}.</li>
 * </ul>
 */
public class AuthenticationInWSS4JInterceptor extends WSS4JInInterceptor implements CallbackHandler {
    private static final Logger logger = MiscUtils.getLogger();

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

    /**
     * Lazily initializes and caches the two immutable-in-use restricted {@link WSSConfig}
     * instances once per JVM so concurrent SOAP requests do not serialize on
     * {@code synchronized WSSConfig.init()} inside {@link WSSConfig#getNewInstance()}.
     */
    private static final class RestrictedWssConfigHolder {
        static final WSSConfig WITH_CALLBACKS = buildRestrictedWssConfig(true);
        static final WSSConfig WITHOUT_CALLBACKS = buildRestrictedWssConfig(false);

        private RestrictedWssConfigHolder() {
        }
    }

    private final FailureAuditBudget failureAuditBudget;

    @Autowired
    private OscarUsernameTokenValidator oscarUsernameTokenValidator;

    public AuthenticationInWSS4JInterceptor() {
        this(new FailureAuditBudget());
    }

    /**
     * Package-private constructor allowing unit tests to supply a deterministic
     * {@link FailureAuditBudget} clock.
     *
     * @param failureAuditBudget FailureAuditBudget the failure audit rate budget
     */
    AuthenticationInWSS4JInterceptor(FailureAuditBudget failureAuditBudget) {
        // Properties will be set in initialize() after dependency injection
        this.failureAuditBudget = failureAuditBudget;
    }

    @PostConstruct
    public void initialize() {
        HashMap<String, Object> properties = new HashMap<String, Object>();
        properties.put(WSHandlerConstants.ACTION, WSHandlerConstants.USERNAME_TOKEN);
        properties.put(WSHandlerConstants.PASSWORD_TYPE, WSS4JConstants.PW_TEXT);
        properties.put(WSHandlerConstants.PW_CALLBACK_REF, this);

        setProperties(properties);
    }

    /**
     * Returns a {@link WSSecurityEngine} backed by a cached restricted {@link WSSConfig} that
     * enables only {@link UsernameTokenProcessor} and disables all other default WS-Security
     * processors.
     *
     * @param utWithCallbacks boolean whether UsernameToken validation runs with callbacks enabled
     * @return WSSecurityEngine engine configured with the cached restricted {@link WSSConfig}
     */
    @Override
    protected WSSecurityEngine getSecurityEngine(boolean utWithCallbacks) {
        WSSConfig wssConfig = utWithCallbacks
                ? RestrictedWssConfigHolder.WITH_CALLBACKS
                : RestrictedWssConfigHolder.WITHOUT_CALLBACKS;
        WSSecurityEngine engine = new WSSecurityEngine();
        engine.setWssConfig(wssConfig);
        return engine;
    }

    /**
     * Builds a restricted {@link WSSConfig} permitting only {@link WSConstants#USERNAME_TOKEN}
     * processing while explicitly disabling SAML, XML Signature, encryption, BinarySecurityToken,
     * Timestamp, and context/derived token processors.
     *
     * @return WSSConfig restricted configuration for pre-auth SOAP security processing
     */
    static WSSConfig createRestrictedWssConfig() {
        return buildRestrictedWssConfig(true);
    }

    private static WSSConfig buildRestrictedWssConfig(boolean utWithCallbacks) {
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

    @Override
    public void handleMessage(SoapMessage message) {
        HttpServletRequest request = (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
        if (request == null) return; // it's an outgoing request
        String ip = request.getRemoteAddr();

        // Ensure our custom validator is used for this message
        message.put("ws-security.ut.validator", oscarUsernameTokenValidator);

        try {
            performSecurityCheck(message);

            // if it gets here that means it succeeded
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromRequest(request);

            OscarLog oscarLog = new OscarLog();
            oscarLog.setProviderNo(loggedInInfo.getLoggedInProviderNo());
            oscarLog.setAction(WS_LOGIN_SUCCESS);
            oscarLog.setIp(ip);
            LogAction.addLogSynchronous(oscarLog);
        } catch (SoapFault e) {
            logger.debug("exception thrown", e);

            auditAuthFailure(ip);

            // Map the WS-Security failure to the most appropriate HTTP status so the
            // Soap*FaultOutInterceptor propagates it as the response code; otherwise CXF
            // defaults the fault to HTTP 500 and bad credentials read as a server error.
            // CXF has already replaced the fault body with a safe (obscured) message, so
            // only the status code is differentiated here -- no extra detail is leaked.
            e.setStatusCode(resolveFaultStatusCode(e));

            throw e;
        }
    }

    private void auditAuthFailure(String ip) {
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

    /**
     * Runs the inbound WS-Security processing (delegates to {@link WSS4JInInterceptor}).
     * Extracted as a seam so the surrounding authentication logging and HTTP status
     * mapping can be unit-tested without standing up a full CXF/WSS4J SOAP pipeline.
     */
    protected void performSecurityCheck(SoapMessage message) {
        super.handleMessage(message);
    }

    /**
     * Maps a WS-Security processing failure to an HTTP status without disclosing which
     * check failed:
     * <ul>
     *   <li>401 for authentication failures (bad/absent credentials or token);</li>
     *   <li>400 for client-side malformed, invalid, unsupported, or expired security headers;</li>
     *   <li>500 when the failure cannot be positively attributed to the request (callback,
     *       configuration, or parse errors), so genuine server faults are not mislabelled as
     *       authentication failures.</li>
     * </ul>
     */
    static int resolveFaultStatusCode(SoapFault fault) {
        WSSecurityException wss = findWssCause(fault);
        if (wss == null) {
            return HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        }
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

    private static WSSecurityException findWssCause(Throwable t) {
        for (Throwable cause = t; cause != null; cause = cause.getCause()) {
            if (cause instanceof WSSecurityException wss) {
                return wss;
            }
        }
        return null;
    }

    @Override
    public void handle(Callback[] callbacks) {
        // do nothing
    }
}
