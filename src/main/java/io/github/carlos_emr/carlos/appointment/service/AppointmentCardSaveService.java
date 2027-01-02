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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/appointmentaddrecordcard.jsp
 * and WEB-INF/jsp/appointment/appointmentaddrecordprint.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.service;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict;
import io.github.carlos_emr.carlos.appointment.web.AppointmentAddCardViewModel;
import io.github.carlos_emr.carlos.appointment.web.AppointmentAddPrintViewModel;
import io.github.carlos_emr.carlos.appointment.web.OpenProgram;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Handles persistence, audit logging, event dispatch, and display-model creation for the
 * appointment card save flow and the add-and-print flow previously embedded in JSP scriptlets.
 *
 * @since 2027-01-01
 */
@Service
public class AppointmentCardSaveService {

    private static final int CARD_PAGE_SIZE = 5;
    private static final String MC_NUMBER_KEY = "appt_mc_number";

    private final ScheduleManager scheduleManager;
    private final SecurityInfoManager securityInfoManager;
    private final OscarAppointmentDao appointmentDao;
    private final DemographicManager demographicManager;
    private final DemographicMergeResolver mergeResolver;
    private final EventService eventService;

    /**
     * Creates the save service for card and print booking endpoints.
     *
     * @param scheduleManager     ScheduleManager used for guarded add/update operations
     * @param securityInfoManager SecurityInfoManager used for the existing patient-level card check
     * @param appointmentDao      OscarAppointmentDao used to query future card rows and persist print bookings
     * @param demographicManager  DemographicManager used to load patient records with {@code _demographic} read checks
     * @param mergeResolver       DemographicMergeResolver used to follow merged charts on print booking
     * @param eventService        EventService notified when an appointment is created
     */
    public AppointmentCardSaveService(ScheduleManager scheduleManager,
                                      SecurityInfoManager securityInfoManager,
                                      OscarAppointmentDao appointmentDao,
                                      DemographicManager demographicManager,
                                      DemographicMergeResolver mergeResolver,
                                      EventService eventService) {
        this.scheduleManager = scheduleManager;
        this.securityInfoManager = securityInfoManager;
        this.appointmentDao = appointmentDao;
        this.demographicManager = demographicManager;
        this.mergeResolver = mergeResolver;
        this.eventService = eventService;
    }

