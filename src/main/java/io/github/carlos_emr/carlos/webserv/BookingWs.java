/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.appt.location.AppointmentLocationResolver;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import jakarta.jws.WebService;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.appointment.search.AppointmentType;
import io.github.carlos_emr.carlos.appointment.search.FilterDefinition;
import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.appointment.search.TimeSlot;
import io.github.carlos_emr.carlos.appointment.search.BookingError;
import io.github.carlos_emr.carlos.appointment.search.BookingType;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Appointment.BookingSource;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.AppointmentSearchManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;

import io.github.carlos_emr.carlos.appointment.search.AppointmentOptionTransfer;
import io.github.carlos_emr.carlos.appointment.search.AppointmentResults;
import io.github.carlos_emr.carlos.appointment.search.AppointmentConfirmationTransfer;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.documentManager.EDocUtil;

@WebService(targetNamespace = "http://ws.oscarehr.org/")
@Component
public class BookingWs extends AbstractWs {
    private static final Logger logger = MiscUtils.getLogger();
    private static final String APPOINTMENT_OBJECT = "_appointment";

    @Autowired
    private ScheduleManager scheduleManager;

    @Autowired
    private AppointmentSearchManager appointmentSearchManager;

    @Autowired
    private DemographicManager demographicManager;


    //public ScheduleTemplateCodeTransfer[] getScheduleTemplateCodes() {
    //	List<ScheduleTemplateCode> scheduleTemplateCodes = scheduleManager.getScheduleTemplateCodes();
    //	return (ScheduleTemplateCodeTransfer.toTransfer(scheduleTemplateCodes));
    //}

    //getAppointmentTypes

    public BookingType[] getAppointmentTypesByProvider(String providerNo) {
        requirePrivilege(APPOINTMENT_OBJECT, "r");
        SearchConfig config = appointmentSearchManager.getProviderSearchConfig(this.getLoggedInInfo().getLoggedInProviderNo());
        if (config == null) {
            return new BookingType[0];
        }
        List<AppointmentType> list = appointmentSearchManager.getAppointmentTypes(config, providerNo);

        BookingType[] result = new BookingType[list.size()];
        for (int i = 0; i < list.size(); i++) {
            AppointmentType appointmentType = list.get(i);
            result[i] = config.getBookingType(appointmentType, this.getLoggedInInfo().getLoggedInProviderNo());
        }
        return result;
    }

    public BookingType[] getExternalAppointmentTypes(Integer demographicNo) {
        requirePrivilege(APPOINTMENT_OBJECT, "r");
        requirePatientAccess(APPOINTMENT_OBJECT, "r", demographicNo);

        SearchConfig config = appointmentSearchManager.getProviderSearchConfig(this.getLoggedInInfo().getLoggedInProviderNo());
        if (config == null) return null;

        List<AppointmentType> list = appointmentSearchManager.getAppointmentTypes(config, demographicNo);

        BookingType[] result = new BookingType[list.size()];
        for (int i = 0; i < list.size(); i++) {
            AppointmentType appointmentType = list.get(i);
            result[i] = config.getBookingType(appointmentType, this.getLoggedInInfo().getLoggedInProviderNo());
        }
        return result;
    }

