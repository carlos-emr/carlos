/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
package io.github.carlos_emr.carlos.appointment.web;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.service.RecurringAppointmentService;
import io.github.carlos_emr.carlos.appointment.service.RecurringAppointmentService.Operation;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.ResourceBundle;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Repeats of an appointment. The form of an appointment opens the page and sends its fields, which the page carries
 * along. An action that is refused shows the page again with the reason.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
public class RepeatBookingController {

    private final RecurringAppointmentService repeats;
    private final SecurityInfoManager rights;

    public RepeatBookingController(RecurringAppointmentService repeats, SecurityInfoManager rights) {
        this.repeats = repeats;
        this.rights = rights;
    }

    /** The form for a new appointment opens the page at the first address, the form for a stored one at the second. */
    @GetOrPostMapping(value = {"/appointment/appointmentrepeatbooking", "/appointment/appointmenteditrepeatbooking"},
            params = "!groupappt")
    public String show(@ModelAttribute AppointmentForm form,
                       @RequestParam(name = "everyNum", required = false) Integer everyNum,
                       @RequestParam(name = "everyUnit", required = false) String everyUnit,
                       @RequestParam(name = "endDate", required = false) String endDate,
                       LoggedInInfo user, Model model) {
        if (form.appointment_no() != null && !rights.hasPrivilege(user, "_appointment", "u", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        return page(form, new RecurrenceForm(everyNum, everyUnit, endDate), model);
    }

    @PostMapping("/appointment/appointmenteditrepeatbookingAdd")
    public String add(@ModelAttribute AppointmentForm form,
                      @Valid @ModelAttribute("recurrence") RecurrenceForm recurrence, BindingResult problems,
                      PageMessages messages, LoggedInInfo user, HttpServletRequest request,
                      HttpServletResponse response, Model model) {
        return apply(Operation.ADD, form, recurrence, problems, messages, user, request, response, model);
    }

    @PostMapping("/appointment/appointmenteditrepeatbookingUpdate")
    public String update(@ModelAttribute AppointmentForm form,
                         @Valid @ModelAttribute("recurrence") RecurrenceForm recurrence, BindingResult problems,
                         PageMessages messages, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) {
        return apply(Operation.UPDATE, form, recurrence, problems, messages, user, request, response, model);
    }

    @PostMapping("/appointment/appointmenteditrepeatbookingCancel")
    public String cancel(@ModelAttribute AppointmentForm form,
                         @Valid @ModelAttribute("recurrence") RecurrenceForm recurrence, BindingResult problems,
                         PageMessages messages, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) {
        return apply(Operation.CANCEL, form, recurrence, problems, messages, user, request, response, model);
    }

    @PostMapping("/appointment/appointmenteditrepeatbookingDelete")
    public String delete(@ModelAttribute AppointmentForm form,
                         @Valid @ModelAttribute("recurrence") RecurrenceForm recurrence, BindingResult problems,
                         PageMessages messages, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) {
        return apply(Operation.DELETE, form, recurrence, problems, messages, user, request, response, model);
    }

    private String apply(Operation operation, AppointmentForm form, RecurrenceForm recurrence, BindingResult problems,
                         PageMessages messages, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) {
        boolean deleting = operation == Operation.DELETE;
        boolean editsExisting = operation != Operation.ADD || form.appointment_no() != null;
        if (editsExisting && !deleting && !rights.hasPrivilege(user, "_appointment", "u", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        if (deleting && !rights.hasPrivilege(user, "_appointment", "d", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            model.addAttribute("message", firstError(messages));
            return page(form, recurrence, model);
        }
        try {
            int count = repeats.apply(user, operation, form, recurrence, OpenProgram.of(request));
            model.addAttribute("applied", true);
            model.addAttribute("message", message(operation, count));
        } catch (IllegalArgumentException refused) {
            model.addAttribute("message", refused.getMessage());
        } catch (AppointmentUpdateException changedSince) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            ResourceBundle texts = LocaleUtils.getBundle(request.getLocale());
            model.addAttribute("message", texts.getString("appointment.editConflict.message") + " "
                    + texts.getString("appointment.editConflict.instructions"));
        } catch (SecurityException | RestForbiddenException denied) {
            throw new SecurityException("missing required sec object (_appointment)");
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Repeats of an appointment were not stored: {}", LogSafe.exceptionTrace(failure));
            model.addAttribute("message",
                    "The recurring appointment operation failed. No changes were saved. Please try again.");
        }
        return page(form, recurrence, model);
    }

    private static String firstError(PageMessages messages) {
        for (List<String> errors : messages.fieldErrors().values()) {
            if (!errors.isEmpty()) {
                return errors.getFirst();
            }
        }
        return messages.errors().isEmpty() ? null : messages.errors().getFirst();
    }

    private static String message(Operation operation, int count) {
        if (count == 0) {
            return "No appointments created: repeats already exist for the selected dates.";
        }
        return count + switch (operation) {
            case ADD -> " appointment(s) created.";
            case UPDATE -> " appointment(s) updated.";
            case CANCEL -> " appointment(s) cancelled.";
            case DELETE -> " appointment(s) deleted.";
        };
    }

    private static String page(AppointmentForm form, RecurrenceForm recurrence, Model model) {
        model.addAttribute("stored", form.appointment_no() != null);
        model.addAttribute("everyNum", recurrence.everyNum());
        model.addAttribute("everyUnit", StringUtils.defaultString(recurrence.everyUnit(), "day"));
        model.addAttribute("endDate", StringUtils.defaultString(recurrence.endDate(), aMonthAfter(form.appointment_date())));
        return "appointment/appointmenteditrepeatbooking";
    }

    private static String aMonthAfter(String date) {
        LocalDate end;
        try {
            end = LocalDate.parse(StringUtils.defaultString(date)).plusMonths(1);
        } catch (DateTimeParseException unreadable) {
            end = LocalDate.now();
        }
        return end.format(DateTimeFormatter.ofPattern("dd/MM/uuuu"));
    }
}
