/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.phone.PhoneColumn;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.UUID;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.IsoDates;
import io.github.carlos_emr.carlos.appointment.search.FilterDefinition;
import io.github.carlos_emr.carlos.appointment.search.FilterRegistry;
import io.github.carlos_emr.carlos.appointment.search.Provider;
import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.commn.dao.AppointmentSearchDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentSearch;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager.AppointmentUpdateAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.web.PatientListApptBean;
import io.github.carlos_emr.carlos.web.PatientListApptItemBean;
import io.github.carlos_emr.carlos.webserv.rest.conversion.AppointmentConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.AppointmentStatusConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.AppointmentTypeConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.BillingDetailConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.LookupListItemConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.NewAppointmentConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ScheduleCodesConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.AppointmentExtResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.ProviderApptsCountResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.ProviderPeriodAppsResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.SchedulingResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentExtTo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentSearchTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentStatusTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.BillingDetailTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NewAppointmentTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProviderApptsCountTo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProviderPeriodAppsTo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ScheduleTemplateCodeTo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SearchConfigTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.w3c.dom.Document;

@Component("scheduleService")
@RequestMapping(value = "/schedule", consumes = MediaType.APPLICATION_JSON_VALUE)
public class ScheduleService extends AbstractServiceImpl {

    public static final String APPOINTMENT_WRITE_MODE_HEADER = "X-Carlos-Appointment-Write-Mode";

    private static final String MISSING_FILTER_DEFINITION_SENTINEL = "<missing filterDefinition>";
    private static final String MISSING_FILTER_KEY_SENTINEL = "<missing filterClassName>";
    private static final String MISSING_PROVIDER_SENTINEL = "<missing provider>";

    Logger logger = MiscUtils.getLogger();

    @Autowired
    private ScheduleManager scheduleManager;
    @Autowired
    private AppointmentManager appointmentManager;
    @Autowired
    private DemographicManager demographicManager;
    @Autowired
    private SecurityInfoManager securityInfoManager;
    @Autowired
    private AppointmentSearchDao appointmentSearchDao;
    @Autowired
    private BillingONCHeader1Dao billingONCHeader1Dao;
    @Autowired
    private ProviderPreferenceDao providerPreferenceDao;

    private void requireAppointmentRead(LoggedInInfo actor) {
        if (actor == null || !securityInfoManager.hasPrivilegeReadOnly(actor, "_appointment", "r", null)) {
            throw new RestForbiddenException("Appointment access denied");
        }
    }

    private boolean hasScheduleAdmin(LoggedInInfo actor, String right) {
        return actor != null && (securityInfoManager.hasPrivilege(actor, "_admin.schedule", right, null)
                || securityInfoManager.hasPrivilege(actor, "_admin", right, null));
    }

    private void requireScheduleAdminWrite(LoggedInInfo actor) {
        if (!hasScheduleAdmin(actor, SecurityInfoManager.WRITE)) {
            throw new RestForbiddenException("Schedule administration access denied");
        }
    }

    private boolean canReadAllSearchConfigs(LoggedInInfo actor) {
        if (hasScheduleAdmin(actor, SecurityInfoManager.READ)) {
            return true;
        }
        requireAppointmentRead(actor);
        return false;
    }

    private boolean ownsSearchConfig(LoggedInInfo actor, String providerNo) {
        String ownProviderNo = actor.getLoggedInProviderNo();
        return ownProviderNo != null && !ownProviderNo.isBlank() && ownProviderNo.equals(providerNo);
    }

    private void requireOwnSearchConfig(LoggedInInfo actor, String providerNo) {
        if (!ownsSearchConfig(actor, providerNo)) {
            throw new RestForbiddenException("Search configuration access denied");
        }
    }

    @GetMapping(value = "/day/{date}", produces = MediaType.APPLICATION_JSON_VALUE)
    public PatientListApptItemBean[] getAppointmentsForDay(@PathVariable("date") String date) {
        String providerNo = this.getCurrentProvider().getProviderNo();
        return getAppointmentsForDay(providerNo, date);
    }

    @GetMapping(value = "/{providerNo}/day/{date}", produces = MediaType.APPLICATION_JSON_VALUE)
    /**
     * Will substitute "me" to your logged in providers no, and "today" to doday's date.
     * eg /schedule/me/day/today
     *
     * @param providerNo
     * @param date
     * @return
     */
    public PatientListApptItemBean[] getAppointmentsForDay(@PathVariable("providerNo") String providerNo,
            @PathVariable("date") String date) {
        SimpleDateFormat timeFormatter = new SimpleDateFormat("hh:mm aa");
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        PatientListApptBean response = new PatientListApptBean();

        try {
            Date dateObj = null;
            if ("today".equals(date)) {
                dateObj = new Date();
            } else {
                dateObj = IsoDates.parseStrictDate(date);
            }

            if ("".equals(providerNo)) {
                providerNo = loggedInInfo.getLoggedInProviderNo();
            }

            if (!securityInfoManager.hasPrivilegeReadOnly(getLoggedInInfo(), "_appointment", "r", null)) throw new RestForbiddenException("Appointment access denied");
            List<Appointment> appts = scheduleManager.getDayAppointments(loggedInInfo, providerNo, dateObj);
            appts = io.github.carlos_emr.carlos.managers.AppointmentPatientAccess.readable(loggedInInfo, securityInfoManager, appts, Appointment::getDemographicNo);
            List<Integer> demographicIds = new ArrayList<>();
            for (Appointment appt : appts) {
                if (appt.getDemographicNo() != 0) {
                    demographicIds.add(appt.getDemographicNo());
                }
            }
            Map<Integer, String> patientNames = demographicManager.getDemographicFormattedNames(loggedInInfo, demographicIds);
            for (Appointment appt : appts) {
                PatientListApptItemBean item = new PatientListApptItemBean();
                item.setDemographicNo(appt.getDemographicNo());
                if (appt.getDemographicNo() == 0) {
                    item.setName(appt.getName());
                } else {
                    item.setName(patientNames.get(appt.getDemographicNo()));
                }
                item.setStartTime(timeFormatter.format(appt.getStartTime()));
                item.setReason(appt.getReason());
                item.setStatus(appt.getStatus());
                item.setAppointmentNo(appt.getId());
                item.setDate(appt.getStartTimeAsFullDate());
                item.setDuration(appt.getDuration());
                item.setType(appt.getType());
                item.setNotes(appt.getNotes());
                response.getPatients().add(item);
            }
        } catch (ParseException e) {
            throw new RestBadRequestException("Date must use yyyy-MM-dd");
        }
        return response.getPatients().toArray(new PatientListApptItemBean[response.getPatients().size()]);
    }

