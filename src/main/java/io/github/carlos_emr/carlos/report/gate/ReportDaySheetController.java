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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.Misc;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.service.AppointmentDaySheetService;
import io.github.carlos_emr.carlos.appointment.service.DaySheetLoader;
import io.github.carlos_emr.carlos.appointment.service.DaySheetQuery;
import io.github.carlos_emr.carlos.appointment.service.DaySheetSelection;
import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.gate.DaySheetPageViewModel.DaySheetEntry;
import io.github.carlos_emr.carlos.report.gate.DaySheetPageViewModel.DaySheetSection;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * The day sheet: the appointments of a provider, a group or everybody, to be printed. Whoever may change appointments
 * can also acknowledge the new ones on it, and only those that the page showed.
 */
@Controller
@RequiresPrivilege("_report")
public class ReportDaySheetController {
    private static final DateTimeFormatter PRINTED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
    private static final String ACTIVE_PROVIDER_STATUS = "1";

    private final DaySheetLoader daySheets;
    private final AppointmentDaySheetService acknowledgements;
    private final SecurityInfoManager security;
    private final ProviderDao providerDao;

    /**
     * Creates the day sheet controller.
     *
     * @param daySheets        DaySheetLoader query loader
     * @param acknowledgements AppointmentDaySheetService acknowledgement mutator
     * @param security         SecurityInfoManager appointment write check
     * @param providerDao      ProviderDao provider label resolver
     */
    public ReportDaySheetController(DaySheetLoader daySheets, AppointmentDaySheetService acknowledgements,
                                    SecurityInfoManager security, ProviderDao providerDao) {
        this.daySheets = daySheets;
        this.acknowledgements = acknowledgements;
        this.security = security;
        this.providerDao = providerDao;
    }

    @GetMapping(path = "/report/ViewReportdaysheet", params = "!acknowledge")
    public String open(@ModelAttribute DaySheetForm form, LoggedInInfo user, HttpServletRequest request, Model model) {
        DaySheetQuery query = query(form, !"all".equals(form.dsmode()));
        return page(query, daySheets.load(query, user), mayAcknowledge(user), null, request, model);
    }

