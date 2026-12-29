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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

import org.springframework.web.bind.annotation.GetMapping;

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
 * {@code RedirectValidationUtils}) and {@code param} (either a strict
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

    @GetMapping("/share/CalendarPopup")
    @RequiresPrivilege({"_appointment", "_report", "_admin.reporting", "_billing", "_admin.billing", "_admin"})
    @Outcome(view = "/WEB-INF/jsp/share/CalendarPopup.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String urlfrom = request.getParameter("urlfrom");
        if (!CalendarPopupParameters.isValidUrlFrom(urlfrom)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid redirect target");
            return NONE;
        }

        String param = request.getParameter("param");
        if (param != null && param.startsWith(CalendarPopupParameters.FORM_DATE_BOX_PREFIX)) {
            Optional<CalendarPopupParameters.FormDateBoxTarget> target = CalendarPopupParameters.parseFormDateBoxTarget(param);
            if (target.isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid target field");
                return NONE;
            }
            request.setAttribute("calendarFormDateBoxTarget", target.get());
        } else if (!CalendarPopupParameters.isValidQueryTail(param)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid calendar parameter");
            return NONE;
        }
        return SUCCESS;
    }
}
