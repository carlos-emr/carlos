/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/addappointment.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.web;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appt.ApptData;
import io.github.carlos_emr.carlos.appt.ApptUtil;
import io.github.carlos_emr.carlos.billings.ca.bc.decisionSupport.BillingGuidelines;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.RScheduleDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.RSchedule;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * Builds {@link AddAppointmentViewModel} for {@code addappointment.jsp}. Keeps the existing role-based
 * access behavior by using {@link DemographicDao} directly, matching the legacy JSP.
 *
 * @since 2027-01-01
 */
@Service
public class AddAppointmentViewModelAssembler {

    private static final String DO_NOT_BOOK = "Do_Not_Book";
    private static final int OVERVIEW_PAGE_SIZE = 5;
    private static final String[] WEEKDAYS = {"", "MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"};

    private final DemographicCustDao demographicCustDao;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final EncounterFormDao encounterFormDao;
    private final OscarAppointmentDao appointmentDao;
    private final SiteDao siteDao;
    private final AppointmentTypeDao appointmentTypeDao;
    private final AppointmentStatusDao appointmentStatusDao;
    private final LookupListManager lookupListManager;
    private final ScheduleDateDao scheduleDateDao;
    private final RScheduleDao rScheduleDao;

    /**
     * Creates the assembler with all DAOs and managers needed to populate Add Appointment.
     */
    public AddAppointmentViewModelAssembler(DemographicCustDao demographicCustDao,
                                            ProviderDao providerDao,
                                            DemographicDao demographicDao,
                                            EncounterFormDao encounterFormDao,
                                            OscarAppointmentDao appointmentDao,
                                            SiteDao siteDao,
                                            AppointmentTypeDao appointmentTypeDao,
                                            AppointmentStatusDao appointmentStatusDao,
                                            LookupListManager lookupListManager,
                                            ScheduleDateDao scheduleDateDao,
                                            RScheduleDao rScheduleDao) {
        this.demographicCustDao = demographicCustDao;
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
        this.encounterFormDao = encounterFormDao;
        this.appointmentDao = appointmentDao;
        this.siteDao = siteDao;
        this.appointmentTypeDao = appointmentTypeDao;
        this.appointmentStatusDao = appointmentStatusDao;
        this.lookupListManager = lookupListManager;
        this.scheduleDateDao = scheduleDateDao;
        this.rScheduleDao = rScheduleDao;
    }

