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
 * Modifications by CARLOS Contributors, 2026: extracted shared BC billing session, WCB ownership,
 * and plain-text refusal helpers from BillingCreateBillingController and BillingSaveBillingController.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Shared helpers for the BC billing setup, review, and save controllers: expired-session plain-text
 * refusals, localized direct-response bundle lookups, and WorkSafeBC form ownership checks.
 *
 * <p>Kept out of the controllers so no controller depends on another controller class, and written
 * directly as {@code text/plain;charset=UTF-8} with {@code X-Content-Type-Options: nosniff} so the
 * container error-page mapping does not replace the localized operator text.</p>
 *
 * @since 2026-12-31
 */
final class BcBillingSessionSupport {

    private static final Logger log = MiscUtils.getLogger();
    private static final String BILLING_SESSION_EXPIRED_KEY = "billing.billingSave.sessionExpired";
    private static final String BILLING_SESSION_EXPIRED_FALLBACK = "Billing session expired.";
    private static final String X_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    private static final String NOSNIFF = "nosniff";

    private BcBillingSessionSupport() {
    }

    /**
     * Sends a bad-request plain-text response for a BC billing request whose bill is no longer open:
     * an expired session, a replayed submit, or a window whose bill was dropped for newer ones
     * ({@link BcBillStaging}).
     *
     * @param request HttpServletRequest the rejected billing request
     * @param response HttpServletResponse the response to write the plain-text refusal to
     * @throws IOException if writing the response body fails
     */
    static void rejectExpiredBillingSession(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        log.warn("Rejected a BC billing request because its bill is no longer open: method={}, uri={}, remote={}",
                LogSafe.sanitize(request.getMethod()),
                LogSafe.sanitizeUri(request.getRequestURI()),
                LogSafe.sanitize(request.getRemoteAddr()));
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        preparePlainTextRejection(response);
        writeBody(request, response,
                message(request.getLocale(), BILLING_SESSION_EXPIRED_KEY, BILLING_SESSION_EXPIRED_FALLBACK));
    }

    /**
     * Returns the WorkSafeBC form named by {@code wcbId} only when it belongs to {@code patient}.
     *
     * <p>The bill form lists only that patient's forms; returning another patient's form would bill
     * it, and send its report to WorkSafeBC, for this patient.</p>
     *
     * @param dao BillingmasterDAO used to load the WCB form
     * @param wcbId String the requested WCB form id
     * @param patient Integer the demographic number of the bill's patient
     * @return WCB the matching form, or {@code null} for a malformed id, a missing form, or another
     *         patient's form
     */
    static WCB patientsWcbForm(BillingmasterDAO dao, String wcbId, Integer patient) {
        if (wcbId == null || !wcbId.matches("[1-9]\\d{0,8}")) {
            return null;
        }
        WCB form = dao.getWCBForm(wcbId);
        return form != null && Integer.valueOf(form.getDemographic_no()).equals(patient) ? form : null;
    }

    /**
     * Resolves short direct-response messages from the {@code oscarResources} bundle used by the
     * billing JSPs: preferred locale, then English, then the supplied fallback.
     *
     * @param locale Locale preferred request locale, or {@code null} for English
     * @param key String resource bundle key
     * @param fallback String fallback message when the bundle or key is missing
     * @return String the resolved message text
     */
    static String message(Locale locale, String key, String fallback) {
        Locale effectiveLocale = locale == null ? Locale.ENGLISH : locale;
        String localized = messageFromBundle(effectiveLocale, key);
        if (localized != null) {
            return localized;
        }

        if (!Locale.ENGLISH.getLanguage().equals(effectiveLocale.getLanguage())) {
            String english = messageFromBundle(Locale.ENGLISH, key);
            if (english != null) {
                return english;
            }
        }
        return fallback;
    }

    /**
     * Sets UTF-8 {@code text/plain} and {@code X-Content-Type-Options: nosniff} headers on a direct
     * refusal response so browsers never interpret the body as HTML.
     *
     * @param response HttpServletResponse the response to configure
     */
    static void preparePlainTextRejection(HttpServletResponse response) {
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader(X_CONTENT_TYPE_OPTIONS, NOSNIFF);
    }

    /**
     * Writes a direct billing-rejection body after the caller has selected status and content type,
     * falling back to the output stream when an upstream wrapper has already obtained it.
     *
     * @param request HttpServletRequest used only for sanitized diagnostics
     * @param response HttpServletResponse the response to write to
     * @param body String the plain-text response body
     * @throws IOException if writing the response body fails
     */
    static void writeBody(HttpServletRequest request, HttpServletResponse response, String body) throws IOException {
        try {
            response.getWriter().write(body); // nosemgrep: java.servlets.security.servletresponse-writer-xss.servletresponse-writer-xss, java.servlets.security.servletresponse-writer-xss-deepsemgrep.servletresponse-writer-xss-deepsemgrep, java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- every caller has set text/plain with nosniff (preparePlainTextRejection), so a browser never reads the body as HTML
        } catch (IllegalStateException writerUnavailable) {
            log.warn("Response writer unavailable while writing BC billing rejection body; "
                            + "falling back to output stream: method={}, uri={}, remote={}, trace={}",
                    LogSafe.sanitize(request.getMethod()),
                    LogSafe.sanitizeUri(request.getRequestURI()),
                    LogSafe.sanitize(request.getRemoteAddr()),
                    LogSafe.exceptionTrace(writerUnavailable));
            response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8)); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- plain text with nosniff, as above
        }
    }

    private static String messageFromBundle(Locale locale, String key) {
        ResourceBundle bundle;
        try {
            bundle = ResourceBundle.getBundle("oscarResources", locale);
        } catch (MissingResourceException e) {
            log.warn("Missing billing save resource bundle: locale={}",
                    LogSafe.sanitize(String.valueOf(locale)));
            return null;
        }

        try {
            return bundle.getString(key);
        } catch (MissingResourceException e) {
            log.warn("Missing billing save resource bundle key: key={}, locale={}",
                    LogSafe.sanitize(key), LogSafe.sanitize(String.valueOf(locale)));
            return null;
        }
    }
}
