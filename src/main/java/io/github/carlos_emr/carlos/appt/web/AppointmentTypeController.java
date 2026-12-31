/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.appt.web;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appt.service.AppointmentTypeService;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The types of appointment that a clinic books, each with its usual length, reason and place. One page has the list
 * and the form for a new or a stored type.
 *
 * @since 2024-11-20
 */
@Controller
@RequiresPrivilege(value = {"_admin.schedule", "_admin"}, level = SecurityInfoManager.WRITE)
public class AppointmentTypeController {

    private static final int NAME_MAX_LENGTH = 50;
    private static final int TEXT_MAX_LENGTH = 80;
    private static final int LOCATION_MAX_LENGTH = 255;
    private static final int RESOURCES_MAX_LENGTH = 10;
    /** An appointment ends on the day on which it begins. */
    private static final int DURATION_MAX_MINUTES = 1440;

    /** What a change has to say on the list that follows it. The list shows it once. */
    private static final String NOTICE = AppointmentTypeController.class.getName() + ".notice";

    private final AppointmentTypeDao types;
    private final SiteDao sites;
    private final AppointmentTypeService changes;

    public AppointmentTypeController(AppointmentTypeDao types, SiteDao sites, AppointmentTypeService changes) {
        this.types = types;
        this.sites = sites;
        this.changes = changes;
    }

    @GetMapping(value = "/appointment/appointmentTypeAction", params = "!oper")
    public String showTypes(HttpServletRequest request, Model model, PageMessages messages) {
        HttpSession session = request.getSession();
        if (session.getAttribute(NOTICE) instanceof String notice) {
            session.removeAttribute(NOTICE);
            messages.addNote(notice);
        }
        return showPage(null, null, model);
    }

    @GetMapping("/appointment/appointmentTypeEdit")
    public String editType(@RequestParam int no, Model model, PageMessages messages) {
        AppointmentType type = types.find(no);
        if (type == null) {
            messages.addError("appointment.type.notfound.error");
            return showPage(null, null, model);
        }
        return showPage(AppointmentTypeForm.of(type), type.getDuration(), model);
    }

    @PostMapping("/appointment/appointmentTypeSave")
    public String saveType(@ModelAttribute AppointmentTypeForm form, BindingResult problems, HttpServletRequest request,
                           Model model, PageMessages messages) {
        AppointmentType stored = form.id() == null ? null : types.find(form.id());
        if (problems.hasFieldErrors("id") || form.id() != null && stored == null) {
            messages.addError("appointment.type.notfound.error");
        } else {
            check(form, stored == null ? null : stored.getLocation(), messages);
            if (!messages.hasErrors() && !changes.save(form)) {
                messages.addError("appointment.type.notfound.error");
            }
        }
        if (messages.hasErrors()) {
            Object typed = problems.hasFieldErrors("duration") ? problems.getFieldValue("duration") : form.duration();
            return showPage(form, typed, model);
        }
        return showList("appointment.type.saved.message", request);
    }

    @PostMapping("/appointment/appointmentTypeDelete")
    public String deleteType(@RequestParam int no, HttpServletRequest request, Model model, PageMessages messages) {
        try {
            if (changes.delete(no)) {
                return showList("appointment.type.deleted.message", request);
            }
            messages.addError("appointment.type.notfound.error");
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Could not delete appointment type {}: {}", no, LogSafe.exceptionTrace(failure));
            messages.addError("appointment.type.delete.error");
        }
        return showPage(null, null, model);
    }

    private void check(AppointmentTypeForm form, String storedLocation, PageMessages messages) {
        if (StringUtils.isEmpty(form.name()) || form.name().length() > NAME_MAX_LENGTH) {
            messages.addError("appointment.type.name.error");
        }
        checkLength(form.reason(), TEXT_MAX_LENGTH, "appointment.type.reason.length.error", messages);
        checkLength(form.notes(), TEXT_MAX_LENGTH, "appointment.type.notes.length.error", messages);
        checkLength(form.location(), LOCATION_MAX_LENGTH, "appointment.type.location.length.error", messages);
        checkLength(form.resources(), RESOURCES_MAX_LENGTH, "appointment.type.resources.length.error", messages);
        if (!isAllowedLocation(form.location(), storedLocation)) {
            messages.addError("appointment.type.location.error");
        }
        if (form.duration() == null || form.duration() < 1 || form.duration() > DURATION_MAX_MINUTES) {
            messages.addError("appointment.type.duration.error");
        }
    }

    private static void checkLength(String text, int longest, String error, PageMessages messages) {
        if (StringUtils.length(text) > longest) {
            messages.addError(error);
        }
    }

    /**
     * A clinic with several sites chooses one of them. A type can keep the name of a site that was renamed or closed:
     * a change of its other fields must not fail for that.
     */
    private boolean isAllowedLocation(String location, String stored) {
        List<String> siteNames = siteNames();
        return StringUtils.isEmpty(location) || siteNames.isEmpty() || siteNames.contains(location)
                || location.equals(StringUtils.trim(stored));
    }

    /** The active sites of a clinic with several, otherwise none. */
    private List<String> siteNames() {
        if (!IsPropertiesOn.isMultisitesEnable()) {
            return List.of();
        }
        return sites.getAllActiveSites().stream().map(site -> StringUtils.trimToEmpty(site.getName())).toList();
    }

    /** Redirects, so that a reload does not save again. */
    private static String showList(String notice, HttpServletRequest request) {
        request.getSession().setAttribute(NOTICE, notice);
        return "redirect:/appointment/appointmentTypeAction";
    }

    /** @param duration the minutes, or what the user typed in their place */
    private String showPage(AppointmentTypeForm form, Object duration, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("duration", duration);
        model.addAttribute("siteNames", siteNames());
        model.addAttribute("types", types.listAll());
        return "appointment/appointmentTypeList";
    }
}
