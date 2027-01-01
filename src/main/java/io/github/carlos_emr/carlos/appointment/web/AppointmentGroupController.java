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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict;
import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlot;
import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlotLoader;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilMisc;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Appointments at the same time for several providers of the user's group. The form of an appointment opens the page and
 * sends its fields, which the page carries along.
 *
 * <p>The page has a one-time token ({@link FormSubmissionGuard}). An action claims it before it checks or stores
 * anything, so a second click, a click while a slow save is out, or a reload of the result stores nothing and ends on the
 * page of the first click. This matters most for Update, which removes appointments and books them again. A request
 * without a token is carried out.</p>
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
public class AppointmentGroupController {

    /** What a button of the page does; the token remembers its name. */
    private enum Operation { ADD, UPDATE, CANCEL, DELETE }

    /** Carries out one operation; the answer is whether anything was stored. */
    private interface Write {
        boolean run(List<AppointmentGroupRow> rows, Runnable storageStarted);
    }

    private final AppointmentGroupService groups;
    private final AppointmentGroupSlotLoader slots;

    public AppointmentGroupController(AppointmentGroupService groups, AppointmentGroupSlotLoader slots) {
        this.groups = groups;
        this.slots = slots;
    }

    @PostMapping(value = "/appointment/appointmentgrouprecords", params = "!groupappt")
    public String show(@ModelAttribute AppointmentForm form, HttpServletRequest request, Model model) {
        ProviderPreference preference = (ProviderPreference) request.getSession()
                .getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
        AppointmentGroupSlot slot = slots.load(form, preference.getMyGroupNo());
        String csrfTokenName = csrfTokenName();
        List<AppointmentGroupViewModel.HiddenField> forwardedFields = new ArrayList<>();
        for (Enumeration<String> names = request.getParameterNames(); names.hasMoreElements(); ) {
            String temp = names.nextElement();
            if ("search_mode".equals(temp) || "chart_no".equals(temp) || temp.equals(csrfTokenName)
                    || temp.equals(FormSubmissionGuard.PARAMETER)) {
                continue;
            }
            String value = request.getParameter(temp);
            forwardedFields.add(new AppointmentGroupViewModel.HiddenField(temp, value == null ? "" : value));
        }
        String submissionToken = FormSubmissionGuard.issue(request.getSession(false),
                FormSubmissionGuard.Scope.APPOINTMENT_GROUP, null);
        model.addAttribute("group", preference.getMyGroupNo());
        model.addAttribute("slot", slot);
        model.addAttribute("stored", form.appointment_no() != null);
        model.addAttribute("page", new AppointmentGroupViewModel(
                FormSubmissionGuard.PARAMETER,
                submissionToken,
                AppointmentEditConflict.ROW_PARAMETER_PREFIX,
                slot == null ? "" : UtilMisc.toUpperLowerCase(slot.name()),
                forwardedFields));
        return "appointment/appointmentgrouprecords";
    }

    @PostMapping("/appointment/appointmentgrouprecordsAdd")
    public String add(@ModelAttribute AppointmentForm form, LoggedInInfo user, HttpServletRequest request,
                      HttpServletResponse response, Model model) {
        int program = OpenProgram.of(request);
        return once(Operation.ADD, (rows, stored) -> groups.add(user, form, rows, program, stored), request, response, model);
    }

    @PostMapping("/appointment/appointmentgrouprecordsUpdate")
    public String update(@ModelAttribute AppointmentForm form, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) {
        int program = OpenProgram.of(request);
        return once(Operation.UPDATE, (rows, stored) -> groups.update(user, form, rows, program, stored), request, response, model);
    }

    @PostMapping("/appointment/appointmentgrouprecordsCancel")
    public String cancel(@ModelAttribute AppointmentForm form, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) {
        return once(Operation.CANCEL, (rows, stored) -> groups.cancel(user, form, rows, stored), request, response, model);
    }

    @PostMapping("/appointment/appointmentgrouprecordsDelete")
    public String delete(@ModelAttribute AppointmentForm form, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) {
        return once(Operation.DELETE, (rows, stored) -> groups.delete(user, form, rows, stored), request, response, model);
    }

    /** Carries out the operation unless the page was already used. */
    private static String once(Operation operation, Write write, HttpServletRequest request, HttpServletResponse response,
                               Model model) {
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.APPOINTMENT_GROUP, null,
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case ABSENT, PROCEED -> { }
            case ALREADY_SAVED -> {
                if (operation.name().equals(attempt.result())) {
                    return result(operation, true, model);
                }
                // Another button of a page that was used is no repeat: the page of the first one would report what
                // did not happen.
                return refuse(FormSubmissionGuard.Verdict.STALE, request, response);
            }
            default -> {
                return refuse(attempt.verdict(), request, response);
            }
        }
        // The token is free again when the claim closes, if nothing was stored.
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            boolean stored = write.run(AppointmentGroupRow.tickedIn(request),
                    claim == null ? () -> { } : claim::storageStarted);
            if (stored && claim != null) {
                claim.saved(operation.name());
            }
            return result(operation, stored, model);
        } catch (AppointmentUpdateException changedSince) {
            AppointmentEditConflict.refuse(request, response);
            return "appointment/appointmentEditConflict";
        } catch (RestForbiddenException denied) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
    }

    private static String result(Operation operation, boolean stored, Model model) {
        model.addAttribute("operation", operation.name());
        model.addAttribute("stored", stored);
        return "appointment/appointmentGroupResult";
    }

    private static String refuse(FormSubmissionGuard.Verdict verdict, HttpServletRequest request, HttpServletResponse response) {
        FormSubmissionGuard.refuse(request, response, verdict);
        return "common/formSubmissionRefused";
    }

    private static String csrfTokenName() {
        try {
            String configured = CsrfGuard.getInstance().getTokenName();
            if (configured != null && !configured.isBlank()) {
                return configured;
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Fall back to the default header/parameter name when CsrfGuard is uninitialized in unit tests.
        }
        return "CSRF-TOKEN";
    }
}