    /** Acknowledges the listed appointments that nobody has changed since, and shows them. */
    @PostMapping("/report/ReportDaySheetAcknowledge")
    public String acknowledge(@ModelAttribute DaySheetForm form, @ModelAttribute DaySheetSelectionForm listed,
                              LoggedInInfo user, HttpServletRequest request, Model model) {
        if (!mayAcknowledge(user)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        DaySheetSelection selection = selection(listed);
        DaySheetQuery query = query(form, true);
        List<AppointmentDaySheetRow> acknowledged = acknowledgements.acknowledge(
                selection.matching(daySheets.load(query, user)), user.getLoggedInProviderNo());
        return page(query, acknowledged, true, selection.size() - acknowledged.size(), request, model);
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

    private String page(DaySheetQuery query, List<AppointmentDaySheetRow> rows, boolean mayAcknowledge,
                        Integer skipped, HttpServletRequest request, Model model) {
        boolean withBirthDate = "true".equalsIgnoreCase(
                CarlosProperties.getInstance().getProperty("daysheet_dob", ""));
        String printedAt = LocalDateTime.now().format(PRINTED_AT);
        DaySheetViewModel viewModel = new DaySheetViewModel(query, rows, mayAcknowledge, skipped,
                withBirthDate, printedAt);
        model.addAttribute("daySheet", viewModel);
        model.addAttribute("page", buildPageModel(viewModel, request));
        return "report/reportdaysheet";
    }

    private DaySheetPageViewModel buildPageModel(DaySheetViewModel viewModel, HttpServletRequest request) {
        DaySheetQuery query = viewModel.query();
        String inactiveWord = LocaleUtils.getMessage(request, "admin.provider.formStatusInactive");
        String inactiveMark = " (" + inactiveWord + ")";
        Map<String, Optional<Provider>> providerCache = new HashMap<>();

        StringBuilder sortBase = new StringBuilder(request.getContextPath())
                .append("/report/ViewReportdaysheet?provider_no=").append(SafeEncode.forUriComponent(query.provider()))
                .append("&sdate=").append(SafeEncode.forUriComponent(query.start()))
                .append("&edate=").append(SafeEncode.forUriComponent(query.end()));
        if (query.fromHour() != null) {
            sortBase.append("&sTime=").append(SafeEncode.forUriComponent(query.fromHour()));
        }
        if (query.untilHour() != null) {
            sortBase.append("&eTime=").append(SafeEncode.forUriComponent(query.untilHour()));
        }
        if (query.nonRosteredOnly()) {
            sortBase.append("&rosteredStatus=true");
        }
        String dsmodeQuery = query.newOnly() ? "&dsmode=new" : "&dsmode=all";

        List<String> displayedAppointments = viewModel.rows().stream()
                .map(row -> row.appointmentNo() + ":" + row.editVersion())
                .toList();

        List<DaySheetSection> sections = new ArrayList<>();
        String currentProvider = null;
        String currentDate = null;
        String currentHeading = null;
        List<DaySheetEntry> currentRows = null;
        int rowNumber = 0;

        for (AppointmentDaySheetRow appointmentRow : viewModel.rows()) {
            if (currentRows == null
                    || !StringUtils.equals(currentProvider, appointmentRow.providerNo())
                    || !StringUtils.equals(currentDate, appointmentRow.date())) {
                if (currentRows != null) {
                    sections.add(new DaySheetSection(currentHeading, currentRows));
                }
                currentProvider = appointmentRow.providerNo();
                currentDate = appointmentRow.date();
                currentRows = new ArrayList<>();
                String timeRange = query.fromHour() != null
                        ? " " + query.fromTime() + "-" + query.untilTime()
                        : "";
                currentHeading = providerLabel(currentProvider, providerCache, inactiveMark)
                        + " - " + StringUtils.defaultString(currentDate) + timeRange;
            }
            rowNumber++;
            String startTime = StringUtils.defaultString(appointmentRow.startTime());
            String startTimeShort = startTime.length() >= 5 ? startTime.substring(0, 5) : startTime;
            String doctorTag = formatDoctorTag(appointmentRow);
            String referringDoctorTag = "";
            if (viewModel.withBirthDate() && appointmentRow.familyDoctor() != null) {
                String rd = SxmlMisc.getXmlContent(StringUtils.trimToEmpty(appointmentRow.familyDoctor()), "rd");
                referringDoctorTag = rd == null ? "" : rd;
            }
            currentRows.add(new DaySheetEntry(
                    rowNumber,
                    appointmentRow.bookingSource() == null ? "oscar" : "self",
                    "End Time: " + StringUtils.defaultString(appointmentRow.endTime()),
                    startTimeShort,
                    appointmentRow.name() == null ? "." : "",
                    Misc.toUpperLowerCase(appointmentRow.name()),
                    StringUtils.defaultString(appointmentRow.phone()),
                    StringUtils.defaultString(appointmentRow.sex()),
                    StringUtils.defaultString(appointmentRow.hin()),
                    StringUtils.defaultString(appointmentRow.ver()),
                    StringUtils.defaultString(appointmentRow.chartNo()),
                    StringUtils.defaultString(appointmentRow.rosterStatus()),
                    StringUtils.defaultString(appointmentRow.dob()),
                    appointmentRow.bookingSource() != null,
                    doctorTag,
                    referringDoctorTag,
                    StringUtils.trimToEmpty(appointmentRow.reason())));
        }
        if (currentRows != null) {
            sections.add(new DaySheetSection(currentHeading, currentRows));
        }

        return new DaySheetPageViewModel(
                viewModel.printedAt(),
                viewModel.acknowledged(),
                viewModel.rows().size(),
                viewModel.skipped() == null ? 0 : viewModel.skipped(),
                viewModel.offersAcknowledgement(),
                viewModel.withBirthDate(),
                query.provider(),
                query.start(),
                query.end(),
                query.sort(),
                query.nonRosteredOnly(),
                query.fromHour(),
                query.untilHour(),
                displayedAppointments,
                sortBase.toString(),
                dsmodeQuery,
                sections);
    }

    private String providerLabel(String providerNo, Map<String, Optional<Provider>> cache, String inactiveMark) {
        if (StringUtils.isBlank(providerNo)) {
            return "";
        }
        Optional<Provider> found = cache.computeIfAbsent(providerNo,
                number -> Optional.ofNullable(providerDao.getProvider(number)));
        if (found.isEmpty()) {
            return providerNo;
        }
        Provider provider = found.get();
        String name = provider.getFormattedName();
        return ACTIVE_PROVIDER_STATUS.equals(provider.getStatus()) ? name : name + inactiveMark;
    }

    private static String formatDoctorTag(AppointmentDaySheetRow row) {
        String doctorNo = StringUtils.trimToEmpty(row.doctorNo());
        if (doctorNo.isEmpty() || doctorNo.equals(StringUtils.trimToEmpty(row.providerNo()))) {
            return "";
        }
        String firstName = StringUtils.trimToEmpty(row.doctorFirstName());
        char initial = firstName.isEmpty() ? ' ' : firstName.charAt(0);
        return StringUtils.trimToEmpty(row.doctorLastName()) + ", " + initial;
    }
}
