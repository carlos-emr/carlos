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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/editappointment.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.web;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict;
import io.github.carlos_emr.carlos.appt.ApptData;
import io.github.carlos_emr.carlos.appt.ApptUtil;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * Builds {@link EditAppointmentViewModel} for {@code editappointment.jsp}. Always loads patient
 * records through {@link DemographicManager} so existing {@code _demographic} read checks remain intact.
 *
 * @since 2027-01-01
 */
@Service
public class EditAppointmentViewModelAssembler {

    private static final DateTimeFormatter STORED_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-M-d H:m:s");

    private final DemographicCustDao demographicCustDao;
    private final EncounterFormDao encounterFormDao;
    private final DemographicManager demographicManager;
    private final OscarAppointmentDao appointmentDao;
    private final ProviderDataDao providerDataDao;
    private final SiteDao siteDao;
    private final ProviderDao providerDao;
    private final BillingONCHeader1Dao cheader1Dao;
    private final BillingONExtDao billingOnExtDao;
    private final LookupListManager lookupListManager;
    private final AppointmentTypeDao appointmentTypeDao;
    private final AppointmentStatusDao appointmentStatusDao;

    /**
     * Creates the assembler with all DAOs and managers needed to populate Edit Appointment.
     */
    public EditAppointmentViewModelAssembler(DemographicCustDao demographicCustDao,
                                             EncounterFormDao encounterFormDao,
                                             DemographicManager demographicManager,
                                             OscarAppointmentDao appointmentDao,
                                             ProviderDataDao providerDataDao,
                                             SiteDao siteDao,
                                             ProviderDao providerDao,
                                             BillingONCHeader1Dao cheader1Dao,
                                             BillingONExtDao billingOnExtDao,
                                             LookupListManager lookupListManager,
                                             AppointmentTypeDao appointmentTypeDao,
                                             AppointmentStatusDao appointmentStatusDao) {
        this.demographicCustDao = demographicCustDao;
        this.encounterFormDao = encounterFormDao;
        this.demographicManager = demographicManager;
        this.appointmentDao = appointmentDao;
        this.providerDataDao = providerDataDao;
        this.siteDao = siteDao;
        this.providerDao = providerDao;
        this.cheader1Dao = cheader1Dao;
        this.billingOnExtDao = billingOnExtDao;
        this.lookupListManager = lookupListManager;
        this.appointmentTypeDao = appointmentTypeDao;
        this.appointmentStatusDao = appointmentStatusDao;
    }

