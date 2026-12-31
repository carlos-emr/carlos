/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.gate;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.service.AppointmentDaySheetService;
import io.github.carlos_emr.carlos.appointment.service.DaySheetLoader;
import io.github.carlos_emr.carlos.appointment.service.DaySheetQuery;
import io.github.carlos_emr.carlos.appointment.service.DaySheetSelection;
import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The day sheet: the appointments of a provider, a group or everybody, to be printed. Whoever may change appointments
 * can also acknowledge the new ones on it, and only those that the page showed.
 */
@Controller
@RequiresPrivilege("_report")
public class ReportDaySheetController {
    private static final DateTimeFormatter PRINTED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);

    private final DaySheetLoader daySheets;
    private final AppointmentDaySheetService acknowledgements;
    private final SecurityInfoManager security;

    public ReportDaySheetController(DaySheetLoader daySheets, AppointmentDaySheetService acknowledgements,
                                    SecurityInfoManager security) {
        this.daySheets = daySheets;
        this.acknowledgements = acknowledgements;
        this.security = security;
    }

    @GetMapping(path = "/report/ViewReportdaysheet", params = "!acknowledge")
    public String open(@ModelAttribute DaySheetForm form, LoggedInInfo user, Model model) {
        DaySheetQuery query = query(form, !"all".equals(form.dsmode()));
        return page(query, daySheets.load(query, user), mayAcknowledge(user), null, model);
    }

    /** Acknowledges the listed appointments that nobody has changed since, and shows them. */
    @PostMapping("/report/ReportDaySheetAcknowledge")
    public String acknowledge(@ModelAttribute DaySheetForm form, @ModelAttribute DaySheetSelectionForm listed,
                              LoggedInInfo user, Model model) {
        if (!mayAcknowledge(user)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        DaySheetSelection selection = selection(listed);
        DaySheetQuery query = query(form, true);
        List<AppointmentDaySheetRow> acknowledged = acknowledgements.acknowledge(
                selection.matching(daySheets.load(query, user)), user.getLoggedInProviderNo());
        return page(query, acknowledged, true, selection.size() - acknowledged.size(), model);
    }

    private boolean mayAcknowledge(LoggedInInfo user) {
        return security.hasPrivilege(user, "_appointment", SecurityInfoManager.WRITE, null);
    }

    private static DaySheetQuery query(DaySheetForm form, boolean newOnly) {
        if (form.provider_no() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return new DaySheetQuery(form.provider_no(), form.sdate(), form.edate(), form.sTime(), form.eTime(),
                form.orderby(), form.rosteredStatus(), newOnly);
    }

    private static DaySheetSelection selection(DaySheetSelectionForm listed) {
        try {
            return DaySheetSelection.of(listed.displayedAppointment(), listed.displayedAppointmentCount());
        } catch (IllegalArgumentException unreadable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, unreadable);
        }
    }

    private static String page(DaySheetQuery query, List<AppointmentDaySheetRow> rows, boolean mayAcknowledge,
                               Integer skipped, Model model) {
        model.addAttribute("daySheet", new DaySheetViewModel(query, rows, mayAcknowledge, skipped,
                "true".equalsIgnoreCase(CarlosProperties.getInstance().getProperty("daysheet_dob", "")),
                LocalDateTime.now().format(PRINTED_AT)));
        return "report/reportdaysheet";
    }
}