    /**
     * Assembles the complete immutable view model for the Add Appointment form.
     *
     * @param loggedInInfo LoggedInInfo signed-in user
     * @param request      HttpServletRequest carrying form/query parameters and retry attributes
     * @return AddAppointmentViewModel display model
     */
    public AddAppointmentViewModel assemble(LoggedInInfo loggedInInfo, HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Locale locale = request.getLocale() != null ? request.getLocale() : Locale.getDefault();
        String contextPath = StringUtils.defaultString(request.getContextPath());
        CarlosProperties props = CarlosProperties.getInstance();

        String curProviderNo = request.getParameter("provider_no");
        String curDoctorNo = StringUtils.defaultString(request.getParameter("doctor_no"));
        String userNo = session == null ? null : (String) session.getAttribute("user");
        String userFirstName = session == null ? "" : StringUtils.defaultString((String) session.getAttribute("userfirstname"));
        String userLastName = session == null ? "" : StringUtils.defaultString((String) session.getAttribute("userlastname"));
        boolean mobileOptimized = session != null && session.getAttribute("mobileOptimized") != null;

        ProviderPreference preference = session == null ? null
                : (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
        if (preference == null) {
            preference = new ProviderPreference();
        }
        Integer configuredInterval = preference.getEveryMin();
        int everyMin = configuredInterval != null && configuredInterval > 0
                ? configuredInterval : new ProviderPreference().getEveryMin();

        boolean appointmentTextRetry = Boolean.TRUE.equals(request.getAttribute("appointmentTextRetry"));
        boolean bFirstDisp = request.getParameter("bFirstDisp") == null
                || "true".equals(request.getParameter("bFirstDisp"));
        if (appointmentTextRetry) {
            bFirstDisp = false;
        }
        String demoParam = request.getParameter("demographic_no");
        boolean bFromWL = demoParam != null;

        String durationParam = request.getParameter("duration");
        String duration = (durationParam == null || " ".equals(durationParam) || durationParam.isEmpty() || "null".equals(durationParam))
                ? String.valueOf(everyMin) : durationParam;

        Set<String> billingRecommendations = loadBillingRecommendations(loggedInInfo, demoParam, curProviderNo);

        Date apptDate = parseAppointmentDate(request, bFirstDisp);
        String dayOfWeekLabel = DateTimeFormatter.ofPattern("EEE").withLocale(locale)
                .format(apptDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime());
        String appointmentDate = new SimpleDateFormat("yyyy-MM-dd").format(apptDate);

        GregorianCalendar calTime = new GregorianCalendar();
        calTime.setTime(apptDate);
        calTime.add(GregorianCalendar.MINUTE, Integer.parseInt(duration) - 1);

        Date startTime = ConversionUtils.fromDateString(request.getParameter("start_time"), "HH:mm");
        Date endTime = ConversionUtils.fromDateString(
                calTime.get(Calendar.HOUR_OF_DAY) + ":" + calTime.get(Calendar.MINUTE), "HH:mm");

        List<Appointment> overlapping = appointmentDao.search_appt(
                apptDate, curProviderNo, startTime, endTime, startTime, endTime, startTime, endTime, OpenProgram.of(request));
        if (overlapping == null) {
            overlapping = List.of();
        }
        boolean doubleBooking = !overlapping.isEmpty();
        boolean doNotBook = false;
        for (Appointment appt : overlapping) {
            if (DO_NOT_BOOK.equalsIgnoreCase(appt.getName())) {
                doNotBook = true;
            }
        }

        int timeoutSecs = parseTimeoutSeconds(props.getProperty("appointment_locking_timeout", "0"));

        Provider provider = providerDao.getProvider(curProviderNo);
        String providerHeaderSuffix = "";
        if (!mobileOptimized && provider != null) {
            providerHeaderSuffix = "(" + StringUtils.defaultString(provider.getFirstName()) + " "
                    + StringUtils.defaultString(provider.getLastName()) + ")";
        }

        boolean allowMultipleSameDayGroup = !"no".equalsIgnoreCase(props.getProperty("allowMultipleSameDayGroupAppt", ""));
        boolean multipleSameDayGroupAppt = false;
        String myGroupNo = preference.getMyGroupNo();
        if (!allowMultipleSameDayGroup && !bFirstDisp && StringUtils.isNotEmpty(demoParam)) {
            List<Appointment> groupAppts = appointmentDao.search_group_day_appt(myGroupNo, Integer.parseInt(demoParam), apptDate);
            multipleSameDayGroupAppt = groupAppts != null && !groupAppts.isEmpty();
        }

        PatientDetails patient = loadPatientDetails(bFirstDisp, demoParam);
        String keyword = resolveKeyword(request, session, appointmentTextRetry, bFirstDisp, bFromWL, demoParam);

        boolean statusEditable = props.isAppointmentStatusEditingEnabled();
        List<AppointmentStatus> activeStatuses = safeList(appointmentStatusDao.findActive());
        String requestedStatus = request.getParameter("status");
        List<AddAppointmentViewModel.StatusOption> statusOptions = new ArrayList<>();
        for (AppointmentStatus item : activeStatuses) {
            String code = StringUtils.defaultString(item.getStatus());
            statusOptions.add(new AddAppointmentViewModel.StatusOption(
                    code,
                    StringUtils.defaultString(item.getDescription()),
                    SiteChoice.cssColor(item.getColor(), ""),
                    code.equals(requestedStatus)));
        }
        String defaultStatusColor = activeStatuses.isEmpty() ? "" : SiteChoice.cssColor(activeStatuses.get(0).getColor(), "");
        String statusValue = bFirstDisp ? "t" : StringUtils.defaultString(requestedStatus);

        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        List<Site> rawSites = safeList(siteDao.getActiveSitesByProviderNo(userNo));
        boolean hasMoreAddr = multisites || !StringUtils.defaultString(props.getProperty("scheduleSiteID", "")).isEmpty();
        String tempLoc = (bFirstDisp && hasMoreAddr) ? resolveLocationFromSchedule(appointmentDate, curProviderNo) : "";
        String loc = bFirstDisp ? tempLoc : request.getParameter("location");
        String rawLocationColor = multisites
                ? ApptUtil.getColorFromLocation(rawSites, loc)
                : (hasMoreAddr ? ApptUtil.getColorFromLocation(
                props.getProperty("scheduleSiteID", ""), props.getProperty("scheduleSiteColor", ""), loc) : "white");
        String locationColor = SiteChoice.cssColor(rawLocationColor, "");
        List<AddAppointmentViewModel.SiteOption> siteOptions = new ArrayList<>();
        for (Site site : rawSites) {
            String name = StringUtils.defaultString(site.getName());
            siteOptions.add(new AddAppointmentViewModel.SiteOption(
                    name,
                    StringUtils.defaultString(site.getShortName()),
                    SiteChoice.cssColor(site.getBgColor(), ""),
                    name.equals(loc)));
        }

        LookupList reasonList = lookupListManager.findLookupListByName(loggedInInfo, "reasonCode");
        List<AddAppointmentViewModel.ReasonCodeOption> reasonOptions = new ArrayList<>();
        if (reasonList != null && reasonList.getItems() != null) {
            for (LookupListItem item : reasonList.getItems()) {
                if (item.isActive()) {
                    reasonOptions.add(new AddAppointmentViewModel.ReasonCodeOption(
                            String.valueOf(item.getId()),
                            StringUtils.defaultString(item.getValue()),
                            StringUtils.defaultString(item.getLabel())));
                }
            }
        }

        String postedType = StringUtils.trimToEmpty(request.getParameter("type"));
        List<AppointmentType> rawTypes = safeList(appointmentTypeDao.listAll());
        boolean postedTypeListed = postedType.isEmpty();
        for (AppointmentType listed : rawTypes) {
            postedTypeListed |= postedType.equalsIgnoreCase(listed.getName());
        }
        List<AddAppointmentViewModel.TypeOption> typeOptions = new ArrayList<>();
        for (AppointmentType type : rawTypes) {
            typeOptions.add(new AddAppointmentViewModel.TypeOption(
                    StringUtils.defaultString(type.getName()),
                    type.getDuration(),
                    StringUtils.defaultString(type.getReason()),
                    StringUtils.defaultString(type.getLocation()),
                    StringUtils.defaultString(type.getNotes()),
                    StringUtils.defaultString(type.getResources()),
                    postedType.equalsIgnoreCase(type.getName())));
        }

        GregorianCalendar now = new GregorianCalendar();
        String createDateTimeRaw = now.get(Calendar.YEAR) + "-" + (now.get(Calendar.MONTH) + 1) + "-"
                + now.get(Calendar.DAY_OF_MONTH) + " " + now.get(Calendar.HOUR_OF_DAY) + ":"
                + now.get(Calendar.MINUTE) + ":" + now.get(Calendar.SECOND);
        String createDateTimeDisplay = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
                .withLocale(locale).withZone(ZoneId.systemDefault())
                .format(now.toZonedDateTime().toLocalDateTime());

        String searchMode = request.getParameter("search_mode");
        if (StringUtils.isEmpty(searchMode)) {
            searchMode = props.getProperty("default_search_mode", "search_name");
        }

        String postedToken = request.getParameter(FormSubmissionGuard.PARAMETER);
        String submissionToken = (appointmentTextRetry && postedToken != null)
                ? postedToken
                : FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.APPOINTMENT_ADD, null);

        ApptData apptObj = ApptUtil.getAppointmentFromSession(request);
        boolean showPasteButton = bFirstDisp && apptObj != null;
        boolean pasteRestricted = false;
        if (showPasteButton && !allowMultipleSameDayGroup) {
            String clipDemo = StringUtils.isBlank(apptObj.getDemographic_no()) ? "0" : apptObj.getDemographic_no();
            List<Appointment> groupAppts = appointmentDao.search_group_day_appt(myGroupNo, Integer.parseInt(clipDemo), apptDate);
            pasteRestricted = groupAppts != null && !groupAppts.isEmpty();
        }
        AddAppointmentViewModel.PasteData pasteData = buildPasteData(apptObj, props, activeStatuses);

        String userIdParam = request.getParameter("user_id");
        String userIdDisplay = bFirstDisp ? (userLastName + ", " + userFirstName)
                : (StringUtils.isEmpty(userIdParam) ? "Unknown" : userIdParam);
        String doctorDisplay = bFirstDisp ? "" : resolveProviderLabel(curDoctorNo, locale);

        List<AddAppointmentViewModel.FormCompletionRow> formCompletions =
                loadFormCompletions(loggedInInfo, props.getProperty("appt_formTbl", ""), demoParam);
        List<AddAppointmentViewModel.OverviewRow> overviewRows = loadOverviewRows(bFromWL, demoParam);

        String statusExp = " null-undefined\n IN-inactive ID-deceased OP-out patient\n NR-not signed\n"
                + " FS-fee for service\n TE-terminated\n SP-self pay\n TP-third party";
        boolean showStatusBanner = !patient.patientStatus().isEmpty() || !patient.rosterStatus().isEmpty();
        boolean showAlertBanner = !patient.alert().isEmpty();

        AddAppointmentViewModel.Messages messages = new AddAppointmentViewModel.Messages(
                LocaleUtils.getMessage(locale, "Appointment.msgFillTimeField"),
                LocaleUtils.getMessage(locale, "Appointment.msgFillValidTimeField"),
                "Date cannot be empty",
                LocaleUtils.getMessage(locale, "Appointment.msgCheckDuration"),
                LocaleUtils.getMessage(locale, "demographic.zdemographicfulltitlesearch.msgDobFormat"),
                LocaleUtils.getMessage(locale, "provider.preference.min"),
                LocaleUtils.getMessage(locale, "Appointment.formNotes"),
                LocaleUtils.getMessage(locale, "Appointment.formReason"),
                LocaleUtils.getMessage(locale, "Appointment.formResources"),
                LocaleUtils.getMessage(locale, "Appointment.formLocation"),
                LocaleUtils.getMessage(locale, "appointment.type.reason.length.error"));

        AddAppointmentViewModel.Settings settings = new AddAppointmentViewModel.Settings(
                timeoutSecs > 0,
                timeoutSecs,
                StringUtils.defaultString(curProviderNo),
                contextPath + "/PageMonitoringUpdate",
                contextPath + "/PageMonitoringCancel",
                contextPath + "/demographic/SearchDemographic",
                contextPath + "/appointment/appointmentrepeatbooking",
                DO_NOT_BOOK,
                pasteData,
                messages);

        boolean showBookingButtons = !(doNotBook || multipleSameDayGroupAppt) && allowMultipleSameDayGroup;
        String textLabelKey = (String) request.getAttribute("appointmentTextLabelKey");
        String textMessageKey = (String) request.getAttribute("appointmentTextMessageKey");
        Integer textMaximum = (Integer) request.getAttribute("appointmentTextMaximum");

        return new AddAppointmentViewModel(
                mobileOptimized,
                timeoutSecs > 0,
                appointmentTextRetry,
                textLabelKey,
                textMessageKey,
                textMaximum,
                multipleSameDayGroupAppt,
                doubleBooking,
                doNotBook,
                allowMultipleSameDayGroup,
                statusEditable,
                multisites,
                props.isPropertyActive("mc_number"),
                bFromWL && StringUtils.isNotEmpty(demoParam),
                showStatusBanner,
                showAlertBanner,
                showPasteButton,
                pasteRestricted,
                patient.disabled(),
                showBookingButtons,
                StringUtils.defaultString(curProviderNo),
                providerHeaderSuffix,
                StringUtils.defaultString(request.getParameter("year")),
                StringUtils.defaultString(request.getParameter("month")),
                StringUtils.defaultString(request.getParameter("day")),
                dayOfWeekLabel,
                appointmentDate,
                StringUtils.defaultString(request.getParameter("start_time")),
                StringUtils.defaultString(request.getParameter("end_time")),
                duration,
                (bFirstDisp && !bFromWL) ? "" : StringUtils.defaultString(demoParam),
                keyword,
                bFirstDisp ? "" : StringUtils.defaultString(request.getParameter("reason")),
                StringUtils.defaultString(loc),
                locationColor,
                userIdDisplay,
                userLastName + ", " + userFirstName,
                statusValue,
                defaultStatusColor,
                doctorDisplay,
                bFirstDisp ? "" : StringUtils.defaultString(request.getParameter("notes")),
                bFirstDisp ? "" : StringUtils.defaultString(request.getParameter("resources")),
                createDateTimeRaw,
                createDateTimeDisplay,
                searchMode,
                props.getProperty("pmm.client.search.outside.of.domain.enabled", "true"),
                FormSubmissionGuard.PARAMETER,
                submissionToken,
                statusExp,
                patient.patientStatus(),
                patient.rosterStatus(),
                patient.alert(),
                patient.sex(),
                patient.dob(),
                patient.hin(),
                patient.address(),
                patient.city(),
                patient.province(),
                patient.postal(),
                patient.phone(),
                patient.phone2(),
                patient.email(),
                postedType,
                !postedTypeListed,
                new ArrayList<>(billingRecommendations),
                reasonOptions,
                siteOptions,
                statusOptions,
                typeOptions,
                formCompletions,
                overviewRows,
                settings);
    }

