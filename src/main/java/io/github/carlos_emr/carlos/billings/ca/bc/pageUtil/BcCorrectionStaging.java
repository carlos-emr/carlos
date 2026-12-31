/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.Serializable;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import io.github.carlos_emr.BillingBean;
import io.github.carlos_emr.BillingDataBean;
import io.github.carlos_emr.BillingPatientDataBean;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.web.util.WebUtils;

/**
 * Holds each validated BC billing correction under its own key while it moves from validation
 * ({@code billingCorrectionValid.jsp}) through review ({@code billingCorrectionReview.jsp}) to the
 * submit (issue #7114).
 *
 * <p>The correction used to be three login-wide session attributes ({@code billing},
 * {@code billingDataBean}, {@code billingPatientDataBean}). With two invoices being corrected in two
 * windows, the second validation replaced the first, so pressing Submit on the first window's
 * review applied the second window's correction and the first was never saved. Each correction is
 * now staged under a random key that its review page carries ({@value #KEY_PARAMETER}), and the
 * submit reads exactly that correction. A missing, malformed or dropped key finds nothing, never
 * another window's correction. A submitted correction is removed, so a re-post of its review finds
 * nothing to apply.</p>
 *
 * <p>Each staged correction also carries the state of the stored invoice that the correction was
 * started from ({@link BillingCorrectionSubmitService#rowState}); the submit refuses to apply it
 * over an invoice that has changed since. The session holds at most {@value #MAX_ENTRIES}
 * corrections; staging another drops the oldest. As in {@link BcBillStaging}, the map in the
 * session is replaced, never changed in place, and every change happens under the session
 * mutex.</p>
 *
 * @since 2026-12-09
 */
public final class BcCorrectionStaging {

    /** Form and query parameter carrying a correction's key. */
    public static final String KEY_PARAMETER = "correctionKey";

    /**
     * The request attribute holding the invoice number as {@link ViewBillingCorrectionController} read it,
     * an {@link Integer}, set only when {@code billing_no} is one. The page parses no number itself: with none
     * set (absent, empty as "Correct Another One" sends it, not digits, or past the largest invoice number) it
     * only asks for an invoice. When it parsed the text itself, most of those failed with HTTP 500, as in
     * OSCAR 19.
     */
    public static final String INVOICE_NUMBER_ATTRIBUTE = "correctionInvoiceNumber";

    /** Form field and request attribute carrying the invoice's state from the entry page. */
    public static final String ROW_STATE_ATTRIBUTE = "correctionRowState";

    /** Request attribute telling the result page that the correction was not applied. */
    static final String ERROR_ATTRIBUTE = "correctionError";

    /** Request attribute telling the result page that the correction was no longer staged. */
    static final String EXPIRED_ATTRIBUTE = "correctionExpired";

    /** Open corrections per session; staging another drops the oldest. */
    public static final int MAX_ENTRIES = 8;

    private static final String ATTRIBUTE = BcCorrectionStaging.class.getName() + ".corrections";

    /** 16 random bytes, URL-safe Base64 without padding. */
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{22}");

    /** At most the ten digits of {@link Integer#MAX_VALUE}, the largest invoice number. */
    private static final Pattern INVOICE_NUMBER = Pattern.compile("\\d{1,10}");

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * One validated correction.
     *
     * @param billing the corrected service lines
     * @param data the corrected invoice header, including the invoice number
     * @param patient the patient fields shown on the review page
     * @param rowState the stored invoice's state when the correction was started, or null when it
     *        could not be read (the submit then refuses the correction)
     */
    public record StagedCorrection(BillingBean billing, BillingDataBean data, BillingPatientDataBean patient,
                                   String rowState) implements Serializable {
    }

    private BcCorrectionStaging() {
    }

    /**
     * Stages a validated correction.
     *
     * @return the new correction's key, for the review page's URL and its Submit form
     */
    public static String stage(HttpServletRequest request, StagedCorrection correction) {
        String key = newKey();
        HttpSession session = request.getSession();
        synchronized (WebUtils.getSessionMutex(session)) {
            LinkedHashMap<String, StagedCorrection> next = new LinkedHashMap<>(corrections(session));
            next.put(key, correction);
            Iterator<String> oldest = next.keySet().iterator();
            while (next.size() > MAX_ENTRIES) {
                oldest.next();
                oldest.remove();
            }
            session.setAttribute(ATTRIBUTE, Collections.unmodifiableMap(next));
        }
        return key;
    }

    /**
     * The correction this request names by its {@value #KEY_PARAMETER} parameter.
     *
     * @return the correction, or null when the request names none that is still staged
     */
    public static StagedCorrection find(HttpServletRequest request) {
        String key = request.getParameter(KEY_PARAMETER);
        HttpSession session = request.getSession(false);
        if (!isKey(key) || session == null) {
            return null;
        }
        return corrections(session).get(key);
    }

    /**
     * Drops the correction this request names; does nothing when it names none, or when its session
     * has ended.
     */
    public static void remove(HttpServletRequest request) {
        String key = request.getParameter(KEY_PARAMETER);
        HttpSession session = request.getSession(false);
        if (!isKey(key) || session == null) {
            return;
        }
        try {
            synchronized (WebUtils.getSessionMutex(session)) {
                Map<String, StagedCorrection> current = corrections(session);
                if (!current.containsKey(key)) {
                    return;
                }
                LinkedHashMap<String, StagedCorrection> next = new LinkedHashMap<>(current);
                next.remove(key);
                session.setAttribute(ATTRIBUTE, Collections.unmodifiableMap(next));
            }
        } catch (IllegalStateException invalidated) {
            // The session ended while the correction was submitted (a logout in another tab), and
            // its staged corrections with it. A correction that already committed must not be
            // answered with an error page.
        }
    }

    /** @return whether {@code key} has the shape of a correction key; says nothing about what is staged */
    public static boolean isKey(String key) {
        return key != null && KEY.matcher(key).matches();
    }

    /**
     * Reads an invoice number as the correction pages send it.
     *
     * @param text the posted number
     * @return the number, or null when the text is not one (blank, not digits, or past
     *         {@link Integer#MAX_VALUE})
     */
    static Integer invoiceNumber(String text) {
        String trimmed = text == null ? "" : text.trim();
        if (!INVOICE_NUMBER.matcher(trimmed).matches()) {
            return null;
        }
        long number = Long.parseLong(trimmed);
        return number > Integer.MAX_VALUE ? null : (int) number;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, StagedCorrection> corrections(HttpSession session) {
        Object value = session.getAttribute(ATTRIBUTE);
        return value instanceof Map<?, ?> map ? (Map<String, StagedCorrection>) map : Map.of();
    }

    private static String newKey() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
