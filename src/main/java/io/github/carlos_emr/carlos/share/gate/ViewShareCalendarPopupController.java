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
package io.github.carlos_emr.carlos.share.gate;

import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code share/CalendarPopup.jsp} — a pure client-side
 * date-picker popup that renders a calendar month grid and posts the
 * selected date back to the opener via a URL parameter. GET/HEAD only.
 *
 * <p>The popup is shared by appointment, report, and billing-admin pages,
 * so the gate accepts any caller with one of the read-capable privileges
 * already required by those entry points: {@code _appointment},
 * {@code _report}, {@code _admin.reporting}, {@code _billing},
 * {@code _admin.billing}, or {@code _admin}.</p>
 *
 * <p>Validates {@code urlfrom} (same-origin relative path via
 * {@link RedirectValidationUtils}) and {@code param} (either a strict
 * {@code &formdatebox=document.forms[N].<field>.value} descriptor or a safe
 * query-parameter tail) so untrusted input never enters an unquoted
 * JavaScript expression or cross-origin/script navigation.</p>
 *
 * <p>Distinct from {@code calendar.gate.ViewOscarCalendarPopupController}
 * which guards a different legacy date picker. Both are kept pending a
 * future consolidation.</p>
 */
@PageController
public final class ViewShareCalendarPopupController extends PageSupport {

    /** Prefix identifying a form-field write-back target in {@code param}. */
    public static final String FORM_DATE_BOX_PREFIX = "&formdatebox=";

    /** Strictly allows {@code document.forms[N].<identifier>.value}. */
    private static final Pattern FORM_DATE_BOX_PATTERN =
            Pattern.compile("^document\\.forms\\[([0-9]{1,3})\\]\\.([A-Za-z_][A-Za-z0-9_]{0,63})\\.value$");

    /** Reserved JS prototype and HTMLFormControlsCollection property names rejected as target fields. */
    private static final Set<String> FORBIDDEN_FIELD_NAMES = Set.of(
            "__proto__", "constructor", "prototype", "item", "namedItem", "length", "toString", "valueOf");

    /** Allowed query parameter key characters for non-formdatebox tails (non-nested, linear time). */
    private static final Pattern SAFE_QUERY_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_.-]+$");

    /** Allowed query parameter value characters for non-formdatebox tails (non-nested, linear time). */
    private static final Pattern SAFE_QUERY_VALUE_PATTERN = Pattern.compile("^[A-Za-z0-9_.,:+/%-]*$");

    /**
     * Parsed, validated form-field target inside {@code opener.document.forms}.
     *
     * @param formIndex int non-negative index into {@code opener.document.forms}
     * @param fieldName String validated element name inside {@code form.elements}
     */
    public record FormDateBoxTarget(int formIndex, String fieldName) {
    }

    private final SecurityInfoManager securityInfoManager;

    public ViewShareCalendarPopupController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Parses a {@code &formdatebox=...} parameter value into a validated
     * {@link FormDateBoxTarget}.
     *
     * @param param String raw {@code param} query string (may be {@code null})
     * @return Optional validated target when {@code param} matches the strict form-field grammar
     */
    public static Optional<FormDateBoxTarget> parseFormDateBoxTarget(String param) {
        if (param == null || !param.startsWith(FORM_DATE_BOX_PREFIX)) {
            return Optional.empty();
        }
        String expression = param.substring(FORM_DATE_BOX_PREFIX.length());
        Matcher matcher = FORM_DATE_BOX_PATTERN.matcher(expression);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String fieldName = matcher.group(2);
        if (FORBIDDEN_FIELD_NAMES.contains(fieldName)) {
            return Optional.empty();
        }
        return Optional.of(new FormDateBoxTarget(Integer.parseInt(matcher.group(1)), fieldName));
    }

    /**
     * Validates that {@code urlfrom} is either blank (when {@code &formdatebox=} is used)
     * or a safe same-origin relative redirect target accepted by
     * {@link RedirectValidationUtils#isValidRelativeRedirect(String)}.
     *
     * @param urlfrom String candidate opener URL (may be {@code null})
     * @return boolean {@code true} when safe for same-origin navigation
     */
    public static boolean isValidUrlFrom(String urlfrom) {
        if (urlfrom == null || urlfrom.isEmpty()) {
            return true;
        }
        return RedirectValidationUtils.isValidRelativeRedirect(urlfrom);
    }

    /**
     * Validates that a non-{@code formdatebox} {@code param} tail contains only
     * safe {@code &key=value} query pairs (or is empty), scanning linearly without
     * nested regex quantifiers.
     *
     * @param param String candidate query tail (may be {@code null})
     * @return boolean {@code true} when safe to append to a same-origin URL
     */
    public static boolean isValidQueryTail(String param) {
        if (param == null || param.isEmpty()) {
            return true;
        }
        if (param.charAt(0) != '&') {
            return false;
        }
        int start = 1;
        int len = param.length();
        while (true) {
            int amp = param.indexOf('&', start);
            int end = amp < 0 ? len : amp;
            int eq = param.indexOf('=', start);
            if (eq <= start || eq >= end) {
                return false;
            }
            String key = param.substring(start, eq);
            String value = param.substring(eq + 1, end);
            if (!SAFE_QUERY_KEY_PATTERN.matcher(key).matches()
                    || !SAFE_QUERY_VALUE_PATTERN.matcher(value).matches()) {
                return false;
            }
            if (amp < 0) {
                break;
            }
            start = amp + 1;
        }
        return true;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/share/CalendarPopup", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/share/CalendarPopup.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo,
                "_appointment,_report,_admin.reporting,_billing,_admin.billing,_admin", "r", null)) {
            throw new SecurityException("missing required security object for share/CalendarPopup");
        }

        String urlfrom = request.getParameter("urlfrom");
        if (!isValidUrlFrom(urlfrom)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid redirect target");
            return NONE;
        }

        String param = request.getParameter("param");
        if (param != null && param.startsWith(FORM_DATE_BOX_PREFIX)) {
            Optional<FormDateBoxTarget> target = parseFormDateBoxTarget(param);
            if (target.isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid target field");
                return NONE;
            }
            request.setAttribute("calendarFormDateBoxTarget", target.get());
        } else if (!isValidQueryTail(param)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid calendar parameter");
            return NONE;
        }
        return SUCCESS;
    }
}