    private Set<String> loadBillingRecommendations(LoggedInInfo loggedInInfo, String demoParam, String curProviderNo) {
        Set<String> recommendations = new LinkedHashSet<>();
        try {
            List<DSConsequence> list = BillingGuidelines.getInstance()
                    .evaluateAndGetConsequences(loggedInInfo, demoParam, curProviderNo);
            for (DSConsequence consequence : list) {
                if (DSConsequence.ConsequenceStrength.recommendation.equals(consequence.getConsequenceStrength())) {
                    recommendations.add(consequence.getText());
                }
            }
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Error evaluating billing guidelines{}", LogSafe.exceptionTrace(ex));
        }
        return recommendations;
    }

    private Date parseAppointmentDate(HttpServletRequest request, boolean bFirstDisp) {
        SimpleDateFormat fullForm = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        String year = request.getParameter("year");
        String month = request.getParameter("month");
        String day = request.getParameter("day");
        String startTime = request.getParameter("start_time");
        String apptDateParam = request.getParameter("appointment_date");
        String source;
        if (year == null || month == null || day == null) {
            Calendar cal = Calendar.getInstance();
            String sDay = String.valueOf(cal.get(Calendar.DATE));
            String sMonth = String.valueOf(cal.get(Calendar.MONTH) + 1);
            String sYear = String.valueOf(cal.get(Calendar.YEAR));
            String sTime = startTime == null ? "00:00AM" : startTime;
            source = bFirstDisp ? (sYear + "-" + sMonth + "-" + sDay + " " + sTime) : (apptDateParam + " " + sTime);
        } else if (startTime == null) {
            source = bFirstDisp ? (year + "-" + month + "-" + day + " 00:00 AM") : (apptDateParam + " 00:00AM");
        } else {
            source = bFirstDisp ? (year + "-" + month + "-" + day + " " + startTime) : (apptDateParam + " " + startTime);
        }
        try {
            return fullForm.parse(source);
        } catch (ParseException ex) {
            throw new IllegalArgumentException("Invalid appointment date or time", ex);
        }
    }