    /** Lists appointment statuses for callers with {@code _appointment} read. */
    @GetMapping(value = "/statuses", produces = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<AppointmentStatusTo1> getAppointmentStatuses() {
        requireAppointmentRead(getLoggedInInfo());
        AbstractSearchResponse<AppointmentStatusTo1> response = new AbstractSearchResponse<AppointmentStatusTo1>();

        List<AppointmentStatus> results = scheduleManager.getAppointmentStatuses(getLoggedInInfo());
        AppointmentStatusConverter converter = new AppointmentStatusConverter();

        response.setContent(converter.getAllAsTransferObjects(getLoggedInInfo(), results));
        response.setTotal(results.size());

        return response;
    }

    /**
     * Books a visit for a caller with {@code _appointment} write.
     *
     * @param appointmentTo the visit; without a duration, or with 0, it takes one slot of its provider's schedule
     * @return the stored visit
     * @throws RestBadRequestException without a payload, or for a negative duration
     */
    @PostMapping(value = "/add",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse addAppointment(@RequestBody(required = false) NewAppointmentTo1 appointmentTo) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_appointment", "w", null)) {
            throw new RestForbiddenException();
        }

        if (appointmentTo == null) throw new RestBadRequestException("Appointment payload is required");
        io.github.carlos_emr.carlos.managers.AppointmentPatientAccess.require(getLoggedInInfo(), securityInfoManager, appointmentTo.getDemographicNo(), "w");
        if (appointmentTo.getDuration() < 0) {
            throw new RestBadRequestException("Appointment duration must not be negative");
        }
        if (appointmentTo.getDuration() == 0) {
            // Left out, or 0: stored as it is, the visit would end before it starts, which the schedule
            // reads as running past midnight.
            String providerNo = appointmentTo.getProviderNo();
            appointmentTo.setDuration(ProviderPreference.slotMinutes(
                    providerNo == null ? null : providerPreferenceDao.find(providerNo)));
        }
        SchedulingResponse response = new SchedulingResponse();

        NewAppointmentConverter converter = new NewAppointmentConverter();

        //TODO: Need to add some more validation here

        Appointment appt = converter.getAsDomainObject(getLoggedInInfo(), appointmentTo);

        appointmentManager.addAppointment(getLoggedInInfo(), appt);

        AppointmentTo1 added = new AppointmentConverter().getAsTransferObject(getLoggedInInfo(), appt);
        // The appointment keeps bare times of day. The answer to this request gives the moments at
        // which the visit starts and ends, and the end can be on the next day.
        Date start = appt.getStartTimeAsFullDate();
        added.setStartTime(start);
        added.setEndTime(Date.from(start.toInstant().plus(Duration.ofMinutes(appointmentTo.getDuration() - 1L))));
        response.setAppointment(added);

        return response;
    }

