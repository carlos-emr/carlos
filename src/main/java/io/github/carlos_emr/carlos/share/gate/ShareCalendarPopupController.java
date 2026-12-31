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

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * The calendar that the pages of several modules open to choose a day. The one of the schedule is
 * {@code calendar.CalendarPopupController}.
 */
@Controller
public class ShareCalendarPopupController {

    /**
     * The calendar writes both parameters into its script, so what is not of the known form is refused.
     *
     * @param urlfrom the address of this server to which the calendar goes with the day
     * @param param   what is added to that address, or the field of the opening page that gets the day; see
     *                {@link CalendarPopupParameters}
     */
    @GetMapping("/share/CalendarPopup")
    @RequiresPrivilege({"_appointment", "_report", "_admin.reporting", "_billing", "_admin.billing", "_admin"})
    public String show(@RequestParam(required = false) String urlfrom, @RequestParam(required = false) String param,
            Model model) {
        if (!CalendarPopupParameters.isValidUrlFrom(urlfrom)) {
            throw refused("Invalid redirect target");
        }
        if (param != null && param.startsWith(CalendarPopupParameters.FORM_DATE_BOX_PREFIX)) {
            model.addAttribute("calendarFormDateBoxTarget", CalendarPopupParameters.parseFormDateBoxTarget(param)
                    .orElseThrow(() -> refused("Invalid target field")));
        } else if (!CalendarPopupParameters.isValidQueryTail(param)) {
            throw refused("Invalid calendar parameter");
        }
        return "share/CalendarPopup";
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
