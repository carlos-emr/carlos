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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.server.ResponseStatusException;

/**
 * Looks in the schedules for the next times that are free.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege("_appointment")
public class AppointmentSearchController {
    private static final Pattern DAY = Pattern.compile("(?:daily|[1-7])?");

    private final ProviderDao providers;
    private final ScheduleTemplateCodeDao codes;
    private final NextAppointmentSearchHelper schedules;

    public AppointmentSearchController(ProviderDao providers, ScheduleTemplateCodeDao codes,
                                       NextAppointmentSearchHelper schedules) {
        this.providers = providers;
        this.codes = codes;
        this.schedules = schedules;
    }

    @GetMapping(value = "/appointment/appointmentsearch", params = "method!=search")
    public String show(@ModelAttribute("form") AppointmentSearchForm form, Model model) {
        addChoices(model);
        return "appointment/appointmentsearch";
    }

    @GetMapping("/appointment/appointmentsearchResults")
    public String search(@ModelAttribute("form") AppointmentSearchForm form, Model model) {
        if (!DAY.matcher(form.dayOfWeek()).matches() || form.numberOfResults() < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid search");
        }
        NextAppointmentSearchBean search = new NextAppointmentSearchBean();
        search.setProviderNo(form.provider_no());
        search.setDayOfWeek(form.dayOfWeek());
        search.setStartTimeOfDay(form.startTime().toString());
        search.setEndTimeOfDay(form.endTime().toString());
        search.setCode(form.code());
        search.setNumResults(form.numberOfResults());
        model.addAttribute("results", schedules.search(search).stream().limit(form.numberOfResults()).toList());
        addChoices(model);
        return "appointment/appointmentsearch";
    }

    private void addChoices(Model model) {
        model.addAttribute("providers", providers.getActiveProviders());
        model.addAttribute("codes", codes.findAll());
    }
}