    /** Gets one appointment for a caller with {@code _appointment} read. */
    @PostMapping(value = "/getAppointment",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse getAppointment(@RequestBody(required = false) AppointmentTo1 appointmentTo) {
        requireAppointmentRead(getLoggedInInfo());
        if (appointmentTo == null || appointmentTo.getId() == null) {
            throw new RestBadRequestException("Appointment id is required");
        }
        SchedulingResponse response = new SchedulingResponse();

        Appointment appt = appointmentManager.getAppointment(getLoggedInInfo(), appointmentTo.getId());
        if (appt == null) {
            throw new RestNotFoundException("Appointment not found");
        }
        AppointmentConverter converter = new AppointmentConverter(true, true);

        response.setAppointment(converter.getAsTransferObject(getLoggedInInfo(), appt));

        return response;
    }

    @PostMapping(value = "/deleteAppointment",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> deleteAppointment(@RequestBody(required = false) AppointmentTo1 appointmentTo) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_appointment", "d", null)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        if (appointmentTo == null || appointmentTo.getId() == null || appointmentTo.getId() <= 0) {
            throw new RestBadRequestException("Appointment id is required");
        }
        appointmentManager.deleteAppointment(getLoggedInInfo(), appointmentTo.getId());

        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/updateAppointment",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse updateAppointment(@RequestBody(required = false) AppointmentTo1 appointmentTo) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_appointment", "w", null)) {
            throw new RestForbiddenException();
        }

        if (appointmentTo == null || appointmentTo.getId() == null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body("Appointment id is required"));
        }

        SchedulingResponse response = new SchedulingResponse();
        AppointmentConverter converter = new AppointmentConverter();
        io.github.carlos_emr.carlos.managers.AppointmentPatientAccess.require(getLoggedInInfo(), securityInfoManager, appointmentTo.getDemographicNo(), "w");
        Appointment appt = updateVersionedAppointment(appointmentTo.getId(), appointmentTo,
                current -> converter.applyEditableProperties(appointmentTo, current));

        AppointmentTo1 updated = converter.getAsTransferObject(getLoggedInInfo(), appt);
        // The appointment keeps bare times of day; the caller gets back the values that it sent.
        updated.setStartTime(appointmentTo.getStartTime());
        updated.setEndTime(appointmentTo.getEndTime());
        response.setAppointment(updated);
        return response;
    }

    private Appointment updateVersionedAppointment(Integer id, AppointmentTo1 submitted, Consumer<Appointment> edit) {
        return updateVersionedAppointment(id, submitted, AppointmentUpdateAction.UPDATE, edit);
    }

    private Appointment updateVersionedAppointment(Integer id, AppointmentTo1 submitted,
            AppointmentUpdateAction auditAction, Consumer<Appointment> edit) {
        if (submitted == null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body("Appointment payload is required"));
        }
        try {
            // Validation and all mutations run under the shared manager's row lock.
            return auditAction == AppointmentUpdateAction.UPDATE
                    ? scheduleManager.updateAppointment(getLoggedInInfo(), id, appointmentWriteVersion(submitted), edit)
                    : scheduleManager.updateAppointment(getLoggedInInfo(), id, appointmentWriteVersion(submitted), auditAction, edit);
        } catch (AppointmentUpdateException e) {
            HttpStatus status = switch (e.getReason()) {
                case MISSING_VERSION -> HttpStatus.BAD_REQUEST;
                case NOT_FOUND -> HttpStatus.NOT_FOUND;
                case STALE_VERSION -> HttpStatus.CONFLICT;
            };
            throw new RestHttpException(ResponseEntity.status(status)
                    .body(Map.of("code", "APPOINTMENT_" + e.getReason().name(),
                            "message", e.getMessage())));
        }
    }

    @PostMapping(value = "/{demographicNo}/appointmentHistory",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse findExistAppointments(@PathVariable("demographicNo") Integer demographicNo) {
        LoggedInInfo actor = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(actor, "_appointment", "r", (String) null)) {
            throw new RestForbiddenException();
        }
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(
                actor, securityInfoManager, "_appointment", "r", demographicNo);
        SchedulingResponse response = new SchedulingResponse();
        List<AppointmentTo1> appts = getAppointmentHistoryWithoutDeleted(demographicNo);

        Map<Integer, BillingDetailTo1> apptIdBillingMap = getAppointmentIdToBillingDetailMap(demographicNo);

        for (AppointmentTo1 appt : appts) {
            if (apptIdBillingMap.containsKey(appt.getId())) {
                appt.setBillingDetail(apptIdBillingMap.get(appt.getId()));
            }
        }

        response.setAppointments(appts);
        return response;
    }

    private Map<Integer, BillingDetailTo1> getAppointmentIdToBillingDetailMap(Integer demographicNo) {
        // The billing detail comes from billing_on_cheader1, which only the Ontario schema creates
        // (migration/on). Elsewhere the read would fail on the missing table and take the whole
        // appointment history down with it, so history is returned without billing detail (#3642).
        if (!io.github.carlos_emr.CarlosProperties.getInstance().isOntarioBillingRegion()) {
            return Map.of();
        }
        LoggedInInfo actor = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilegeReadOnly(actor, "_billing", "r", (String) null)
                || !securityInfoManager.hasPrivilegeReadOnly(actor, "_billing", "r", demographicNo.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, demographicNo)) {
            return Map.of();
        }
        // findByDemoNoWithItems eagerly fetches each header's billingItems —
        // BillingDetailConverter copies the collection into the REST DTO,
        // which would otherwise trip a LazyInitializationException now that
        // BillingONCHeader1.billingItems is FetchType.LAZY.
        List<BillingONCHeader1> billingHeaders = billingONCHeader1Dao.findByDemoNoWithItems(demographicNo, 0, OscarAppointmentDao.MAX_LIST_RETURN_SIZE);
        if (billingHeaders.size() == OscarAppointmentDao.MAX_LIST_RETURN_SIZE) {
            String safeDemographicNo = LogSafe.sanitizeObject(demographicNo);
            logger.warn("Billing history over MAX_LIST_RETURN_SIZE for demographic {}", safeDemographicNo);
        }

        BillingDetailConverter converter = new BillingDetailConverter();
        List<BillingDetailTo1> billingDetails = converter.getAllAsTransferObjects(getLoggedInInfo(), billingHeaders);

        Map<Integer, BillingDetailTo1> apptIdBillingMap = new HashMap<Integer, BillingDetailTo1>();
        for (BillingDetailTo1 billingDetail : billingDetails) {
            apptIdBillingMap.put(billingDetail.getAppointmentNo(), billingDetail);
        }
        return apptIdBillingMap;
    }

    private List<AppointmentTo1> getAppointmentHistoryWithoutDeleted(Integer demographicNo) {
        SchedulingResponse response = new SchedulingResponse();
        List<Appointment> appts = appointmentManager.getAppointmentHistoryWithoutDeleted(getLoggedInInfo(), demographicNo, 0, OscarAppointmentDao.MAX_LIST_RETURN_SIZE);
        if (appts.size() == OscarAppointmentDao.MAX_LIST_RETURN_SIZE) {
            String safeDemographicNo = LogSafe.sanitizeObject(demographicNo);
            logger.warn("appointment history over MAX_LIST_RETURN_SIZE for demographic {}", safeDemographicNo);
        }
        AppointmentConverter converter = new AppointmentConverter();
        return converter.getAllAsTransferObjects(getLoggedInInfo(), appts);
    }

    @PostMapping(value = "/appointment/{id}/updateStatus",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse updateAppointmentStatus(@PathVariable("id") Integer id,
            @RequestBody(required = false) AppointmentTo1 appt) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_appointment", "w", null)) {
            throw new RestForbiddenException();
        }

        Appointment appointment = updateVersionedAppointment(id, appt, AppointmentUpdateAction.STATUS,
                current -> current.setStatus(appt.getStatus()));
        SchedulingResponse response = new SchedulingResponse();
        response.setAppointment(new AppointmentConverter().getAsTransferObject(getLoggedInInfo(), appointment));
        return response;
    }

    @PostMapping(value = "/appointment/{id}/updateType",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse updateAppointmentType(@PathVariable("id") Integer id,
            @RequestBody(required = false) AppointmentTo1 appt) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_appointment", "w", null)) {
            throw new RestForbiddenException();
        }

        Appointment appointment = updateVersionedAppointment(id, appt, AppointmentUpdateAction.TYPE,
                current -> current.setType(appt.getType()));
        SchedulingResponse response = new SchedulingResponse();
        response.setAppointment(new AppointmentConverter().getAsTransferObject(getLoggedInInfo(), appointment));
        return response;
    }

    @PostMapping(value = "/appointment/{id}/updateUrgency",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse updateAppointmentUrgency(@PathVariable("id") Integer id,
            @RequestBody(required = false) AppointmentTo1 appt) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_appointment", "w", null)) {
            throw new RestForbiddenException();
        }

        Appointment appointment = updateVersionedAppointment(id, appt, AppointmentUpdateAction.URGENCY,
                current -> current.setUrgency(appt.getUrgency()));
        SchedulingResponse response = new SchedulingResponse();
        response.setAppointment(new AppointmentConverter().getAsTransferObject(getLoggedInInfo(), appointment));
        return response;
    }

    /** Lists monthly appointments visible to a caller with {@code _appointment} read. */
    @GetMapping(value = "/fetchMonthly/{providerNo}/{year}/{month}", produces = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse fetchMonthlyData(@PathVariable("year") Integer year,
            @PathVariable("month") Integer month, @PathVariable("providerNo") String providerNo) {
        LoggedInInfo actor = getLoggedInInfo();
        requireAppointmentRead(actor);
        List<Appointment> appointments = appointmentManager.findMonthlyAppointments(actor, providerNo, year, month);
        List<Appointment> visibleAppointments = AppointmentPatientAccess.readable(
                actor, securityInfoManager, appointments, Appointment::getDemographicNo);

        SchedulingResponse response = new SchedulingResponse();
        AppointmentConverter converter = new AppointmentConverter();
        response.setAppointments(converter.getAllAsTransferObjects(actor, visibleAppointments));

        return response;
    }

    /** Read-only free/busy snapshot for a single clinic-local day. The historical path spelling is intentional. */
    @GetMapping(value = "/{appDate}/{providerId}/{startTime}/{endTime}/checkProvAvali",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Boolean>> checkProviderAvailability(
            @PathVariable("appDate") String date,
            @PathVariable("providerId") String provider,
            @PathVariable("startTime") String start,
            @PathVariable("endTime") String end) {
        requireAppointmentRead(getLoggedInInfo());
        if (provider == null || !provider.matches("[A-Za-z0-9_-]{1,6}")
                || date == null || !date.matches("[1-9][0-9]{3}-[0-9]{2}-[0-9]{2}")
                || start == null || end == null || start.length() != 5 || end.length() != 5) {
            throw new RestBadRequestException("Expected a provider, yyyy-MM-dd date and HH:mm times");
        }
        LocalDate day;
        LocalTime from;
        LocalTime until;
        try {
            day = LocalDate.parse(date);
            from = LocalTime.parse(start);
            until = LocalTime.parse(end);
        } catch (DateTimeException invalid) {
            throw new RestBadRequestException("Invalid appointment date or time");
        }
        if (!from.isBefore(until)) throw new RestBadRequestException("End must be after start");
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(Map.of("available", scheduleManager.isProviderAvailable(provider, day, from, until)));
    }

	/*
	 * These are some method from the ERO branch which I didn't get to.
	 * 
	@GET
	@Path("/{startDate}/{endDate}/{providerId}/fetchFlipView")
	@Produces("application/json")
	public Response fetchFlipView(@PathParam("startDate") String startDate, @PathParam("endDate") String endDate, @PathParam("providerId") String providerId) {
		return Response.status(Status.OK).build();
	}

	@GET
	@Path("/blockreason/get")
	@Produces("application/json")
	public Response getBlockTimeReason() {
		return Response.status(Status.OK).build();
	}

	@GET
	@Path("/scheduleTempCode/get")
	@Produces("application/json")
	public Response fetchScheduleTempCode() {
		return Response.status(Status.OK).build();
	}
*/

    /** Lists appointment types for callers with {@code _appointment} read. */
    @GetMapping(value = "/types", produces = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse getAppointmentTypes() {
        requireAppointmentRead(getLoggedInInfo());
        SchedulingResponse response = new SchedulingResponse();

        List<AppointmentType> types = scheduleManager.getAppointmentTypes();

        AppointmentTypeConverter converter = new AppointmentTypeConverter();

        response.setTypes(converter.getAllAsTransferObjects(getLoggedInInfo(), types));

        return response;
    }

    /** Lists schedule template codes for callers with {@code _appointment} read. */
    @GetMapping(value = "/codes", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ScheduleTemplateCodeTo> getScheduleTemplateCodes() {
        requireAppointmentRead(getLoggedInInfo());
        List<ScheduleTemplateCode> codes = scheduleManager.getScheduleTemplateCodes();

        ScheduleCodesConverter converter = new ScheduleCodesConverter();

        return converter.getAllAsTransferObjects(getLoggedInInfo(), codes);


    }


    /** Lists appointment reasons for callers with {@code _appointment} read. */
    @GetMapping(value = "/reasons", produces = MediaType.APPLICATION_JSON_VALUE)
    public SchedulingResponse getAppointmentReasons() {
        requireAppointmentRead(getLoggedInInfo());
        SchedulingResponse response = new SchedulingResponse();

        List<LookupListItem> items = appointmentManager.getReasons();

        LookupListItemConverter converter = new LookupListItemConverter();

        response.setReasons(converter.getAllAsTransferObjects(getLoggedInInfo(), items));

        return response;
    }

    @GetMapping(value = "/fetchDays/{sDate}/{eDate}/{providers}", produces = MediaType.APPLICATION_JSON_VALUE)
    public AppointmentExtResponse listAppointmentsByPeriodProvider(@PathVariable("sDate") String sDateStr,
                                                                   @PathVariable("eDate") String eDateStr,
                                                                   @PathVariable("providers") String providers) {
        if (sDateStr == null || sDateStr.isEmpty()
                || eDateStr == null || eDateStr.isEmpty()
                || providers == null || providers.isBlank())
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Required path parameter is missing"));

        try {
            Date sDate = null;
            Date eDate = null;
            try {
                sDate = IsoDates.parseStrictDate(sDateStr);
                eDate = IsoDates.parseStrictDate(eDateStr);
            } catch (Exception e) {
                throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Path parameter has the wrong format"));
            }

            if (!securityInfoManager.hasPrivilegeReadOnly(getLoggedInInfo(), "_appointment", "r", null)) throw new RestForbiddenException("Appointment access denied");
            LoggedInInfo actor = getLoggedInInfo();
            if (!securityInfoManager.hasPrivilegeReadOnly(actor, "_demographic", "r", null)) {
                throw new RestForbiddenException("Patient contact access denied");
            }
            List<Object[]> items = scheduleManager.listAppointmentsByPeriodProvider(actor, sDate, eDate, providers);

            items = io.github.carlos_emr.carlos.managers.AppointmentPatientAccess.readable(getLoggedInInfo(), securityInfoManager, items, row -> {
                if (row.length <= 4 || !(row[4] instanceof Integer)) throw new IllegalStateException("Appointment row has no patient identity");
                return (Integer) row[4];
            });
            AppointmentExtResponse response = new AppointmentExtResponse();
            if (items != null && items.size() > 0) {
                if (response.getContent() == null) response.setContent(new ArrayList<AppointmentExtTo>());
                for (Object[] obj : items) {
                    Integer patient = (Integer) obj[4];
                    if (patient > 0 && !securityInfoManager.hasPrivilegeReadOnly(
                            actor, "_demographic", "r", patient.toString())) continue;
                    Integer appointmentNo = (Integer) obj[0];
                    String providerNo = (String) obj[1];
                    // This native query returns appointment_date (SQL DATE) and start_time
                    // (SQL TIME) as java.time.LocalDate / LocalTime under the current JDBC
                    // driver, and status (CHAR) as a String — convert rather than blind-cast.
                    Date appointmentDate = toDate(obj[2]);
                    Date startTime = toDate(obj[3]);
                    Integer demographicNo = (Integer) obj[4];
                    String notes = (String) obj[5];
                    String location = (String) obj[6];
                    String resources = (String) obj[7];
                    Character status = toCharacter(obj[8]);
                    String lastName = (String) obj[9];
                    String firstName = (String) obj[10];
                    String phone = PhoneColumn.shown((String) obj[11]);
                    String phone2 = PhoneColumn.shown((String) obj[12]);
                    String email = (String) obj[13];
                    String demoCell = PhoneColumn.shown((String) obj[14]);
                    String reminderPreference = (String) obj[15];
                    String hPhoneExt = (String) obj[16];
                    String wPhoneExt = (String) obj[17];

                    AppointmentExtTo to = new AppointmentExtTo(appointmentNo, providerNo, appointmentDate, startTime,
                            demographicNo, notes, location, resources, status,
                            lastName, firstName, phone, phone2, email,
                            demoCell, reminderPreference, hPhoneExt, wPhoneExt);

                    response.getContent().add(to);
                }
            }

            return response;
        } catch (RestHttpException e) {
            throw e;
        } catch (Exception e) {
            logger.error("ScheduleService.listAppointmentsByPeriodProvider failed trace={}", io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(e));
            throw new RestHttpException(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Internal server error"));
        }

    }

    /**
     * Explicit echo compatibility never silently opts a guarded caller out of conflict detection.
     *
     * <p>The header is read from the request being served, not from an injected {@code @Context}
     * field: on the deployed, proxied resource such a field is never populated, and every request
     * then looked as if it carried no header (see {@link AbstractServiceImpl#getRequestHeader}).</p>
     */
    private String appointmentWriteVersion(AppointmentTo1 submitted) {
        List<String> modes = getRequestHeader(APPOINTMENT_WRITE_MODE_HEADER);
        String version = submitted.getEditVersion();
        if (modes == null) return version; // Preserve the existing token-aware/no-token behavior.
        if (modes.size() != 1) throw new RestBadRequestException("Invalid appointment write mode");
        String mode = modes.getFirst();
        if ("legacy-echo".equals(mode)) return null;
        if (!"guarded".equals(mode)) throw new RestBadRequestException("Invalid appointment write mode");
        if (version == null || version.isBlank()) {
            throw new RestBadRequestException("Appointment editVersion is required for guarded writes");
        }
        return version;
    }

    /**
     * Coerce a JDBC column value to {@link java.util.Date}. The native appointment query can
     * hand back {@code java.util.Date} (and subclasses), or — under the current driver —
     * {@code java.time.LocalDate} / {@code LocalTime} / {@code LocalDateTime} for SQL
     * DATE/TIME/TIMESTAMP columns. A plain {@code (Date) cast} throws ClassCastException on
     * the java.time types, which previously surfaced as a 500 from {@code fetchDays}.
     */
    private static Date toDate(Object value) {
        if (value == null || value instanceof Date) {
            return (Date) value;
        }
        if (value instanceof java.time.LocalDate localDate) {
            return java.sql.Date.valueOf(localDate);
        }
        if (value instanceof java.time.LocalTime localTime) {
            // Keep the epoch date (1970-01-01) so the smart date serializer emits "HH:mm:ss".
            return java.sql.Time.valueOf(localTime);
        }
        if (value instanceof java.time.LocalDateTime localDateTime) {
            return java.sql.Timestamp.valueOf(localDateTime);
        }
        throw new IllegalArgumentException("Unsupported date type: " + value.getClass().getName());
    }

    /**
     * Coerce a JDBC status column value to {@link Character}. CHAR columns are commonly returned
     * as {@code String} by the driver, so a {@code (Character) cast} would throw; treat
     * empty/blank as {@code null}.
     *
     * <p>The {@code appointment.status} column is {@code char(2)} (a primary status code plus an
     * optional sub-flag), but {@link AppointmentExtTo} carries status as a single
     * {@code Character}. The leading character is the primary status code, so taking the first
     * character is intentional: it preserves the value this list/calendar DTO is shaped to hold
     * and keeps {@code fetchDays} working for two-character statuses rather than rejecting them.</p>
     */
    private static Character toCharacter(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Character character) {
            return character;
        }
        if (value instanceof String s) {
            String trimmed = s.trim();
            return trimmed.isEmpty() ? null : trimmed.charAt(0);
        }
        throw new IllegalArgumentException("Unsupported status type: " + value.getClass().getName());
    }


    /**
     * Lists appointment counts for all providers within a date range with {@code _appointment} read.
     *
     * @param sDateStr start date in format "yyyy-MM-dd"
     * @param eDateStr end date in format "yyyy-MM-dd"
     * @return ProviderApptsCountResponse containing appointment counts
     * @throws RestHttpException with HTTP 400 for missing or malformed dates,
     *         or an HTTP error response if the appointment count lookup fails
     */
    @GetMapping(value = "/fetchProvidersApptsCount/{sDate}/{eDate}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ProviderApptsCountResponse listProviderAppointmentCounts(@PathVariable("sDate") String sDateStr,
                                                                    @PathVariable("eDate") String eDateStr) {
        requireAppointmentRead(getLoggedInInfo());
        if (sDateStr == null || eDateStr == null)
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Required path parameter is miossing"));

        try {
            List<Object[]> items = scheduleManager.listProviderAppointmentCounts(getLoggedInInfo(), sDateStr, eDateStr);

            ProviderApptsCountResponse response = new ProviderApptsCountResponse();
            if (items != null && items.size() > 0) {
                if (response.getContent() == null) response.setContent(new ArrayList<ProviderApptsCountTo>());
                for (Object[] obj : items) {
                    String providerNo = (String) obj[0];
                    String firstName = (String) obj[1];
                    String lastName = (String) obj[2];
                    Long appointmentsCount = ((Number) obj[3]).longValue();

                    ProviderApptsCountTo to = new ProviderApptsCountTo(providerNo, lastName + ", " + firstName, appointmentsCount);

                    if (appointmentsCount > 0) {
                        if (response.getContent() == null) response.setContent(new ArrayList<ProviderApptsCountTo>());
                        response.getContent().add(to);
                    }
                }
            }

            return response;
        } catch (RestHttpException e) {
            throw e;
        } catch (Exception e) {
            logger.error("ScheduleService.listProviderAppointmentCounts error", e);
            throw new RestHttpException(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Internal server error"));
        }
    }

    @GetMapping(value = "/fetchProviderAppts/{providerNo}/{sDate}/{eDate}", produces = MediaType.APPLICATION_JSON_VALUE)
    /**
     * @param providerNo
     * @param sDate has format "yyyy-MM-dd"
     * @param eDate has format "yyyy-MM-dd"
     * @return
     */
    public ProviderPeriodAppsResponse listProviderApptsForPeriod(@PathVariable("providerNo") String providerNo,
                                                                 @PathVariable("sDate") String sDateStr,
                                                                 @PathVariable("eDate") String eDateStr) {
        if (providerNo == null || providerNo.length() == 0 || sDateStr == null || eDateStr == null)
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Required path parameter is miossing"));

        try {
            Date sDate = null;
            Date eDate = null;
            try {
                sDate = IsoDates.parseStrictDate(sDateStr);
                eDate = IsoDates.parseStrictDate(eDateStr);
            } catch (Exception e) {
                throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Path parameter has the wrong format"));
            }

            if (!securityInfoManager.hasPrivilegeReadOnly(getLoggedInInfo(), "_appointment", "r", null)) throw new RestForbiddenException("Appointment access denied");
            List<Appointment> appts = scheduleManager.getAppointmentsForDateRangeAndProvider(getLoggedInInfo(), sDate, eDate, providerNo);

            appts = io.github.carlos_emr.carlos.managers.AppointmentPatientAccess.readable(getLoggedInInfo(), securityInfoManager, appts, Appointment::getDemographicNo);
            ProviderPeriodAppsResponse response = new ProviderPeriodAppsResponse();
            if (appts != null && appts.size() > 0) {
                response.setContent(new ArrayList<ProviderPeriodAppsTo>());
                for (Appointment appt : appts) {
                    ProviderPeriodAppsTo to = new ProviderPeriodAppsTo(appt);
                    response.getContent().add(to);
                }
            }
            return response;
        } catch (RestHttpException e) {
            throw e;
        } catch (Exception e) {
            logger.error("ScheduleService.listProviderApptsForPeriod failed trace={}", io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(e));
            throw new RestHttpException(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Internal server error"));
        }
    }


    /** Replaces a configuration with {@code _admin.schedule} or {@code _admin} write. */
    @PostMapping(value = "/searchConfig/{id}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> saveSearchConfig(@PathVariable("id") Integer id,
                                              @RequestBody(required = false) SearchConfigTo1 searchConfigTo) {
        requireScheduleAdminWrite(getLoggedInInfo());

        if (id == null || id.intValue() == 0) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body("Invalid search configuration id");
        }


        AppointmentSearchTo1 forNewId = new AppointmentSearchTo1();
        try {
            SearchConfig oldConfig = null;
            AppointmentSearch currentAppointmentSearch = null;
            AppointmentSearch appointmentSearch = new AppointmentSearch(); // new object to be returned

            currentAppointmentSearch = appointmentSearchDao.find(id);
            if (currentAppointmentSearch == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Search configuration not found");
            }
            if (currentAppointmentSearch.getFileContents() == null) {
                oldConfig = new SearchConfig();
            } else {
                Document doc = XmlUtils.toDocument(currentAppointmentSearch.getFileContents());
                oldConfig = SearchConfig.fromDocument(doc);
            }

            SearchConfig searchConfig = SearchConfig.fromTransfer(searchConfigTo, oldConfig);

            // Fail fast at the REST boundary on unknown filter references, rather than
            // later with an opaque ClassNotFoundException during findAppointment. Do not
            // echo the user-supplied value in the response body; the sanitized key is
            // logged for operator diagnosis.
            String unknownFilter = findUnknownFilter(searchConfig);
            if (unknownFilter != null) {
                logger.warn("Rejecting saveSearchConfig with unknown filter key: {}",
                        LogSafe.sanitize(unknownFilter));
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body("Unknown appointment filter");
            }

            Document d = SearchConfig.toDocument(searchConfig);


            appointmentSearch.setFileContents(XmlUtils.toBytes(d, false));
            appointmentSearch.setProviderNo(currentAppointmentSearch.getProviderNo());
            appointmentSearch.setSearchName(currentAppointmentSearch.getSearchName());
            appointmentSearch.setSearchType(currentAppointmentSearch.getSearchType());
            appointmentSearch.setUuid(currentAppointmentSearch.getUuid());
            appointmentSearch.setActive(true);


            appointmentSearchDao.persist(appointmentSearch);
            Integer newSearchConfigId = appointmentSearch.getId();
            forNewId.setId(newSearchConfigId);
            forNewId.setActive(appointmentSearch.isActive());
            forNewId.setCreateDate(appointmentSearch.getCreateDate());
            forNewId.setProviderNo(appointmentSearch.getProviderNo());
            forNewId.setSearchName(appointmentSearch.getSearchName());
            forNewId.setSearchType(appointmentSearch.getSearchType());

            currentAppointmentSearch.setActive(false);
            appointmentSearchDao.merge(currentAppointmentSearch);

            if (logger.isInfoEnabled()) {
                logger.info("searchConfig\n{}", XmlUtils.toString(d, true));
            }
        } catch (Exception e) {
            logger.error("save Search Config Error ", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to save search configuration");
        }

        return ResponseEntity.ok(forNewId);
    }

    /**
     * Walk the top-level and per-provider filter lists on {@code searchConfig} and return
     * the first {@code filterClassName} that is not accepted by {@link FilterRegistry},
     * or {@code null} if every filter reference is known.
     */
    private String findUnknownFilter(SearchConfig searchConfig) {
        if (searchConfig == null) {
            return null;
        }
        String unknownFilter = findUnknownFilter(searchConfig.getFilters());
        if (unknownFilter != null) {
            return unknownFilter;
        }
        Map<String, Provider> providers = searchConfig.getProviders();
        if (providers != null) {
            for (Provider provider : providers.values()) {
                if (provider == null) {
                    return MISSING_PROVIDER_SENTINEL;
                }
                unknownFilter = findUnknownFilter(provider.getFilter());
                if (unknownFilter != null) {
                    return unknownFilter;
                }
            }
        }
        return null;
    }

    String findUnknownFilter(List<FilterDefinition> filters) {
        if (filters == null) {
            return null;
        }
        for (FilterDefinition fd : filters) {
            if (fd == null) {
                return MISSING_FILTER_DEFINITION_SENTINEL;
            }
            if (fd.getFilterClassName() == null) {
                return MISSING_FILTER_KEY_SENTINEL;
            }
            if (!FilterRegistry.isKnown(fd.getFilterClassName())) {
                return fd.getFilterClassName();
            }
        }
        return null;
    }

    /** Requires schedule admin read, or {@code _appointment} read for the caller's own configuration. */
    @GetMapping(value = "/searchConfig/{id}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public SearchConfigTo1 getSearchConfig(@PathVariable("id") Integer id) {
        LoggedInInfo actor = getLoggedInInfo();
        boolean readAll = canReadAllSearchConfigs(actor);
        AppointmentSearch appointmentSearch = appointmentSearchDao.find(id);
        if (!readAll) {
            requireOwnSearchConfig(actor, appointmentSearch == null ? null : appointmentSearch.getProviderNo());
        }
        if (appointmentSearch == null) {
            return null;
        }

        try {
            Document doc = XmlUtils.toDocument(appointmentSearch.getFileContents());
            SearchConfig searchConfig = SearchConfig.fromDocument(doc);
            return SearchConfigTo1.fromClinic(searchConfig);
        } catch (Exception e) {
            logger.error("get Search Config Error ", e);
            return null;
        }
    }

    /** Requires schedule admin read, or {@code _appointment} read for the caller's own provider number. */
    @GetMapping(value = "/searchConfig/byProvider/{id}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public SearchConfigTo1 getSearchConfigByProvider(@PathVariable("id") String id) {
        LoggedInInfo actor = getLoggedInInfo();
        boolean readAll = canReadAllSearchConfigs(actor);
        if (!readAll) {
            requireOwnSearchConfig(actor, id);
        }
        AppointmentSearch appointmentSearch = appointmentSearchDao.findForProvider(id);
        if (appointmentSearch == null) {
            return null;
        }
        if (!readAll) {
            // A database collation can match provider numbers differently from Java.
            requireOwnSearchConfig(actor, appointmentSearch.getProviderNo());
        }

        SearchConfigTo1 response;
        try {
            Document doc = XmlUtils.toDocument(appointmentSearch.getFileContents());
            SearchConfig searchConfig = SearchConfig.fromDocument(doc);
            response = SearchConfigTo1.fromClinic(searchConfig);
        } catch (Exception e) {
            logger.error("get Search Config Error ", e);
            if (appointmentSearch.getId() == null) {
                return null;
            }
            response = new SearchConfigTo1();
        }
        response.setId(appointmentSearch.getId());
        return response;
    }

    /** Lists all configurations with schedule admin read, or the caller's own with {@code _appointment} read. */
    @GetMapping(value = "/searchConfig/list",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public List<AppointmentSearchTo1> getSearchConfig() {
        LoggedInInfo actor = getLoggedInInfo();
        boolean readAll = canReadAllSearchConfigs(actor);
        List<AppointmentSearchTo1> response = new ArrayList<>();

        for (AppointmentSearch search : appointmentSearchDao.findAll()) {
            if (!readAll && !ownsSearchConfig(actor, search.getProviderNo())) {
                continue;
            }
            AppointmentSearchTo1 appSearch = new AppointmentSearchTo1();
            appSearch.setActive(search.isActive());
            appSearch.setCreateDate(search.getCreateDate());
            appSearch.setId(search.getId());
            appSearch.setProviderNo(search.getProviderNo());
            appSearch.setSearchName(search.getSearchName());
            appSearch.setSearchType(search.getSearchType());
            appSearch.setUpdateDate(search.getUpdateDate());
            response.add(appSearch);
        }

        return response;
    }

    /** Adds a configuration with {@code _admin.schedule} or {@code _admin} write. */
    @PostMapping(value = "/searchConfig/add",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public AppointmentSearchTo1 addSearchConfig(@RequestBody(required = false) AppointmentSearchTo1 appointmentSearchTo) {
        requireScheduleAdminWrite(getLoggedInInfo());
        if (appointmentSearchTo == null) {
            throw new RestBadRequestException("Search configuration payload is required");
        }

        AppointmentSearch appointmentSearch = new AppointmentSearch();
        appointmentSearch.setProviderNo(appointmentSearchTo.getProviderNo());
        appointmentSearch.setSearchName(appointmentSearchTo.getSearchName());
        appointmentSearch.setUuid(UUID.randomUUID().toString());
        if (AppointmentSearch.ONLINE.equals(appointmentSearchTo.getSearchType())) {
            appointmentSearch.setSearchType(AppointmentSearch.ONLINE);
        } else {
            appointmentSearch.setSearchType(AppointmentSearch.ONLINE);
        }

        appointmentSearchDao.persist(appointmentSearch);

        appointmentSearchTo.setId(appointmentSearch.getId());


        return appointmentSearchTo;
    }


    /** Enables a configuration with {@code _admin.schedule} or {@code _admin} write. */
    @PostMapping(value = "/searchConfig/enable/{id}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public AppointmentSearchTo1 enableSearchConfig(@PathVariable("id") Integer id) {
        requireScheduleAdminWrite(getLoggedInInfo());

        AppointmentSearch appointmentSearch = findSearchConfigToToggle(id);
        // Disable the other active revisions, including on retries of an enable request.
        List<AppointmentSearch> uuidList = appointmentSearchDao.findByUUID(appointmentSearch.getUuid(), true);
        for (AppointmentSearch asearch : uuidList) {
            if (!id.equals(asearch.getId())) {
                asearch.setActive(false);
                appointmentSearchDao.merge(asearch);
            }
        }

        appointmentSearch.setActive(true);
        appointmentSearchDao.merge(appointmentSearch);

        AppointmentSearchTo1 appointmentSearchTo = new AppointmentSearchTo1();
        appointmentSearchTo.setActive(appointmentSearch.isActive());
        appointmentSearchTo.setProviderNo(appointmentSearch.getProviderNo());
        appointmentSearchTo.setSearchName(appointmentSearch.getSearchName());
        appointmentSearchTo.setSearchType(appointmentSearch.getSearchType());
        appointmentSearchTo.setCreateDate(appointmentSearch.getCreateDate());
        appointmentSearchTo.setUpdateDate(appointmentSearch.getUpdateDate());
        appointmentSearchTo.setId(appointmentSearch.getId());

        return appointmentSearchTo;
    }

    /** Disables a configuration with {@code _admin.schedule} or {@code _admin} write. */
    @PostMapping(value = "/searchConfig/disable/{id}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public AppointmentSearchTo1 disableSearchConfig(@PathVariable("id") Integer id) {
        requireScheduleAdminWrite(getLoggedInInfo());

        AppointmentSearch appointmentSearch = findSearchConfigToToggle(id);
        appointmentSearch.setActive(false);
        appointmentSearchDao.merge(appointmentSearch);


        AppointmentSearchTo1 appointmentSearchTo1 = new AppointmentSearchTo1();
        appointmentSearchTo1.setId(appointmentSearch.getId());
        appointmentSearchTo1.setSearchName(appointmentSearch.getSearchName());

        return appointmentSearchTo1;
    }

    private AppointmentSearch findSearchConfigToToggle(Integer id) {
        AppointmentSearch appointmentSearch = appointmentSearchDao.find(id);
        if (appointmentSearch == null) {
            throw new RestNotFoundException("Search configuration not found");
        }
        return appointmentSearch;
    }

}