    /**
     * Assembles the complete immutable view model for the Edit Appointment form.
     *
     * @param loggedInInfo    LoggedInInfo signed-in user
     * @param request         HttpServletRequest carrying query/form parameters and retry attributes
     * @param apptFromRequest Appointment loaded by the controller, or {@code null} to look up by {@code appointment_no}
     * @return EditAppointmentViewModel display model
     */
    public EditAppointmentViewModel assemble(LoggedInInfo loggedInInfo,
                                             HttpServletRequest request,
                                             Appointment apptFromRequest) {
        HttpSession session = request.getSession(false);
        Locale locale = request.getLocale() != null ? request.getLocale() : Locale.getDefault();
        String contextPath = StringUtils.defaultString(request.getContextPath());
        CarlosProperties props = CarlosProperties.getInstance();

        String curProviderNo = StringUtils.defaultString(request.getParameter("provider_no"));
        String appointmentNo = StringUtils.defaultString(request.getParameter("appointment_no"));
        String userNo = session == null ? null : (String) session.getAttribute("user");
        String userFirstName = session == null ? "" : StringUtils.defaultString((String) session.getAttribute("userfirstname"));
        String userLastName = session == null ? "" : StringUtils.defaultString((String) session.getAttribute("userlastname"));

        boolean appointmentTextRetry = Boolean.TRUE.equals(request.getAttribute("appointmentTextRetry"));
        boolean bFirstDisp = request.getParameter("bFirstDisp") == null
                || "true".equals(request.getParameter("bFirstDisp"));
        if (appointmentTextRetry) {
            bFirstDisp = false;
        }

        Appointment loaded = apptFromRequest != null ? apptFromRequest : findAppointment(appointmentNo);
        String demographicNox = request.getParameter("demographic_no");
        if (StringUtils.isEmpty(demographicNox) && loaded != null) {
            demographicNox = String.valueOf(loaded.getDemographicNo());
        }
        Demographic demographicTmp = demographicManager.getDemographic(loggedInInfo, demographicNox);

        ProviderPreference preference = session == null ? null
                : (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
        String myGroupNo = preference == null ? "" : StringUtils.defaultString(preference.getMyGroupNo());

        boolean statusEditable = props.isAppointmentStatusEditingEnabled();
        List<AppointmentStatus> activeStatuses = safeList(appointmentStatusDao.findActive());
        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        List<Site> rawSites = safeList(siteDao.getActiveSitesByProviderNo(userNo));

        Appointment appt = bFirstDisp ? loaded : null;
        String cdsDemographicNo = appt != null ? String.valueOf(appt.getDemographicNo())
                : StringUtils.defaultString(request.getParameter("demographic_no"));

        String statusCode = bFirstDisp && appt != null ? appt.getStatus() : request.getParameter("status");
        String importedStatus = bFirstDisp && appt != null ? appt.getImportedStatus() : null;
        String signOrVerify = "";
        if (statusEditable && statusCode != null && statusCode.length() > 1
                && (statusCode.endsWith("S") || statusCode.endsWith("V"))
                && !statusCode.equals(ApptUtil.activeClipboardStatus(statusCode, activeStatuses))) {
            signOrVerify = statusCode.substring(statusCode.length() - 1);
            statusCode = statusCode.substring(0, statusCode.length() - 1);
        }

        String demono = "";
        if (bFirstDisp && appt != null) {
            demono = String.valueOf(appt.getDemographicNo());
        } else if (StringUtils.isNotEmpty(request.getParameter("demographic_no"))) {
            demono = request.getParameter("demographic_no");
        }

        String chartNo = "";
        String phone = "";
        String rosterStatus = "";
        String patientStatus = "";
        String alert = "";
        Demographic patientDemo = null;
        if (!"0".equals(demono) && !demono.isEmpty()) {
            patientDemo = demographicManager.getDemographic(loggedInInfo, demono);
            if (patientDemo != null) {
                chartNo = StringUtils.trimToEmpty(patientDemo.getChartNo());
                phone = StringUtils.trimToEmpty(patientDemo.getPhone());
                rosterStatus = StringUtils.defaultString(patientDemo.getRosterStatus());
                patientStatus = StringUtils.defaultString(patientDemo.getPatientStatus());
            }
            if (demono.matches("\\d+")) {
                DemographicCust cust = demographicCustDao.find(Integer.parseInt(demono));
                if (cust != null) {
                    alert = StringUtils.defaultString(cust.getAlert());
                }
            }
        }

        boolean displayRoster = !rosterStatus.isEmpty() && !"RO".equalsIgnoreCase(rosterStatus);
        String displayPatientStatus = (patientStatus.isEmpty() || "AC".equalsIgnoreCase(patientStatus)) ? "" : patientStatus;
        boolean showStatusBanner = displayRoster || !displayPatientStatus.isEmpty();
        String statusBannerText = showStatusBanner
                ? ((displayPatientStatus.isEmpty() ? "" : displayPatientStatus + "\u00a0") + (displayRoster ? rosterStatus : ""))
                : "";

        String providerNameHeader = "";
        if (bFirstDisp && appt != null && StringUtils.isNotEmpty(appt.getProviderNo())) {
            ProviderData prov = providerDataDao.find(appt.getProviderNo());
            if (prov != null) {
                String name = StringUtils.defaultString(prov.getLastName()) + ", " + StringUtils.defaultString(prov.getFirstName());
                if (!name.isEmpty()) {
                    providerNameHeader = "(" + name + ")";
                }
            }
        }

        boolean allowMultipleSameDayGroup = !"no".equalsIgnoreCase(props.getProperty("allowMultipleSameDayGroupAppt", ""));
        String textLabelKey = (String) request.getAttribute("appointmentTextLabelKey");
        String textMessageKey = (String) request.getAttribute("appointmentTextMessageKey");
        Integer textMaximum = (Integer) request.getAttribute("appointmentTextMaximum");
        EditAppointmentViewModel.Settings settings = buildSettings(contextPath, request, locale);

        if (bFirstDisp && appt == null) {
            return new EditAppointmentViewModel(
                    true, appointmentTextRetry, textLabelKey, textMessageKey, textMaximum,
                    showStatusBanner, statusBannerText, !alert.isEmpty(), alert,
                    false, allowMultipleSameDayGroup, statusEditable, multisites, false,
                    false, false, false, providerNameHeader, appointmentNo, curProviderNo,
                    demono, cdsDemographicNo, "", "", "", "", "", "", "", "", "", "", "",
                    "", "", "", "", "", "", "", "", false, "", false, "", "", "", "", "", "",
                    "", "", "", "", "", "", AppointmentEditConflict.PARAMETER, "", false,
                    phone, rosterStatus, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), settings);
        }

        String strApptDate = bFirstDisp ? ConversionUtils.toDateString(appt.getAppointmentDate())
                : StringUtils.defaultString(request.getParameter("appointment_date"));
        boolean multipleSameDayGroupAppt = false;
        if (!allowMultipleSameDayGroup && !bFirstDisp && !"0".equals(demono) && !demono.isEmpty()) {
            List<Appointment> aa = safeList(appointmentDao.search_group_day_appt(
                    myGroupNo, Integer.parseInt(demono), ConversionUtils.fromDateString(strApptDate)));
            long numSameDayGroupAppts = aa.stream()
                    .filter(candidate -> !appointmentTextRetry || loaded == null
                            || !Objects.equals(candidate.getId(), loaded.getId()))
                    .count();
            multipleSameDayGroupAppt = numSameDayGroupAppts > 0;
        }

        String doctorNo = "";
        if (bFirstDisp) {
            Demographic demo = Objects.equals(demono, String.valueOf(appt.getDemographicNo()))
                    ? patientDemo : demographicManager.getDemographic(loggedInInfo, String.valueOf(appt.getDemographicNo()));
            if (demo == null && demographicTmp != null
                    && Objects.equals(String.valueOf(demographicTmp.getDemographicNo()), String.valueOf(appt.getDemographicNo()))) {
                demo = demographicTmp;
            }
            doctorNo = demo != null ? StringUtils.defaultString(demo.getProviderNo()) : "";
        } else if (StringUtils.isNotEmpty(request.getParameter("doctor_no"))) {
            doctorNo = request.getParameter("doctor_no");
        }

        int everyMin = 1;
        String keyword;
        if (appointmentTextRetry) {
            keyword = StringUtils.defaultString(request.getParameter("keyword"));
        } else if (bFirstDisp) {
            everyMin = durationMinutes(appt);
            if (!"0".equals(demono) && !demono.isEmpty() && patientDemo != null) {
                keyword = StringUtils.defaultString(patientDemo.getLastName()) + ","
                        + StringUtils.defaultString(patientDemo.getFirstName());
            } else {
                keyword = StringUtils.defaultString(appt.getName());
            }
        } else {
            keyword = StringUtils.defaultString(request.getParameter("name"));
        }

        String durationParam = request.getParameter("duration");
        String duration = (durationParam != null && !" ".equals(durationParam)
                && !durationParam.isEmpty() && !"null".equals(durationParam))
                ? durationParam : String.valueOf(everyMin);

        String searchMode = request.getParameter("search_mode");
        if (StringUtils.isEmpty(searchMode)) {
            searchMode = props.getProperty("default_search_mode", "search_name");
        }

        String rCode = (bFirstDisp && appt.getReasonCode() != null)
                ? appt.getReasonCode().toString() : request.getParameter("reasonCode");
        LookupList reasonList = lookupListManager.findLookupListByName(loggedInInfo, "reasonCode");
        List<EditAppointmentViewModel.ReasonCodeOption> reasonOptions = new ArrayList<>();
        if (reasonList != null && reasonList.getItems() != null) {
            for (LookupListItem item : reasonList.getItems()) {
                if (item.isActive()) {
                    String idStr = String.valueOf(item.getId());
                    reasonOptions.add(new EditAppointmentViewModel.ReasonCodeOption(
                            idStr,
                            StringUtils.defaultString(item.getValue()),
                            StringUtils.defaultString(item.getLabel()),
                            Objects.equals(rCode, idStr)));
                }
            }
        }

        boolean hasMoreAddr = multisites || !StringUtils.defaultString(props.getProperty("scheduleSiteID", "")).isEmpty();
        String loc = bFirstDisp ? StringUtils.defaultString(appt.getLocation()) : StringUtils.defaultString(request.getParameter("location"));
        String rawLocationColor = multisites
                ? ApptUtil.getColorFromLocation(rawSites, loc)
                : (hasMoreAddr ? ApptUtil.getColorFromLocation(
                props.getProperty("scheduleSiteID", ""), props.getProperty("scheduleSiteColor", ""), loc) : "white");
        String locationColor = SiteChoice.cssColor(rawLocationColor, "");
        boolean siteSelected = !multisites;
        List<EditAppointmentViewModel.SiteOption> siteOptions = new ArrayList<>();
        for (Site site : rawSites) {
            String siteName = StringUtils.defaultString(site.getName());
            boolean selected = siteName.equals(loc);
            if (selected) {
                siteSelected = true;
            }
            siteOptions.add(new EditAppointmentViewModel.SiteOption(
                    siteName,
                    StringUtils.defaultString(site.getShortName()),
                    SiteChoice.cssColor(site.getBgColor(), ""),
                    selected));
        }

        String userId = bFirstDisp ? StringUtils.defaultString(appt.getCreator()) : StringUtils.defaultString(request.getParameter("user_id"));
        String origDate = bFirstDisp ? ConversionUtils.toTimestampString(appt.getCreateDateTime()) : request.getParameter("createDate");
        String lastDateTime = bFirstDisp ? ConversionUtils.toTimestampString(appt.getUpdateDateTime()) : request.getParameter("updatedatetime");
        if (StringUtils.isBlank(lastDateTime)) {
            lastDateTime = bFirstDisp ? ConversionUtils.toTimestampString(appt.getCreateDateTime()) : request.getParameter("createdatetime");
        }

        DateTimeFormatter displayFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
                .withLocale(locale).withZone(ZoneId.systemDefault());
        String createDateDisplay = formatTimestamp(origDate, displayFormatter);
        String lastDateTimeDisplay = formatTimestamp(lastDateTime, displayFormatter);

        GregorianCalendar now = new GregorianCalendar();
        String createdDateTimeRaw = now.get(Calendar.YEAR) + "-" + (now.get(Calendar.MONTH) + 1) + "-"
                + now.get(Calendar.DAY_OF_MONTH) + " " + now.get(Calendar.HOUR_OF_DAY) + ":"
                + now.get(Calendar.MINUTE) + ":" + now.get(Calendar.SECOND);

        boolean mcNumberEnabled = props.isPropertyActive("mc_number");
        String mcNumber = "";
        if (mcNumberEnabled) {
            mcNumber = bFirstDisp ? StringUtils.defaultString(OtherIdManager.getApptOtherId(appointmentNo, "appt_mc_number"))
                    : StringUtils.defaultString(request.getParameter("appt_mc_number"));
        }

        int curSelect = -1;
        List<EditAppointmentViewModel.StatusOption> statusOptions = new ArrayList<>();
        if (statusEditable) {
            for (int i = 0; i < activeStatuses.size(); i++) {
                AppointmentStatus item = activeStatuses.get(i);
                String code = StringUtils.defaultString(item.getStatus());
                boolean selected = Objects.equals(code, statusCode);
                if (selected) {
                    curSelect = i;
                }
                statusOptions.add(new EditAppointmentViewModel.StatusOption(
                        code,
                        code + signOrVerify,
                        StringUtils.defaultString(item.getDescription()),
                        SiteChoice.cssColor(item.getColor(), ""),
                        selected));
            }
        }
        String selectedStatusColor = curSelect >= 0 ? SiteChoice.cssColor(activeStatuses.get(curSelect).getColor(), "") : "";
        boolean showUnlistedStatus = statusEditable && curSelect < 0 && StringUtils.isNotEmpty(statusCode);

        String currentType = StringUtils.defaultString(bFirstDisp ? appt.getType() : StringUtils.trimToEmpty(request.getParameter("type")));
        List<AppointmentType> rawTypes = safeList(appointmentTypeDao.listAll());
        boolean currentTypeListed = currentType.isEmpty();
        for (AppointmentType type : rawTypes) {
            currentTypeListed |= currentType.equalsIgnoreCase(type.getName());
        }
        List<EditAppointmentViewModel.TypeOption> typeOptions = new ArrayList<>();
        for (AppointmentType type : rawTypes) {
            typeOptions.add(new EditAppointmentViewModel.TypeOption(
                    StringUtils.defaultString(type.getName()),
                    type.getDuration(),
                    StringUtils.defaultString(type.getReason()),
                    StringUtils.defaultString(type.getLocation()),
                    StringUtils.defaultString(type.getNotes()),
                    StringUtils.defaultString(type.getResources()),
                    currentType.equalsIgnoreCase(type.getName())));
        }

        String lastCreatorDisplay = StringUtils.defaultString(request.getParameter("user_id"));
        if (bFirstDisp) {
            if (appt.getLastUpdateUser() != null) {
                ProviderData provider = providerDataDao.findByProviderNo(appt.getLastUpdateUser());
                lastCreatorDisplay = provider == null ? "" : StringUtils.defaultString(provider.getLastName())
                        + ", " + StringUtils.defaultString(provider.getFirstName());
            } else {
                lastCreatorDisplay = StringUtils.defaultString(appt.getCreator());
            }
        }

        boolean urgencyChecked = bFirstDisp
                ? "critical".equals(appt.getUrgency())
                : "critical".equals(request.getParameter("urgency"));

        ApptData apptObj = ApptUtil.getAppointmentFromSession(request);
        boolean showPasteLink = bFirstDisp && apptObj != null;
        boolean pasteRestricted = false;
        if (showPasteLink && !allowMultipleSameDayGroup && StringUtils.isNotEmpty(demono)) {
            List<Appointment> aa = safeList(appointmentDao.search_group_day_appt(
                    myGroupNo, Integer.parseInt(demono), appt.getAppointmentDate()));
            pasteRestricted = !aa.isEmpty();
        }

        List<EditAppointmentViewModel.InvoiceRow> outstandingInvoices = loadOutstandingInvoices(props, demographicNox);
        List<EditAppointmentViewModel.FormCompletionRow> formCompletions =
                loadFormCompletions(loggedInInfo, props.getProperty("appt_formTbl", ""), demono);

        return new EditAppointmentViewModel(
                false,
                appointmentTextRetry,
                textLabelKey,
                textMessageKey,
                textMaximum,
                showStatusBanner,
                statusBannerText,
                !alert.isEmpty(),
                alert,
                multipleSameDayGroupAppt,
                allowMultipleSameDayGroup,
                statusEditable,
                multisites,
                siteSelected,
                mcNumberEnabled,
                showPasteLink,
                pasteRestricted,
                providerNameHeader,
                appointmentNo,
                curProviderNo,
                bFirstDisp ? (appt.getDemographicNo() == 0 ? "" : String.valueOf(appt.getDemographicNo()))
                        : StringUtils.defaultString(request.getParameter("demographic_no")),
                cdsDemographicNo,
                strApptDate,
                bFirstDisp ? ConversionUtils.toTimeStringNoSeconds(appt.getStartTime())
                        : StringUtils.defaultString(request.getParameter("start_time")),
                bFirstDisp ? ConversionUtils.toTimeStringNoSeconds(appt.getEndTime())
                        : StringUtils.defaultString(request.getParameter("end_time")),
                duration,
                searchMode,
                keyword,
                loaded == null ? "" : StringUtils.defaultString(loaded.getName()),
                StringUtils.defaultString(bFirstDisp ? appt.getReason() : request.getParameter("reason")),
                loaded == null ? "" : StringUtils.defaultString(loaded.getReason()),
                loc,
                locationColor,
                userId,
                StringUtils.defaultString(origDate),
                createDateDisplay,
                mcNumber,
                StringUtils.defaultString(statusCode),
                StringUtils.defaultString(importedStatus),
                selectedStatusColor,
                signOrVerify,
                showUnlistedStatus,
                currentType,
                !currentTypeListed,
                resolveProviderLabel(doctorNo, locale),
                chartNo,
                StringUtils.defaultString(bFirstDisp ? appt.getNotes() : request.getParameter("notes")),
                loaded == null ? "" : StringUtils.defaultString(loaded.getNotes()),
                StringUtils.defaultString(bFirstDisp ? appt.getResources() : request.getParameter("resources")),
                loaded == null ? "" : StringUtils.defaultString(loaded.getResources()),
                lastCreatorDisplay,
                bFirstDisp ? StringUtils.defaultString(lastDateTime) : StringUtils.defaultString(request.getParameter("lastcreatedatetime")),
                lastDateTimeDisplay,
                createdDateTimeRaw,
                userLastName + ", " + userFirstName,
                bFirstDisp ? StringUtils.defaultString(appt.getRemarks()) : "",
                AppointmentEditConflict.PARAMETER,
                bFirstDisp ? StringUtils.defaultString(appt.getEditVersion())
                        : StringUtils.defaultString(request.getParameter(AppointmentEditConflict.PARAMETER)),
                urgencyChecked,
                phone,
                rosterStatus,
                reasonOptions,
                siteOptions,
                statusOptions,
                typeOptions,
                outstandingInvoices,
                formCompletions,
                settings);
    }

