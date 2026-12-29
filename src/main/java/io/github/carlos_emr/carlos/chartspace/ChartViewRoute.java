/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The links between the two chart views: the legacy eChart ({@code encounter/IncomingEncounter})
 * and ChartSpace ({@code encounter/chartspace}).
 *
 * <p>A provider who chose ChartSpace in Preferences &gt; eChart is sent there from the legacy
 * entry point. The encounter context the caller sent (appointment, reason, encounter type and so
 * on) travels along, so ChartSpace's "Open legacy eChart" link can open the same encounter the
 * provider asked for. {@value #VIEW_PARAMETER}={@value #LEGACY} on that link keeps the legacy
 * entry point from sending the provider straight back.</p>
 *
 * <p>Only the {@link #CONTEXT_PARAMETERS} travel, each re-encoded here; the legacy entry point
 * validates those it uses when the link is followed (see {@link #CONTEXT_PARAMETERS} for which).</p>
 *
 * @since 2026-11-30
 */
public final class ChartViewRoute {

    /** Request parameter that selects a chart view for one request. */
    public static final String VIEW_PARAMETER = "chartView";

    /** {@link #VIEW_PARAMETER} value that opens the legacy eChart whatever the preference says. */
    public static final String LEGACY = "legacy";

    /**
     * Request parameter (value {@code true}) asking the legacy eChart for its notes and note editor
     * only: ChartSpace shows the legacy page in a frame under its own boxes, so the legacy header,
     * navbars and CPP boxes are neither loaded nor shown. The legacy redirect chain (Index2.jsp,
     * casemgmt/forward.jsp) carries it to newEncounterLayout.jsp. It changes presentation only; every
     * privilege check is the legacy page's own.
     */
    public static final String NOTES_ONLY_PARAMETER = "chartspaceNotes";

    /**
     * The legacy entry point's encounter-context parameters, carried to ChartSpace and back to the
     * legacy notes frame: the appointment, the note to open ({@code noteId} with its patient,
     * {@code selectId}) and what the program queue and case-management navigation send
     * ({@code userName}, {@code casetoEncounter}, {@code updateParent}).
     * When the frame opens, the legacy entry point ({@code EctIncomingEncounterController}) checks the
     * patient, {@code appointmentNo} (a number, and the patient's own appointment),
     * {@code providerNo} and {@code curProviderNo} (format), and the length and format of
     * {@code reason}, {@code reasonCode}, {@code encType}, {@code userName},
     * {@code appointmentDate}, {@code startTime}, {@code status} and {@code date} (a bad value is
     * refused or dropped). {@code noteId} is passed on only as a number ({@code casemgmt/forward.jsp})
     * and the note editor checks that the note is the patient's. The address goes on naming it after
     * the note was saved again, so the editor opens its newest version, or the provider's draft of
     * it ({@code CaseManagementEntryController.edit()}). The others are not validated on
     * that path: {@code selectId} is compared with the patient only by the POST note-attach path,
     * not when the frame opens, so callers must not rely on any check of it or of
     * {@code casetoEncounter}, {@code updateParent}, {@code providerview}, {@code apptProvider_no}
     * or {@code curDate} (an unparseable date falls back to today).
     * The legacy action refuses values over 255 characters; longer ones are dropped here.
     * The chart's program travels too ({@code programId} or {@code case_program_id} from a program
     * queue, or the window's signed {@code chartContext}): the redirect to ChartSpace happens before
     * the legacy chart records it, and the legacy link and the notes frame would otherwise open under
     * the provider's default program. {@code ChartProgramContext} checks membership and the
     * signature again when either is followed.
     */
    static final List<String> CONTEXT_PARAMETERS = List.of(
            "providerNo", "curProviderNo", "appointmentNo", "reason", "reasonCode", "encType",
            "curDate", "appointmentDate", "startTime", "status", "date", "apptProvider_no", "providerview",
            "noteId", "selectId", "userName",
            "programId", "case_program_id", "casetoEncounter", "updateParent", "chartContext");

    private static final int MAX_CONTEXT_VALUE_LENGTH = 255;
    private static final String CHART_CONTEXT = "chartContext";

    private ChartViewRoute() {
    }

    /**
     * @param request the chart request
     * @return {@code true} when the request asks for the legacy eChart explicitly
     */
    public static boolean legacyRequested(HttpServletRequest request) {
        return LEGACY.equals(request.getParameter(VIEW_PARAMETER));
    }

    /**
     * @param contextPath   the web application context path
     * @param demographicNo the validated patient number
     * @param request       the request whose encounter context travels along
     * @return the ChartSpace URL for the patient, with the encounter context
     */
    public static String chartSpaceUrl(String contextPath, int demographicNo, HttpServletRequest request) {
        return contextPath + "/encounter/chartspace?demographicNo=" + demographicNo + context(request);
    }

    /**
     * @param contextPath   the web application context path
     * @param demographicNo the validated patient number
     * @param request       the request whose encounter context travels along
     * @param chartContext  the ChartSpace window's signed chart context, carried in place of the
     *                      request's own; {@code null} carries the request's
     * @return the legacy eChart URL for the patient, marked so it is not redirected to ChartSpace
     */
    public static String legacyUrl(String contextPath, int demographicNo, HttpServletRequest request,
                                   String chartContext) {
        return contextPath + "/encounter/IncomingEncounter?demographicNo=" + demographicNo
                + "&" + VIEW_PARAMETER + "=" + LEGACY + context(request, chartContext);
    }

    /**
     * @param request a request on the legacy chart's redirect chain
     * @return {@code true} when it asks for the notes-only legacy eChart (ChartSpace's frame)
     */
    public static boolean notesOnlyRequested(HttpServletRequest request) {
        return "true".equals(request.getParameter(NOTES_ONLY_PARAMETER));
    }

    /**
     * @param contextPath   the web application context path
     * @param demographicNo the validated patient number
     * @param request       the request whose encounter context travels along
     * @param chartContext  the ChartSpace window's signed chart context, as for {@link #legacyUrl}
     * @return the legacy eChart URL for ChartSpace's notes frame: the legacy notes and note editor only
     */
    public static String notesUrl(String contextPath, int demographicNo, HttpServletRequest request,
                                  String chartContext) {
        return legacyUrl(contextPath, demographicNo, request, chartContext) + "&" + NOTES_ONLY_PARAMETER + "=true";
    }

    private static String context(HttpServletRequest request) {
        return context(request, null);
    }

    private static String context(HttpServletRequest request, String chartContext) {
        StringBuilder query = new StringBuilder();
        for (String name : CONTEXT_PARAMETERS) {
            String value = CHART_CONTEXT.equals(name) && chartContext != null ? chartContext : request.getParameter(name);
            if (value == null || value.isEmpty() || value.length() > MAX_CONTEXT_VALUE_LENGTH) {
                continue;
            }
            query.append('&').append(name).append('=').append(URLEncoder.encode(value, StandardCharsets.UTF_8));
        }
        return query.toString();
    }
}
