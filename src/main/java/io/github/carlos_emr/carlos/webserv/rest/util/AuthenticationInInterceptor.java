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
package io.github.carlos_emr.carlos.webserv.rest.util;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.ResponseBuilder;
import jakarta.ws.rs.core.Response.Status;

import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor.FailureAuditBudget;

/**
 * Admits a call to the session REST surface ({@code /ws/rs}) only when the caller's existing HTTP session
 * holds a signed-in user; anyone else gets a 401.
 *
 * <p>Runs in {@link Phase#READ}, ahead of CXF's {@code JAXRSInInterceptor} ({@link Phase#UNMARSHAL}),
 * matching {@code OAuthInterceptor}. Unauthenticated requests (valid routes, nonexistent routes,
 * unsupported HTTP methods, {@code OPTIONS}, unsupported {@code Content-Type}, or malformed JSON/XML
 * bodies) therefore fail with a uniform 401 before route dispatch, content negotiation, or
 * Jackson/JAXB body unmarshalling can execute.</p>
 *
 * <p>Refusing must cost an anonymous caller as little as possible: the lookup never creates a
 * session, and the synchronous {@code REST WS: NOT AUTHORIZED} audit rows are bounded per client address
 * and server-wide by a {@link FailureAuditBudget} with the same limits {@code OAuthInterceptor} applies to
 * {@code /ws/services}. When the budget closes, one {@code REST WS: NOT AUTHORIZED SUPPRESSED} row records
 * it, so the audit trail still shows a flood without one database write per request.</p>
 */
public class AuthenticationInInterceptor extends AbstractPhaseInterceptor<Message> {

    private static final Logger logger = MiscUtils.getLogger();

    /** OscarLog action for one refused call. */
    private static final String NOT_AUTHORIZED = "REST WS: NOT AUTHORIZED";
    /** OscarLog action recorded once when {@link FailureAuditBudget} starts dropping refusal rows. */
    private static final String NOT_AUTHORIZED_SUPPRESSED = "REST WS: NOT AUTHORIZED SUPPRESSED";

    private final FailureAuditBudget failureAuditBudget;

    public AuthenticationInInterceptor() {
        this(new FailureAuditBudget());
    }

    AuthenticationInInterceptor(FailureAuditBudget failureAuditBudget) {
        super(Phase.READ);
        this.failureAuditBudget = failureAuditBudget;
    }

    private static HttpServletRequest servletRequest(Message message) {
        return (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
    }

    @Override
    public void handleMessage(Message message) throws Fault {
        // WADL / service metadata is NOT exempt from authentication. Serving it
        // to anonymous callers enumerates every REST resource and its paths;
        // an authenticated client still receives it through the check below.
        HttpServletRequest request = servletRequest(message);
        LoggedInInfo info = request == null ? null : LoggedInInfo.getLoggedInInfoFromSession(request);
        boolean isAuthenticated = info != null && (info.getLoggedInProvider() != null || info.getLoggedInSecurity() != null);
        if (isAuthenticated) {
            return;
        }

        logAccessError(request);

        ResponseBuilder builder = Response.status(Status.UNAUTHORIZED);
        builder.type(MediaType.TEXT_XML);
        builder.entity("<error>Not authorized</error>");
        message.getExchange().put(Response.class, builder.build());
    }

    private void logAccessError(HttpServletRequest request) {
        String ip = request == null ? null : request.getRemoteAddr();
        FailureAuditBudget.Decision decision = failureAuditBudget.admit(ip);
        if (decision == FailureAuditBudget.Decision.SUPPRESS) {
            return;
        }
        // Guard the audit write so a logging failure cannot replace the intended 401 with an error.
        try {
            OscarLog oscarLog = new OscarLog();
            oscarLog.setIp(ip);
            if (decision == FailureAuditBudget.Decision.AUDIT) {
                oscarLog.setAction(NOT_AUTHORIZED);
                if (request != null) {
                    oscarLog.setContent(request.getRequestURL().toString());
                    String consumerKey = request.getParameter("oauth_consumer_key");
                    oscarLog.setData("oauth_consumer_key=" + (consumerKey == null ? "" : LogSafe.sanitize(consumerKey)));
                }
            } else {
                String scope = decision == FailureAuditBudget.Decision.SUPPRESS_ADDRESS_FROM_NOW
                        ? "per-address limit reached" : "server-wide limit reached";
                oscarLog.setAction(NOT_AUTHORIZED_SUPPRESSED);
                oscarLog.setContent(scope);
                logger.warn("Unauthenticated /ws/rs calls exceeded the audit budget ({}); further "
                        + "REST WS: NOT AUTHORIZED rows are suppressed for up to {}s",
                        scope, FailureAuditBudget.WINDOW_MILLIS / 1000);
            }
            LogAction.addLogSynchronous(oscarLog);
        } catch (Exception e) {
            logger.error("Failed to write REST WS: NOT AUTHORIZED audit entry", e);
        }
    }
}