    private PatientDetails loadPatientDetails(boolean bFirstDisp, String demoParam) {
        if (bFirstDisp || StringUtils.isEmpty(demoParam)) {
            return PatientDetails.EMPTY;
        }
        Demographic demo = demographicDao.getDemographic(demoParam);
        if (demo == null) {
            return PatientDetails.EMPTY;
        }
        String rawStatus = demo.getPatientStatus();
        String patientStatus = (rawStatus == null || "AC".equalsIgnoreCase(rawStatus)) ? "" : rawStatus;
        boolean disabled = "FI".equalsIgnoreCase(rawStatus) || "DE".equalsIgnoreCase(rawStatus) || "IN".equalsIgnoreCase(rawStatus);
        String rawRoster = demo.getRosterStatus();
        String rosterStatus = (rawRoster == null || "RO".equalsIgnoreCase(rawRoster)) ? "" : rawRoster;
        String alert = "";
        DemographicCust cust = demographicCustDao.find(Integer.parseInt(demoParam));
        if (cust != null) {
            alert = StringUtils.defaultString(cust.getAlert());
        }
        String hin = (StringUtils.defaultString(demo.getHin()) + " " + StringUtils.defaultString(demo.getVer())).replace("null", "");
        String dob = "(" + demo.getYearOfBirth() + "-" + demo.getMonthOfBirth() + "-" + demo.getDateOfBirth() + ")";
        return new PatientDetails(
                patientStatus,
                rosterStatus,
                disabled,
                StringUtils.trimToEmpty(demo.getAddress()),
                StringUtils.trimToEmpty(demo.getProvince()),
                StringUtils.trimToEmpty(demo.getCity()),
                StringUtils.trimToEmpty(demo.getPostal()),
                StringUtils.trimToEmpty(demo.getPhone()),
                StringUtils.trimToEmpty(demo.getPhone2()),
                StringUtils.trimToEmpty(demo.getEmail()),
                hin,
                dob,
                StringUtils.defaultString(demo.getSex()),
                alert);
    }