    /**
     * Saves (or updates) an appointment from the card submission and builds the printable card model.
     *
     * @param actor   LoggedInInfo signed-in user
     * @param request HttpServletRequest holding the posted appointment form parameters
     * @return AppointmentAddCardViewModel display model for {@code appointmentaddrecordcard.jsp}
     */
    @Transactional
    public AppointmentAddCardViewModel saveAndBuildCard(LoggedInInfo actor, HttpServletRequest request) {
        String demographicParam = request.getParameter("demographic_no");
        int demographicNo = StringUtils.isNotEmpty(demographicParam) ? Integer.parseInt(demographicParam) : 0;

        AppointmentPatientAccess.require(actor, securityInfoManager, demographicNo, "w");

        Integer savedApptId;
        String patientName;
        int programId = OpenProgram.of(request);
        String appointmentNoParam = request.getParameter("appointment_no");
        if (appointmentNoParam == null) {
            Appointment appointment = new Appointment();
            appointment.setProviderNo(request.getParameter("provider_no"));
            appointment.setAppointmentDate(ConversionUtils.fromDateString(request.getParameter("appointment_date")));
            appointment.setStartTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("start_time")));
            appointment.setEndTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("end_time")));
            appointment.setName(request.getParameter("keyword"));
            appointment.setNotes(request.getParameter("notes"));
            appointment.setReason(request.getParameter("reason"));
            appointment.setLocation(request.getParameter("location"));
            appointment.setResources(request.getParameter("resources"));
            appointment.setType(request.getParameter("type"));
            appointment.setStyle(request.getParameter("style"));
            appointment.setBilling(request.getParameter("billing"));
            appointment.setStatus(request.getParameter("status"));
            appointment.setRemarks(request.getParameter("remarks"));
            appointment.setUrgency(StringUtils.defaultString(request.getParameter("urgency")));
            appointment.setDemographicNo(demographicNo);
            appointment.setProgramId(programId);
            appointment.setCreateDateTime(ConversionUtils.fromDateString(request.getParameter("createdatetime")));
            appointment.setReasonCode(Integer.parseInt(request.getParameter("reasonCode")));
            scheduleManager.addAppointment(actor, actor.getLoggedInSecurity(), appointment);
            savedApptId = appointment.getId();
            patientName = appointment.getName();
        } else {
            Appointment updated = scheduleManager.updateAppointment(actor, Integer.valueOf(appointmentNoParam),
                    AppointmentEditConflict.submittedVersion(request), appt -> {
                        appt.setProviderNo(request.getParameter("provider_no"));
                        appt.setAppointmentDate(ConversionUtils.fromDateString(request.getParameter("appointment_date")));
                        appt.setStartTime(ConversionUtils.fromTimeString(
                                MyDateFormat.getTimeXX_XX_XX(request.getParameter("start_time"))));
                        appt.setEndTime(ConversionUtils.fromTimeString(
                                MyDateFormat.getTimeXX_XX_XX(request.getParameter("end_time"))));
                        appt.setName(request.getParameter("keyword"));
                        appt.setNotes(request.getParameter("notes"));
                        appt.setReason(request.getParameter("reason"));
                        appt.setLocation(request.getParameter("location"));
                        appt.setResources(request.getParameter("resources"));
                        appt.setType(request.getParameter("type"));
                        appt.setStyle(request.getParameter("style"));
                        appt.setBilling(request.getParameter("billing"));
                        appt.setStatus(request.getParameter("status"));
                        appt.setLastUpdateUser(actor.getLoggedInProviderNo());
                        appt.setRemarks(request.getParameter("remarks"));
                        appt.setUpdateDateTime(new Date());
                        appt.setUrgency(StringUtils.defaultString(request.getParameter("urgency")));
                        appt.setDemographicNo(demographicNo);
                        appt.setProgramId(programId);
                        appt.setReasonCode(Integer.parseInt(request.getParameter("reasonCode")));
                    });
            savedApptId = updated.getId();
            patientName = updated.getName();
        }

        if (savedApptId == null) {
            return new AppointmentAddCardViewModel(false, null, List.of());
        }

        List<AppointmentAddCardViewModel.Row> rows = buildCardRows(request, demographicNo);
        OtherIdManager.saveIdAppointment(savedApptId, MC_NUMBER_KEY, request.getParameter(MC_NUMBER_KEY));
        eventService.appointmentCreated(this, savedApptId.toString(), request.getParameter("provider_no"));
        return new AppointmentAddCardViewModel(true, StringUtils.defaultString(patientName), rows);
    }

    /**
     * Persists a new appointment for the add-and-print flow, preserving {@link DemographicManager} reads
     * while recording the authenticated creator and an appointment creation audit entry.
     *
     * @param actor   LoggedInInfo signed-in user
     * @param request HttpServletRequest holding the posted appointment form parameters
     * @return AppointmentAddPrintViewModel display model for {@code appointmentaddrecordprint.jsp}
     */
    @Transactional
    public AppointmentAddPrintViewModel addAndPrint(LoggedInInfo actor, HttpServletRequest request) {
        String demographicParam = request.getParameter("demographic_no");
        String providerNo = request.getParameter("provider_no");
        String appointmentDate = request.getParameter("appointment_date");
        String createDateTime = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd HH:mm:ss");

        Appointment appointment = new Appointment();
        appointment.setProviderNo(providerNo);
        appointment.setAppointmentDate(ConversionUtils.fromDateString(appointmentDate));
        appointment.setStartTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("start_time")));
        appointment.setEndTime(ConversionUtils.fromTimeStringNoSeconds(request.getParameter("end_time")));
        appointment.setName(request.getParameter("keyword"));
        appointment.setNotes(request.getParameter("notes"));
        appointment.setReason(request.getParameter("reason"));
        appointment.setLocation(request.getParameter("location"));
        appointment.setResources(request.getParameter("resources"));
        appointment.setType(request.getParameter("type"));
        appointment.setStyle(request.getParameter("style"));
        appointment.setBilling(request.getParameter("billing"));
        appointment.setStatus(request.getParameter("status"));
        appointment.setCreateDateTime(ConversionUtils.fromTimestampString(createDateTime));
        appointment.setCreator(actor.getLoggedInProviderNo());
        appointment.setRemarks(request.getParameter("remarks"));
        appointment.setReasonCode(Integer.parseInt(request.getParameter("reasonCode")));

        if (StringUtils.isNotEmpty(demographicParam)) {
            int requestedPatient = Integer.parseInt(demographicParam);
            // Keep loading the requested patient through DemographicManager so existing _demographic read checks stay intact.
            demographicManager.getDemographic(actor, demographicParam);
            Integer head = mergeResolver.findHead(requestedPatient);
            int targetPatient = head == null ? requestedPatient : head;
            appointment.setDemographicNo(targetPatient);

            Demographic demo = demographicManager.getDemographic(actor, String.valueOf(targetPatient));
            if (demo != null) {
                appointment.setName(demo.getLastName() + "," + demo.getFirstName());
            }
        } else {
            appointment.setDemographicNo(0);
            appointment.setName(request.getParameter("keyword"));
        }

        appointment.setProgramId(OpenProgram.of(request));
        appointment.setUrgency(StringUtils.defaultString(request.getParameter("urgency")));

        appointmentDao.persist(appointment);
        Integer apptNo = appointment.getId();
        if (apptNo != null) {
            OtherIdManager.saveIdAppointment(apptNo, MC_NUMBER_KEY, request.getParameter(MC_NUMBER_KEY));
            eventService.appointmentCreated(this, apptNo.toString(), providerNo);
            LogAction.addLog(actor, LogConst.ADD, LogConst.CON_APPT, apptNo.toString(),
                    appointment.getDemographicNo() > 0 ? String.valueOf(appointment.getDemographicNo()) : null, null);
        }
        return new AppointmentAddPrintViewModel(true,
                StringUtils.defaultString(providerNo), StringUtils.defaultString(appointmentDate));
    }

    private List<AppointmentAddCardViewModel.Row> buildCardRows(HttpServletRequest request, int demographicNo) {
        if (demographicNo == 0) {
            String apptDate = StringUtils.defaultString(request.getParameter("appointment_date"));
            String apptTime = MyDateFormat.getTimeXX_XXampm(MyDateFormat.getTimeXX_XX_XX(request.getParameter("start_time")));
            return List.of(new AppointmentAddCardViewModel.Row(apptDate, apptTime, ""));
        }

        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.YEAR, 1);
        List<Object[]> results = appointmentDao.search_appt_future(demographicNo, new Date(), cal.getTime());
        List<AppointmentAddCardViewModel.Row> rows = new ArrayList<>();
        for (Object[] result : results) {
            if (rows.size() >= CARD_PAGE_SIZE) {
                break;
            }
            Appointment ap = (Appointment) result[0];
            Provider provider = (Provider) result[1];
            String apptTime = MyDateFormat.getTimeXX_XXampm(ConversionUtils.toTimeStringNoSeconds(ap.getStartTime()));
            String firstInitial = StringUtils.defaultString(provider.getFirstName());
            String providerName = StringUtils.defaultString(provider.getLastName()) + ", "
                    + (firstInitial.isEmpty() ? "" : firstInitial.substring(0, 1));
            rows.add(new AppointmentAddCardViewModel.Row(
                    ConversionUtils.toDateString(ap.getAppointmentDate()), apptTime, providerName));
        }
        return rows;
    }
}
