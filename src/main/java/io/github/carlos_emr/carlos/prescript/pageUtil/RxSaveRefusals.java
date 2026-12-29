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

package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ResourceBundle;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * The answers to a prescription edit or save that was refused, or whose outcome is not known. The cards
 * of the prescribing pages read them as JSON; the full-page form shows them as a page.
 */
final class RxSaveRefusals {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private RxSaveRefusals() {
    }

    /**
     * Answers a request whose rendered draft already has a durable receipt. Nothing is written.
     * A saved draft is reported as already saved only to a request carrying the very fields that
     * save stored. The same draft with other fields is an edit the earlier save never saw: telling
     * the prescriber it is saved would drop the correction, so it gets its own refusal, which says
     * that the earlier version was saved and the changes were not.
     *
     * @param legacyForm   whether the full-page form asked, which shows a page instead of reading JSON
     * @param receipt      the draft's receipt
     * @param sameContent  whether the saved draft stored exactly what this request carries
     * @param acknowledged the saved cards' current revisions when the page keeps them, else {@code null}
     */
    static void reportReceipt(HttpServletRequest request, HttpServletResponse response, boolean legacyForm,
            RxSubmissionReceiptService.Receipt receipt, boolean sameContent, Map<String, String> acknowledged)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        boolean saved = "SAVED".equals(receipt.outcome());
        if (legacyForm) {
            reportLegacyRecovery(request, response, !saved ? "oscarRx.pendingSubmission"
                    : sameContent ? "oscarRx.saveAlreadySaved" : "oscarRx.saveEarlierVersionSaved");
            return;
        }
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("error", !saved ? "RX_SAVE_OUTCOME_UNKNOWN" : sameContent ? "RX_ALREADY_SAVED" : "RX_SAVED_EARLIER_VERSION");
        if (saved) answer.put("scriptId", receipt.scriptId());
        if (saved && sameContent && acknowledged != null && !acknowledged.isEmpty()) answer.put("draftRevisions", acknowledged);
        response.setContentType("application/json");
        OBJECT_MAPPER.writeValue(response.getWriter(), answer);
    }

    /** Shows the text of a message key as the page of a refused full-page form, with a way back to the patient. */
    static void reportLegacyRecovery(HttpServletRequest request, HttpServletResponse response,
            String messageKey) throws IOException {
        var messages = ResourceBundle.getBundle("oscarResources", LocaleUtils.resolveBundleLocale(request));
        reportLegacyHtmlError(request, response, HttpServletResponse.SC_CONFLICT, messages.getString(messageKey));
    }

    static void reportLegacyHtmlError(HttpServletRequest request, HttpServletResponse response, int status,
            String message) throws IOException {
        response.setStatus(status);
        response.setContentType("text/html;charset=UTF-8");
        var messages = ResourceBundle.getBundle("oscarResources", LocaleUtils.resolveBundleLocale(request));
        int patient = RxSessionBeanResolver.requestedDemographicNo(request);
        // A missing or conflicting identifier cannot safely lead back to a patient pad.
        String back = "";
        if (patient > 0) {
            String link = request.getContextPath() + CarlosRxFilter.route(request, "/rx/choosePatient", "/carlosrx/prescribe") + "?demographicNo=" + patient;
            back = "<a href=\"" + SafeEncode.forHtmlAttribute(link) + "\">"
                    + SafeEncode.forHtmlContent(messages.getString("oscarRx.groups.back"))
                    + "</a>";
        }
        response.getWriter().write("<!doctype html><html><meta charset=\"UTF-8\"><body><p role=\"alert\">" // nosemgrep: java.servlets.security.servletresponse-writer-xss.servletresponse-writer-xss -- SafeEncode applies null-safe OWASP encoding to every dynamic value in its HTML context.
                + SafeEncode.forHtmlContent(message)
                + "</p>" + back + "</body></html>");
    }

    /** Refuses a dose range whose minimum is above its maximum. */
    static void reportInvalidDoseRange(HttpServletRequest request, HttpServletResponse response, boolean htmlResponse)
            throws IOException {
        if (htmlResponse) {
            var messages = ResourceBundle.getBundle("oscarResources", LocaleUtils.resolveBundleLocale(request));
            reportLegacyHtmlError(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    messages.getString("SearchDrug.js.doseRangeInvalid"));
            return;
        }
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"INVALID_RX_DOSE_RANGE\"}");
    }

    static void reportDispensingConflict(HttpServletResponse response,
            PrescriptionDispensingFooter.ConflictingInstructionsException conflict) throws IOException {
        response.setHeader("X-Carlos-Rx-Review", "dispensing");
        response.sendError(HttpServletResponse.SC_CONFLICT, conflict.getMessage());
    }

    static void reportDirectionClarification(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json; charset=UTF-8");
        OBJECT_MAPPER.writeValue(response.getWriter(), Map.of("error", "AMBIGUOUS_RX_DIRECTIONS", "message", message));
    }

    /** Answers a save that failed: what was staged is kept, and the page says whether it may be tried again. */
    static void reportIncompleteSave(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (Boolean.TRUE.equals(request.getAttribute("RX_SOURCE_CHANGED"))) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"RX_SOURCE_CHANGED\"}");
            return;
        }
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        response.setContentType("application/json");
        // Only a failed callback with confirmed rollback and a released durable intent is retryable.
        // COMMIT failures retain PENDING or SAVED evidence and always require profile reconciliation.
        response.getWriter().write(Boolean.TRUE.equals(request.getAttribute("RX_SAVE_OUTCOME_UNKNOWN"))
                ? "{\"error\":\"RX_SAVE_OUTCOME_UNKNOWN\"}"
                : "{\"error\":\"INCOMPLETE_RX_SAVE\"}");
    }

    /** Refuses a page whose cards are not the ones that are staged now: another window changed them. */
    static void refuseStaleStash(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"STALE_RX_STASH\"}");
    }
}