    //findAppointment
    public AppointmentResults findAppointment(Integer demographicNo, String appointmentTypeStr, Calendar startDate) {
        requirePrivilege(APPOINTMENT_OBJECT, "r");
        requirePatientAccess(APPOINTMENT_OBJECT, "r", demographicNo);
        String providerNo = this.getLoggedInInfo().getLoggedInProviderNo();
        SearchConfig config = appointmentSearchManager.getProviderSearchConfig(providerNo);
        AppointmentResults appointmentResults = null;
        Long appointmentTypeId = config == null ? null : config.getAppointmentTypeId(appointmentTypeStr);
        if (appointmentTypeId == null) { // if this is null the appt type was corrupt and shouldn't be trusted
            logger.error("ERROR: Appointment Type was not parsed returning System Error");
            appointmentResults = new AppointmentResults();
            appointmentResults.setBookingError(new BookingError("ERROR", "System Error"));
            return appointmentResults;
        }
        try {
            List<TimeSlot> timeslots = appointmentSearchManager.findAppointment(this.getLoggedInInfo(), config, demographicNo, appointmentTypeId, startDate);
            List<AppointmentOptionTransfer> apptList = new ArrayList<AppointmentOptionTransfer>();

            int dayYear = -1;
            Calendar lastDateSearched = null;
            for (TimeSlot app : timeslots) {
                app.setDemographicNo(demographicNo);
                Calendar availTime = app.getAvailableApptTime();
                if (dayYear == -1 || dayYear != availTime.get(Calendar.DAY_OF_YEAR)) {
                    dayYear = availTime.get(Calendar.DAY_OF_YEAR);
                }
                String timeDisplay = getTimeDisplayHtmlEscaped(getLoggedInInfo().getLocale(), availTime);
                app.setAppointmentType(appointmentTypeId);
                String encString = config.encrypt(app);
                lastDateSearched = app.getAvailableApptTime();

                AppointmentOptionTransfer appointmentOptionTransfer = new AppointmentOptionTransfer(availTime, timeDisplay, EDocUtil.getProviderName(app.getProviderNo()), encString);
                apptList.add(appointmentOptionTransfer);
            }

            Calendar nextStartDate = null;
            if (lastDateSearched != null && timeslots.size() > config.getNumberOfAppointmentOptionsToReturn()) {
                nextStartDate = (Calendar) lastDateSearched.clone();
                nextStartDate.add(Calendar.DAY_OF_YEAR, 1);
            } else {
                nextStartDate = (Calendar) startDate.clone();
                nextStartDate.add(Calendar.DAY_OF_YEAR, config.getDaysToSearchAheadLimit());
            }
            String nextStartDateEncrypted = config.encrypt(getJustDateFormat(getLoggedInInfo().getLocale(), nextStartDate));

            appointmentResults = new AppointmentResults(nextStartDateEncrypted, apptList.toArray(new AppointmentOptionTransfer[0]));
        } catch (Exception e) {
            appointmentResults = new AppointmentResults();
            appointmentResults.setBookingError(new BookingError("ERROR", "System Error"));
        }
        return appointmentResults;
    }
    //bookAppointment

    public AppointmentConfirmationTransfer bookAppointment(String encryptedAppointmentTimeSlot, String appointmentNotes) {
        requirePrivilege(APPOINTMENT_OBJECT, "w");
        String providerNo = this.getLoggedInInfo().getLoggedInProviderNo();
        try {
            return appointmentSearchManager.withBookingConfig(providerNo, config ->
                    confirmAppointment(providerNo, config, encryptedAppointmentTimeSlot, appointmentNotes));
        } catch (SecurityException denied) {
            throw denied;
        } catch (RuntimeException failure) {
            logger.warn("Unable to confirm appointment ({})", failure.getClass().getSimpleName());
            return new AppointmentConfirmationTransfer(new BookingError("ERROR", "Unable to create appointment"));
        }
    }

