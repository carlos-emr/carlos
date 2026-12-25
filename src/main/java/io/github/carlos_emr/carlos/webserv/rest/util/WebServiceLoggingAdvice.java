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
package io.github.carlos_emr.carlos.webserv.rest.util;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.core.Response;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.GenericRestResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.apache.logging.log4j.Logger;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.log.LogAction;


// TODO Consider moving this configuration into XML
// TODO Consider dropping this in favour of POJO aspects
// This needs a bit of work. The output looks like
//  "2013-04-25 14:44:34,884 INFO  [WebServiceLoggingAdvice:66] Logging access for execution(OscarSearchResponse io.github.carlos_emr.carlos.rest.webserv.PharmacyService.getPharmacies(Integer,Integer))"
// which isn't very informative..but it's a first stab.


/**
 * Writes the access audit record of every REST service call.
 *
 * <p><strong>Transaction boundary.</strong> The audit record is not part of the resource's own
 * transaction, in either direction: a resource transaction that rolls back must still leave its
 * {@code FAILURE} record, and the audit insert must never run on the resource's connection. A
 * resource method annotated {@code @Transactional(readOnly = true)} holds a connection MariaDB
 * refuses to write on, so an insert joining it fails, marks the shared transaction rollback-only
 * and turns a successful read into an HTTP 500. Two things keep the record apart:</p>
 * <ol>
 *   <li>{@link #ORDER} puts this advice outside the transaction advisor, so the record is written
 *       after the resource transaction has committed or rolled back, and a failed commit is
 *       recorded as a failure. Spring orders an unordered aspect <em>inside</em> the transaction
 *       advisor, which is what this must not fall back to.</li>
 *   <li>The record is written through
 *       {@link LogAction#addLogSynchronousInNewTransaction(OscarLog)}, which opens a transaction
 *       of its own. That holds even if a transaction is open around this advice after all.</li>
 * </ol>
 */
@Aspect
@Component
@Order(WebServiceLoggingAdvice.ORDER)
public class WebServiceLoggingAdvice {

    /**
     * Precedence of this advice on a REST resource proxy: ahead of (outside) every other advisor,
     * the transaction advisor in particular. {@code <tx:annotation-driven>} in
     * {@code applicationContext.xml} and {@code spring_jpa.xml} declares that advisor's order; it
     * must stay numerically greater than this value.
     */
    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 100;

    private static Logger logger = MiscUtils.getLogger();

    /** Audit provider for a call with no authenticated caller. */
    private static final String NO_AUTHENTICATED_CALLER = "N/A";

    /** Width of log.content in the deployed MariaDB schema. */
    private static final int CONTENT_LIMIT = 80;

    @Pointcut("execution(public * io.github.carlos_emr.carlos.webserv.rest.*.*(..))")
    public void pointcut() {
        // Pointcut marker only; AspectJ never executes this body.
    }

    private String getServiceCallDescription(ProceedingJoinPoint joinpoint) {
        Signature signature = joinpoint.getSignature();
        String type = signature.getDeclaringType().getSimpleName();
        String methodName = signature.getName();
        return type + "." + methodName;
    }

    /**
     * Writes one {@link OscarLog} audit record per REST call, for success and for failure.
     *
     * <p>The record's provider is the authenticated caller, resolved once before the service runs
     * (see {@link #resolveAuditProviderNo(HttpServletRequest)}), or {@code "N/A"} when there is
     * none. Resolving the caller never creates a session and never changes the call's outcome.</p>
     */
    @Around("execution(public * io.github.carlos_emr.carlos.webserv.rest.*.*(..))")
    public Object logAccess(ProceedingJoinPoint joinpoint) throws Throwable {
        // Log only the service.method name (never the joinpoint argument values, which can
        // carry PHI or OAuth-derived context) and only at DEBUG so this diagnostic logging is
        // disabled in production by default. The access record itself is still captured in the
        // OscarLog audit store below.
        if (logger.isDebugEnabled()) {
            logger.debug("REST WS access: {}", getServiceCallDescription(joinpoint));
        }

        // Resolved before proceed() and outside the try: an audit lookup failure after a successful
        // call would otherwise be caught below, recorded as FAILURE and rethrown to the client.
        HttpServletRequest request = currentRequest();
        String providerNo = resolveAuditProviderNo(request);

        Object result;
        try {
            result = joinpoint.proceed();
        } catch (Throwable t) {
            logger.debug("WS Failure", t);

            logAccess(joinpoint, "REST WS: FAILURE: " + getServiceCallDescription(joinpoint), request, providerNo,
                    false);
            throw t;
        }
        // Outside the try: by now the resource transaction has committed, so a problem writing the
        // success record must not be reported as a FAILURE of the call, let alone rethrown.
        logAccess(joinpoint, "REST WS: " + getServiceCallDescription(joinpoint), request, providerNo,
                answered(result));
        return result;
    }

