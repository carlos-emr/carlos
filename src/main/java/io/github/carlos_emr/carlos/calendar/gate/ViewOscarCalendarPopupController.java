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
package io.github.carlos_emr.carlos.calendar.gate;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * View gate for {@code calendar/oscarCalendarPopup.jsp} — generic date-picker
 * popup. Authenticated-session only (no specific privilege; it is a pure
 * client-side calendar widget used by many unrelated modules). GET/HEAD only.
 *
 * @since 2026-04-14
 */
@PageController
public final class ViewOscarCalendarPopupController extends PageSupport {

    /**
     * Validates the caller has an authenticated session, then serves the
     * calendar-popup JSP for GET/HEAD only.
     *
     * @return {@link #SUCCESS} when authorized and the method is GET/HEAD;
     *         {@link #NONE} after sending a 405 for unsupported methods
     * @throws SecurityException when the session is missing
     * @throws Exception propagated from Struts I/O
     */
    @GetMapping("/calendar/oscarCalendarPopup")
    @RequiresSignIn("a calendar to pick a date from")
    @Outcome(view = "/WEB-INF/jsp/calendar/oscarCalendarPopup.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
