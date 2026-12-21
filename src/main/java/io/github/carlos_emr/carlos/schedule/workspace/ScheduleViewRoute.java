/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Routes between the legacy schedule ({@code /provider/providercontrol}) and the Schedule
 * Workspace ({@code /schedule/workspace}) (#7452), in both directions, carrying the schedule's
 * context parameters.
 *
 * <p>Every carried value is checked against a fixed shape and re-encoded; a value that does not
 * fit is dropped rather than passed along, so neither URL ever repeats request text unchecked.
 * Only paths of this application are built: the redirect target is never taken from the
 * request.</p>
 *
 * <p>{@code scheduleView=legacy} marks a legacy URL so the routing seam never sends it back to the
 * workspace: it is how the workspace's "Open legacy schedule" link works for a provider who chose
 * the workspace.</p>
 *
 * @since 2026-12-21
 */
public final class ScheduleViewRoute {

    /** Request parameter that picks a schedule view for one request. */
    public static final String VIEW_PARAMETER = "scheduleView";

    /** {@link #VIEW_PARAMETER} value that opens the legacy schedule whatever the preference says. */
    public static final String LEGACY = "legacy";

    /** The workspace route, relative to the context path. */
    public static final String WORKSPACE_PATH = "/schedule/workspace";

    /** The legacy schedule route, relative to the context path. */
    public static final String LEGACY_PATH = "/provider/providercontrol";

    /** Workspace mode parameter: {@code day}, {@code week}, {@code month} or {@code timeline}. */
    public static final String MODE_PARAMETER = "mode";

    private static final Pattern NUMBER = Pattern.compile("\\d{1,4}");
    private static final Pattern FLAG = Pattern.compile("[01]");
    private static final Pattern BOOLEAN = Pattern.compile("true|false");
    private static final Pattern PROVIDER = Pattern.compile("[A-Za-z0-9._-]{1,32}");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    private static final Pattern MODE = Pattern.compile("day|week|month|timeline");
    private static final int MAX_TEXT_LENGTH = 255;

    /**
     * The schedule's context parameters, in the order they are written, with the shape each value
     * must have. {@code providerview} and {@code site} carry clinic-entered names (a group or a
     * site), so they are checked as text: no control characters and at most 255 characters.
     */
    private static final Map<String, Pattern> CONTEXT_PARAMETERS = contextParameters();

    private ScheduleViewRoute() {
    }

    private static Map<String, Pattern> contextParameters() {
        Map<String, Pattern> parameters = new LinkedHashMap<>();
        parameters.put("year", NUMBER);
        parameters.put("month", NUMBER);
        parameters.put("day", NUMBER);
        parameters.put("view", FLAG);
        parameters.put("viewall", FLAG);
        parameters.put("weekView", BOOLEAN);
        parameters.put("provider_no", PROVIDER);
        parameters.put("curProvider", PROVIDER);
        parameters.put("providerview", null);
        parameters.put("site", null);
        parameters.put("scheduleNav", FLAG);
        parameters.put("record", TOKEN);
        parameters.put("module", TOKEN);
        return parameters;
    }

    /**
     * @param request a schedule request
     * @return {@code true} when it asks for the legacy schedule explicitly
     */
    public static boolean legacyRequested(HttpServletRequest request) {
        return LEGACY.equals(request.getParameter(VIEW_PARAMETER));
    }

    /**
     * The workspace mode a legacy schedule request stands for.
     *
     * @param displayMode the legacy {@code displaymode} ({@code null}, empty, {@code day} or
     *                    {@code month})
     * @param weekView    the legacy {@code weekView} parameter
     * @return {@code month}, {@code week} or {@code day}
     */
    public static String modeForLegacy(String displayMode, String weekView) {
        if ("month".equals(displayMode)) {
            return "month";
        }
        return "true".equals(weekView) ? "week" : "day";
    }

    /**
     * The workspace URL for a legacy schedule request.
     *
     * @param contextPath the web application context path
     * @param request     the legacy request whose context parameters travel along
     * @return {@code <context>/schedule/workspace?mode=...} with the validated context parameters
     */
    public static String workspaceUrl(String contextPath, HttpServletRequest request) {
        String mode = modeForLegacy(request.getParameter("displaymode"), request.getParameter("weekView"));
        return contextPath + WORKSPACE_PATH + "?" + MODE_PARAMETER + "=" + mode + context(request);
    }

    /**
     * The legacy schedule URL for a workspace request: the same date, view and group, marked
     * {@code scheduleView=legacy} so the routing seam leaves it on the legacy page.
     *
     * @param contextPath the web application context path
     * @param request     the workspace request whose context parameters travel along
     * @return the legacy day or month URL
     */
    public static String legacyUrl(String contextPath, HttpServletRequest request) {
        String mode = request.getParameter(MODE_PARAMETER);
        boolean month = "month".equals(mode);
        StringBuilder url = new StringBuilder(contextPath).append(LEGACY_PATH).append('?')
                .append(VIEW_PARAMETER).append('=').append(LEGACY)
                .append(month ? "&displaymode=month&dboperation=searchappointmentmonth"
                        : "&displaymode=day&dboperation=searchappointmentday");
        String context = context(request);
        if ("week".equals(mode) && request.getParameter("weekView") == null) {
            context += "&weekView=true";
        }
        return url.append(context).toString();
    }

    /**
     * @param name  a context parameter name
     * @param value its raw value
     * @return the value when it has the parameter's shape, otherwise {@code null}
     */
    static String validated(String name, String value) {
        if (value == null || value.isEmpty() || !CONTEXT_PARAMETERS.containsKey(name)) {
            return null;
        }
        Pattern shape = CONTEXT_PARAMETERS.get(name);
        if (shape == null) {
            return isPlainText(value) ? value : null;
        }
        return shape.matcher(value).matches() ? value : null;
    }

    /**
     * @param value a workspace {@code mode} parameter
     * @return the mode when valid, otherwise {@code day}
     */
    public static String mode(String value) {
        return value != null && MODE.matcher(value).matches() ? value : "day";
    }

    private static boolean isPlainText(String value) {
        if (value.length() > MAX_TEXT_LENGTH) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static String context(HttpServletRequest request) {
        StringBuilder query = new StringBuilder();
        for (String name : CONTEXT_PARAMETERS.keySet()) {
            String value = validated(name, request.getParameter(name));
            if (value != null) {
                query.append('&').append(name).append('=').append(URLEncoder.encode(value, StandardCharsets.UTF_8));
            }
        }
        return query.toString();
    }
}