    /** Resources report most refusals and failures in the result they return, not by throwing. */
    private static boolean answered(Object result) {
        if (result instanceof Response response) {
            return response.getStatus() < Response.Status.BAD_REQUEST.getStatusCode();
        }
        return !(result instanceof GenericRestResponse<?, ?, ?> response)
                || response.getStatus() != GenericRestResponse.ResponseStatus.ERROR;
    }

    private HttpServletRequest currentRequest() {
        Message currentMessage = PhaseInterceptorChain.getCurrentMessage();
        return (HttpServletRequest) currentMessage.get("HTTP.REQUEST");
    }

    /**
     * Resolves the audit author in the same order as {@code AbstractServiceImpl.getLoggedInInfo()}:
     * the request principal first (set by {@code OAuthInterceptor} / {@code WsUtils}), then an
     * existing session (the {@code /ws/rs} surface).
     *
     * <p>Uses {@code getSession(false)}: {@code LoggedInInfo.getLoggedInInfoFromSession(HttpServletRequest)}
     * would create a session for every OAuth call just to audit it (issue #3446).</p>
     *
     * @return the caller's provider number, or {@code "N/A"} with no caller, no provider number, or an
     *     invalidated session
     */
    private String resolveAuditProviderNo(HttpServletRequest request) {
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromRequest(request);
        if (info == null) {
            HttpSession session = request.getSession(false);
            if (session == null) {
                return NO_AUTHENTICATED_CALLER;
            }
            try {
                info = LoggedInInfo.getLoggedInInfoFromSession(session);
            } catch (IllegalStateException _) {
                // The session was invalidated or expired after the container handed it over; there
                // is no caller left to attribute the call to.
                return NO_AUTHENTICATED_CALLER;
            }
        }
        String providerNo = info == null ? null : info.getLoggedInProviderNo();
        // Checked here because OscarLog.setProviderNo trims blanks to null, which would store NULL.
        return StringUtils.isBlank(providerNo) ? NO_AUTHENTICATED_CALLER : providerNo;
    }

    /**
     * Writes one audit record in a transaction of its own. Never throws: the outcome of the audited
     * call, whether its result or the exception it failed with, is what the client must receive.
     *
     * @param answered boolean whether the call gave the caller what it asked for. Only then does the record carry
     *     the patient in its patient column: the recent-patient lists count each such record as an opened chart. The
     *     record of a refused or failed call names the patient in its data.
     */
    private void logAccess(ProceedingJoinPoint joinpoint, String action, HttpServletRequest request,
                           String providerNo, boolean answered) {
        try {
            OscarLog log = new OscarLog();
            log.setAction(action);
            log.setProviderNo(providerNo);

            log.setIp(request.getRemoteAddr());
            String url = request.getRequestURL().toString();
            String identifiers = RestAuditIdentifiers.describe(request);
            if (answered) {
                log.setDemographicId(RestAuditIdentifiers.patient(joinpoint, request));
            }
            if (url.codePointCount(0, url.length()) > CONTENT_LIMIT) {
                // Keep the searchable prefix and put the complete URL (without the query)
                // in the same audit row's TEXT column. Never split a surrogate pair.
                String suffix = "...";
                log.setContent(url.substring(0, url.offsetByCodePoints(0, CONTENT_LIMIT - suffix.length())) + suffix);
                log.setData((identifiers == null ? "" : identifiers + "\n") + "URL=" + url);
            } else {
                log.setContent(url);
                log.setData(identifiers);
            }

            LogAction.addLogSynchronousInNewTransaction(log);
        } catch (RuntimeException e) {
            // LogAction reports a failed insert itself; this is a failure to build the record. Only the
            // action and the exception type: the request URL and parameters may identify a patient.
            logger.error("REST audit entry not written: action={}, cause={}", LogSafe.sanitize(action),
                    e.getClass().getName());
        }
    }

}