    private String resolveKeyword(HttpServletRequest request, HttpSession session, boolean appointmentTextRetry,
                                  boolean bFirstDisp, boolean bFromWL, String demoParam) {
        if (appointmentTextRetry) {
            return StringUtils.defaultString(request.getParameter("keyword"));
        }
        if (bFirstDisp && !bFromWL) {
            return "";
        }
        String name = "";
        String demoNoForName = StringUtils.trimToNull(demoParam);
        if (demoNoForName != null) {
            try {
                Demographic demForName = demographicDao.getDemographic(demoNoForName);
                if (demForName != null) {
                    String ln = StringUtils.defaultString(demForName.getLastName()).trim();
                    String fn = StringUtils.defaultString(demForName.getFirstName()).trim();
                    if (!ln.isEmpty() || !fn.isEmpty()) {
                        name = ln.isEmpty() ? fn : fn.isEmpty() ? ln : ln + "," + fn;
                    }
                }
            } catch (Exception ex) {
                MiscUtils.getLogger().warn("addappointment: could not resolve patient name{}", LogSafe.exceptionTrace(ex));
            }
        }
        if (name.isEmpty() && session != null && session.getAttribute("appointmentname") != null) {
            name = String.valueOf(session.getAttribute("appointmentname"));
        }
        return name;
    }

