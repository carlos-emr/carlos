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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCalendarPopupViewModelAssembler;

/**
 * The window in which a date is chosen. Billing, the age and sex report and the list of ticklers open it, so the right to
 * read one of the three is enough.
 */
@Controller
public class BillingCalendarController {

    private final BillingCalendarPopupViewModelAssembler calendars;

    public BillingCalendarController(BillingCalendarPopupViewModelAssembler calendars) {
        this.calendars = calendars;
    }

    /** {@code type} says which field of the calling page gets the date. */
    @GetMapping("/billing/CA/ON/ViewBillingCalendarPopup")
    @RequiresPrivilege({"_billing", "_report", "_tickler"})
    public String show(@RequestParam(required = false) String year, @RequestParam(required = false) String month,
                       @RequestParam(required = false) String delta, @RequestParam(required = false) String type,
                       Model model, HttpServletResponse response) throws IOException {
        try {
            model.addAttribute("billingCalendarPopupModel", calendars.assemble(year, month, delta, type));
        } catch (IllegalArgumentException unreadable) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, unreadable.getMessage());
            return null;
        }
        return "billing/CA/ON/billingCalendarPopup";
    }
}