    private EditAppointmentViewModel.Settings buildSettings(String contextPath, HttpServletRequest request, Locale locale) {
        ApptData apptObj = ApptUtil.getAppointmentFromSession(request);
        EditAppointmentViewModel.PasteData pasteData = apptObj == null ? null
                : new EditAppointmentViewModel.PasteData(
                StringUtils.defaultString(apptObj.getStatus()),
                StringUtils.defaultString(apptObj.getDuration()),
                StringUtils.defaultString(apptObj.getName()),
                StringUtils.defaultString(apptObj.getDemographic_no()),
                StringUtils.defaultString(apptObj.getChart_no()),
                StringUtils.defaultString(apptObj.getReason()),
                StringUtils.defaultString(apptObj.getNotes()),
                StringUtils.defaultString(apptObj.getLocation()),
                StringUtils.defaultString(apptObj.getResources()),
                StringUtils.defaultString(apptObj.getType()),
                StringUtils.defaultString(apptObj.getUrgency()));

        EditAppointmentViewModel.Messages messages = new EditAppointmentViewModel.Messages(
                LocaleUtils.getMessage(locale, "Appointment.msgFillNameField"),
                LocaleUtils.getMessage(locale, "report.appointmentReceipt.title"),
                LocaleUtils.getMessage(locale, "appointment.editappointment.msgReceiptPending"),
                LocaleUtils.getMessage(locale, "appointment.editappointment.msgNoShowBilledConfirmation"),
                LocaleUtils.getMessage(locale, "appointment.editappointment.msgCanceledBilledConfirmation"),
                LocaleUtils.getMessage(locale, "appointment.editappointment.msgDeleteBilledConfirmation"),
                LocaleUtils.getMessage(locale, "appointment.editappointment.msgDeleteConfirmation"),
                LocaleUtils.getMessage(locale, "Appointment.msgInvalidDateFormat"),
                LocaleUtils.getMessage(locale, "Appointment.msgFillTimeField"),
                LocaleUtils.getMessage(locale, "Appointment.msgFillValidTimeField"),
                LocaleUtils.getMessage(locale, "Appointment.msgCheckDuration"),
                LocaleUtils.getMessage(locale, "demographic.zdemographicfulltitlesearch.msgDobFormat"),
                LocaleUtils.getMessage(locale, "provider.preference.min"),
                LocaleUtils.getMessage(locale, "Appointment.formNotes"),
                LocaleUtils.getMessage(locale, "Appointment.formReason"),
                LocaleUtils.getMessage(locale, "Appointment.formResources"),
                LocaleUtils.getMessage(locale, "Appointment.formLocation"));

        return new EditAppointmentViewModel.Settings(
                contextPath + "/demographic/SearchDemographic",
                contextPath + "/demographic/DemographicEdit",
                contextPath + "/appointment/appointmentviewrecordcard",
                contextPath + "/demographic/ViewDemographicLabelPrintSetting",
                contextPath + "/appointment/appointmenteditrepeatbooking",
                contextPath + "/appointment/CancelRecord",
                contextPath + "/appointment/NoShowRecord",
                contextPath + "/appointment/CutRecord",
                contextPath + "/appointment/appointmentcopyrecord",
                contextPath + "/billing/CA/ON/BillingONCorrection",
                pasteData,
                messages);
    }