    private String resolveLocationFromSchedule(String apptDate, String providerNo) {
        String loc = findScheduleLocation(apptDate, providerNo, "c");
        if (!loc.isEmpty()) {
            return loc;
        }
        loc = findScheduleLocation(apptDate, providerNo, "b");
        if (!loc.isEmpty()) {
            return loc;
        }
        for (RSchedule schedule : safeList(rScheduleDao.findByProviderNoAndDates(providerNo, ConversionUtils.fromDateString(apptDate)))) {
            loc = schedule.getAvailHour();
        }
        String weekday = UtilDateUtilities.DateToString(UtilDateUtilities.getDateFromString(apptDate, "yyyy-MM-dd"), "EEE");
        int idx = 0;
        for (int i = 0; i < WEEKDAYS.length; i++) {
            if (WEEKDAYS[i].equalsIgnoreCase(weekday)) {
                idx = i;
                break;
            }
        }
        return StringUtils.defaultString(SxmlMisc.getXmlContent(loc, "A" + idx));
    }

    private String findScheduleLocation(String apptDate, String providerNo, String priority) {
        String result = "";
        for (ScheduleDate sd : safeList(scheduleDateDao.findByProviderStartDateAndPriority(
                providerNo, ConversionUtils.fromDateString(apptDate), priority))) {
            result = sd.getReason();
        }
        return StringUtils.defaultString(result);
    }