    private AppointmentConfirmationTransfer confirmAppointment(String providerNo, SearchConfig config,
                                                               String encryptedAppointmentTimeSlot, String appointmentNotes) {
        try {
            TimeSlot timeslot = config.decryptTimeSlot(encryptedAppointmentTimeSlot);
            requirePatientAccess(APPOINTMENT_OBJECT, "w", timeslot.getDemographicNo());
            Demographic demographic = demographicManager.getDemographic(getLoggedInInfo(), timeslot.getDemographicNo());
            String mrp = demographic.getProviderNo();
            // Search uses the selected provider's settings on this patient's care team.
            var selected = config.getProvider(mrp, timeslot.getProviderNo());
            if (selected == null || timeslot.getAppointmentType() == null || timeslot.getCode() == null) {
                return bookingConflict();
            }
            Character[] codes = selected.getAppointmentTypes().get(timeslot.getAppointmentType().toString());
            Set<Character> allowedCodes = codes == null ? Set.of() : Set.copyOf(Arrays.asList(codes));
            if (!allowedCodes.contains(timeslot.getCode())) return bookingConflict();
            AppointmentType apptType = config.getAppointmentType(timeslot.getAppointmentType());
            if (apptType == null) return bookingConflict();
            String reason = apptType.getName();

            String appointmentLocation = config.getAppointmentLocation();
            Integer duration = config.getAppointmentDuration(mrp, timeslot.getProviderNo(),
                    timeslot.getAppointmentType(), timeslot.getCode());
            if (duration == null || duration < 1 || duration > 24 * 60) {
                throw new IllegalArgumentException("Invalid appointment duration");
            }
            if (!duration.equals(timeslot.getDurationMinutes())) return bookingConflict();
            Calendar endTime = (Calendar) timeslot.getAvailableApptTime().clone();
            endTime.add(Calendar.MINUTE, duration);
            Appointment appointment = new Appointment();
            appointment.setReasonCode(apptType.getMappingOscarApptType());
            //appointmentTransfer.copyTo(appointment);
            appointment.setAppointmentDate(timeslot.getAvailableApptTime().getTime());
            // SOAP confirms the exclusive end, but CARLOS stores the last occupied minute.
            Calendar lastMinute = (Calendar) endTime.clone();
            lastMinute.add(Calendar.MINUTE, -1);
            appointment.setEndTime(lastMinute.getTime());
            appointment.setStartTime(timeslot.getAvailableApptTime().getTime());
            appointment.setDemographicNo(timeslot.getDemographicNo());
            appointment.setName(demographic.getFormattedName());
            appointment.setNotes(appointmentNotes);
            appointment.setReason(reason);
            appointment.setProviderNo(timeslot.getProviderNo());
            appointment.setType(reason);
            appointment.setStatus("t"); // dunno what that means but seems to be what everyone else uses
            appointment.setBookingSource(BookingSource.OSCAR);
            if (appointmentLocation != null) {
                AppointmentLocationResolver.setLocationText(appointment, appointmentLocation);
            }

            if (!scheduleManager.bookIfUnoccupied(getLoggedInInfo(), getLoggedInSecurity(), appointment,
                    timeslot.getCode(), allowedCodes, () -> FilterDefinition.allowsConfirmation(config, selected, timeslot))) {
                return bookingConflict();
            }

            return new AppointmentConfirmationTransfer(timeslot.getAvailableApptTime(), endTime, getLongExtDateTime(getLoggedInInfo().getLocale(), timeslot.getAvailableApptTime()), EDocUtil.getProviderName(timeslot.getProviderNo()), config.getTitle());
        } catch (SecurityException denied) {
            throw denied;
        } catch (Exception failure) {
            throw new IllegalStateException("Unable to confirm appointment", failure);
        }
    }


    private static AppointmentConfirmationTransfer bookingConflict() {
        return new AppointmentConfirmationTransfer(new BookingError("DOUBLE_BOOKED", "This time slot is no longer available."));
    }

    private static String getTimeDisplayHtmlEscaped(Locale locale, Calendar date) {
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("hh:mm a", locale);
        simpleDateFormat.setTimeZone(date.getTimeZone());
        return (simpleDateFormat.format(date.getTime()));
    }

    private static String getJustDateFormat(Locale locale, Calendar date) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        return sdf.format(date.getTime());
    }

    private static String getLongExtDateTime(Locale locale, Calendar date) {
        SimpleDateFormat extendDate = new SimpleDateFormat("EEEE, yyyy-MM-dd, hh:mm a", locale);
        extendDate.setTimeZone(date.getTimeZone());
        return extendDate.format(date.getTime());
    }


    //

}