    private Appointment findAppointment(String appointmentNo) {
        if (StringUtils.isEmpty(appointmentNo)) {
            return null;
        }
        try {
            return appointmentDao.find(Integer.parseInt(appointmentNo));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private List<EditAppointmentViewModel.InvoiceRow> loadOutstandingInvoices(CarlosProperties props, String demographicNox) {
        if (!"ON".equals(props.getProperty("billregion", "ON"))
                || demographicNox == null || !demographicNox.matches("\\d+") || "0".equals(demographicNox)) {
            return List.of();
        }
        List<BillingONCHeader1> invoices = safeList(cheader1Dao.getBillCheader1ByDemographicNo(Integer.parseInt(demographicNox)));
        if (invoices.isEmpty()) {
            return List.of();
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        List<EditAppointmentViewModel.InvoiceRow> rows = new ArrayList<>();
        for (BillingONCHeader1 inv : invoices) {
            String payProgram = inv.getPayProgram();
            if (payProgram != null && payProgram.matches(BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY)) {
                BigDecimal payment = inv.getPaid() == null ? BigDecimal.ZERO : inv.getPaid();
                BigDecimal discount = defaultZero(billingOnExtDao.getAccountVal(inv.getId(), BillingONExtDao.KEY_DISCOUNT));
                BigDecimal credit = defaultZero(billingOnExtDao.getAccountVal(inv.getId(), BillingONExtDao.KEY_CREDIT));
                BigDecimal total = defaultZero(inv.getTotal());
                BigDecimal balance = total.subtract(payment).subtract(discount).add(credit);
                if (balance.compareTo(BigDecimal.ZERO) != 0) {
                    rows.add(new EditAppointmentViewModel.InvoiceRow(
                            String.valueOf(inv.getId()),
                            inv.getTimestamp() == null ? "" : fmt.format(inv.getTimestamp()),
                            total.toString(),
                            balance.toString()));
                }
            }
        }
        return rows;
    }

    private List<EditAppointmentViewModel.FormCompletionRow> loadFormCompletions(LoggedInInfo loggedInInfo,
                                                                                 String formTblProp,
                                                                                 String demono) {
        List<EditAppointmentViewModel.FormCompletionRow> rows = new ArrayList<>();
        for (String formTblName : StringUtils.defaultString(formTblProp).split(";")) {
            if (StringUtils.isNotEmpty(formTblName)) {
                for (EncounterForm ef : safeList(encounterFormDao.findByFormTable(formTblName))) {
                    rows.add(new EditAppointmentViewModel.FormCompletionRow(
                            StringUtils.defaultString(ef.getFormName()),
                            EctFormData.completion(loggedInInfo, demono, formTblName).messageKey()));
                }
            }
        }
        return rows;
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

    private static int durationMinutes(Appointment appt) {
        if (appt.getStartTime() == null || appt.getEndTime() == null) {
            return 1;
        }
        Calendar startCal = Calendar.getInstance();
        startCal.setTime(appt.getStartTime());
        Calendar endCal = Calendar.getInstance();
        endCal.setTime(appt.getEndTime());
        int endMinutes = endCal.get(Calendar.HOUR_OF_DAY) * 60 + endCal.get(Calendar.MINUTE);
        int startMinutes = startCal.get(Calendar.HOUR_OF_DAY) * 60 + startCal.get(Calendar.MINUTE);
        return endMinutes - startMinutes + 1;
    }

    private static String formatTimestamp(String raw, DateTimeFormatter formatter) {
        if (StringUtils.isBlank(raw)) {
            return "";
        }
        try {
            return formatter.format(LocalDateTime.parse(raw, STORED_TIMESTAMP));
        } catch (DateTimeParseException ignored) {
            return "";
        }
    }

    private static BigDecimal defaultZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }
}