    private AddAppointmentViewModel.PasteData buildPasteData(ApptData apptObj, CarlosProperties props,
                                                             List<AppointmentStatus> activeStatuses) {
        if (apptObj == null) {
            return null;
        }
        String pasteStatus = "true".equals(props.getProperty("appointment.paste.status", "false"))
                ? ApptUtil.activeClipboardStatus(apptObj.getStatus(), activeStatuses) : null;
        boolean pasteLocation = "true".equals(props.getProperty("appointment.paste.location", "false"));
        return new AddAppointmentViewModel.PasteData(
                StringUtils.defaultString(apptObj.getDuration()),
                StringUtils.defaultString(apptObj.getName()),
                StringUtils.defaultString(apptObj.getDemographic_no()),
                StringUtils.defaultString(apptObj.getReason()),
                StringUtils.defaultString(apptObj.getReasonCode()),
                StringUtils.defaultString(apptObj.getNotes()),
                StringUtils.defaultString(apptObj.getResources()),
                StringUtils.defaultString(apptObj.getType()),
                StringUtils.defaultString(apptObj.getLocation()),
                StringUtils.defaultString(apptObj.getUrgency()),
                pasteStatus,
                pasteLocation);
    }

    private List<AddAppointmentViewModel.FormCompletionRow> loadFormCompletions(LoggedInInfo loggedInInfo,
                                                                                String formTblProp,
                                                                                String demoNo) {
        List<AddAppointmentViewModel.FormCompletionRow> rows = new ArrayList<>();
        for (String formTblName : StringUtils.defaultString(formTblProp).split(";")) {
            if (StringUtils.isNotEmpty(formTblName)) {
                for (EncounterForm ef : safeList(encounterFormDao.findByFormTable(formTblName))) {
                    rows.add(new AddAppointmentViewModel.FormCompletionRow(
                            StringUtils.defaultString(ef.getFormName()),
                            EctFormData.completion(loggedInInfo, demoNo, formTblName).messageKey()));
                }
            }
        }
        return rows;
    }

    private List<AddAppointmentViewModel.OverviewRow> loadOverviewRows(boolean bFromWL, String demoNo) {
        if (!bFromWL || StringUtils.isEmpty(demoNo)) {
            return List.of();
        }
        List<AddAppointmentViewModel.OverviewRow> rows = new ArrayList<>();
        int patientId = Integer.parseInt(demoNo);
        Calendar cal = Calendar.getInstance();
        Date start = cal.getTime();
        cal.add(Calendar.YEAR, 1);
        appendOverviewRows(rows, appointmentDao.search_appt_future(patientId, start, cal.getTime()));
        cal = Calendar.getInstance();
        cal.add(Calendar.YEAR, -1);
        appendOverviewRows(rows, appointmentDao.search_appt_past(patientId, start, cal.getTime()));
        return rows;
    }

    private void appendOverviewRows(List<AddAppointmentViewModel.OverviewRow> target, List<Object[]> source) {
        int count = 0;
        for (Object[] result : safeList(source)) {
            count++;
            if (count > OVERVIEW_PAGE_SIZE) {
                break;
            }
            Appointment appt = (Appointment) result[0];
            Provider provider = (Provider) result[1];
            String status = appt.getStatus();
            String statusKind = status == null ? "" : (status.startsWith("N") ? "NO_SHOW" : (status.startsWith("C") ? "CANCELLED" : ""));
            target.add(new AddAppointmentViewModel.OverviewRow(
                    ConversionUtils.toDateString(appt.getAppointmentDate()),
                    ConversionUtils.toTimeString(appt.getStartTime()),
                    provider == null ? "" : StringUtils.defaultString(provider.getFormattedName()),
                    statusKind));
        }
    }

    private String resolveProviderLabel(String providerNo, Locale locale) {
        if (StringUtils.isBlank(providerNo)) {
            return "";
        }
        Provider provider = providerDao.getProvider(providerNo);
        if (provider == null) {
            return providerNo;
        }
        String label = StringUtils.defaultString(provider.getFormattedName());
        if (!"1".equals(provider.getStatus())) {
            label = label + " (" + LocaleUtils.getMessage(locale, "admin.provider.formStatusInactive") + ")";
        }
        return label;
    }

    private static int parseTimeoutSeconds(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private record PatientDetails(String patientStatus, String rosterStatus, boolean disabled, String address,
                                  String province, String city, String postal, String phone, String phone2,
                                  String email, String hin, String dob, String sex, String alert) {
        static final PatientDetails EMPTY = new PatientDetails("", "", false, "", "", "", "", "", "", "", "", "", "", "");
    }
}
