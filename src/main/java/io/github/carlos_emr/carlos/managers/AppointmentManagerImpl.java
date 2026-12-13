/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.

 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.VisitRow;
import java.text.Format;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.LookupListDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.appointment.dto.AppointmentListItemDTO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.log.LogAction;

@Service
public class AppointmentManagerImpl implements AppointmentManager {

    protected Logger logger = MiscUtils.getLogger();

    @Autowired
    private OscarAppointmentDao appointmentDao;
    @Autowired
    private AppointmentStatusDao appointmentStatusDao;
    @Autowired
    private LookupListDao lookupListDao;
    @Autowired
    private SecurityInfoManager securityInfoManager;
    @Autowired
    private AppointmentArchiveDao appointmentArchiveDao;


    public List<Appointment> getAppointmentHistoryWithoutDeleted(LoggedInInfo loggedInInfo, Integer demographicNo, Integer offset, Integer limit) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new RuntimeException("Access Denied");
        }

        List<Appointment> result = new ArrayList<Appointment>();
        StringBuilder ids = new StringBuilder();

        List<Appointment> nonDeleted = appointmentDao.getAppointmentHistory(demographicNo, offset, limit);
        for (Appointment tmp : nonDeleted) {
            ids.append(tmp.getId() + ",");
        }
        result.addAll(nonDeleted);

        //--- log action ---
        if (result.size() > 0) {

            LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getAppointmentHistoryWithDeleted", "ids returned=" + ids);
        }
        return result;
    }

    public List<Object> getAppointmentHistoryWithDeleted(LoggedInInfo loggedInInfo, Integer demographicNo, Integer offset, Integer limit) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new RuntimeException("Access Denied");
        }

        List<Object> result = new ArrayList<Object>();
        StringBuilder ids = new StringBuilder();

        List<Appointment> nonDeleted = appointmentDao.getAppointmentHistory(demographicNo, offset, limit);
        for (Appointment tmp : nonDeleted) {
            ids.append(tmp.getId() + ",");
        }
        result.addAll(nonDeleted);

        List<AppointmentArchive> deleted = appointmentDao.getDeletedAppointmentHistory(demographicNo, offset, limit);

        for (AppointmentArchive aa : deleted) {
            if (!hasAppointmentNo(result, aa.getAppointmentNo()) && !aaIsAlreadyInList(result, aa)) {
                result.add(aa);
                ids.append(aa.getId() + ",");
            }
        }

        //--- log action ---
        if (result.size() > 0) {

            LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getAppointmentHistoryWithDeleted", "ids returned=" + ids);
        }
        return result;
    }

    private boolean hasAppointmentNo(List<Object> appts, Integer appointmentNo) {
        for (Object o : appts) {
            if (o instanceof Appointment) {
                Appointment appt = (Appointment) o;
                if (appt.getId().equals(appointmentNo)) return true;
            }
        }
        return false;
    }

    private boolean aaIsAlreadyInList(List<Object> appts, AppointmentArchive aa) {
        for (Object o : appts) {
            if (o instanceof AppointmentArchive) {
                AppointmentArchive appt = (AppointmentArchive) o;
                if (appt.getAppointmentNo().equals(aa.getAppointmentNo())) return true;
            }
        }
        return false;
    }

    /**
     * Adds an appointment to the system.
     *
     * @param loggedInInfo logged in provider information
     * @param appointment appointment data to add
     */
    @org.springframework.transaction.annotation.Transactional
    public void addAppointment(LoggedInInfo loggedInInfo, Appointment appointment) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)) {
            throw new RuntimeException("Access Denied");
        }

        AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, appointment.getDemographicNo(), "w");
        appointmentDao.persist(appointment);

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.saveAppointment", "id=" + appointment.getId());
    }

    public void updateAppointment(LoggedInInfo loggedInInfo, Appointment appointment) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)) {
            throw new RuntimeException("Access Denied");
        }

        Appointment existing = appointmentDao.find(appointment.getId());
        if (existing != null) {
            appointmentArchiveDao.archiveAppointment(existing);
        }
        appointmentDao.merge(appointment);

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.updateAppointment", "id=" + appointment.getId());

    }

    @org.springframework.transaction.annotation.Transactional
    public void deleteAppointment(LoggedInInfo loggedInInfo, int apptNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "d", null)) {
            throw new RuntimeException("Access Denied");
        }
        Appointment existing = appointmentDao.findForUpdate(apptNo);
        if (existing != null) {
            AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, existing.getDemographicNo(), "d");
            appointmentArchiveDao.archiveAppointment(existing);
        }

        appointmentDao.remove(apptNo);

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.deleteAppointment", "id=" + apptNo);

    }

    public Appointment getAppointment(LoggedInInfo loggedInInfo, int apptNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new RuntimeException("Access Denied");
        }


        Appointment appt = appointmentDao.find(apptNo);
        if (appt != null) AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, appt.getDemographicNo(), "r");

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getAppointment", "id=" + apptNo);

        return appt;
    }

    public Appointment updateAppointmentStatus(LoggedInInfo loggedInInfo, int apptNo, String status) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)) {
            throw new RuntimeException("Access Denied");
        }

        Appointment appt = appointmentDao.find(apptNo);
        if (appt != null) {
            appointmentArchiveDao.archiveAppointment(appt);

            appt.setStatus(status);
        }
        appointmentDao.merge(appt);

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.updateAppointmentStatus", "id=" + appt.getId());

        return appt;

    }


    public Appointment updateAppointmentType(LoggedInInfo loggedInInfo, int apptNo, String type) {

        Appointment appt = appointmentDao.find(apptNo);
        if (appt != null) {
            appointmentArchiveDao.archiveAppointment(appt);

            appt.setType(type);
        }
        appointmentDao.merge(appt);

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.updateAppointmentType", "id=" + appt.getId());

        return appt;

    }

    public Appointment updateAppointmentUrgency(LoggedInInfo loggedInInfo, int apptNo, String urgency) {

        Appointment appt = appointmentDao.find(apptNo);
        if (appt != null) {
            appointmentArchiveDao.archiveAppointment(appt);

            appt.setUrgency(urgency);
        }
        appointmentDao.merge(appt);

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.updateAppointmentUrgency", "id=" + appt.getId());

        return appt;

    }


    public List<AppointmentStatus> getAppointmentStatuses() {

        List<AppointmentStatus> apptStatus = appointmentStatusDao.findAll();

        return apptStatus;
    }

    public List<LookupListItem> getReasons() {

        List<LookupListItem> itemsList = new ArrayList<LookupListItem>();

        LookupList list = lookupListDao.findByName("reasonCode");
        if (list != null) {
            itemsList = list.getItems();
        }

        return itemsList;
    }

    /**
     * Returns the provider's appointments for the given calendar month.
     *
     * <p>The query window is half-open: {@code startDate} is the first instant of the
     * requested month (00:00:00.000) and {@code endDate} is the first instant of the
     * following month (00:00:00.000). This matches the exclusive upper bound
     * ({@code appointmentDate < endTime}) applied by
     * {@link OscarAppointmentDao#findByDateRangeAndProvider(Date, Date, String)}, so
     * every appointment on the last calendar day of the month is included.</p>
     *
     * @param loggedInInfo the logged-in user context used for audit logging
     * @param providerNo   the provider whose appointments are queried
     * @param year         the calendar year
     * @param month        the zero-based calendar month ({@code 0} = January)
     * @return the matching appointments, or an empty list when none are found
     * @throws SecurityException if the caller lacks {@code _appointment} read
     */
    public List<Appointment> findMonthlyAppointments(LoggedInInfo loggedInInfo, String providerNo, int year, int month) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.YEAR, year);
        cal.set(Calendar.MONTH, month);
        cal.set(Calendar.DAY_OF_MONTH, 1);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        Date startDate = cal.getTime();

        // Exclusive upper bound: the first instant of the next month. The DAO filters
        // with appointmentDate < endTime, so this includes the entire last day of the month.
        cal.set(Calendar.DAY_OF_MONTH, 1);
        cal.add(Calendar.MONTH, 1);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        Date endDate = cal.getTime();

        logger.info("monthly - checking from " + startDate + " (inclusive) to " + endDate + " (exclusive)");

        List<Appointment> results = appointmentDao.findByDateRangeAndProvider(startDate, endDate, providerNo);

        if (results.size() > 0) {
            LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.findMonthlyAppointments", "");
        }

        return results;
    }

    public String getNextAppointmentDate(Integer demographicNo) {
        Date nextApptDate = null;
        String appointmentString = "";

        Appointment appointment = appointmentDao.findNextAppointment(demographicNo);
        if (appointment != null) {
            nextApptDate = appointment.getAppointmentDate();
        }

        if (nextApptDate != null) {
            try {
                Format formatter = new SimpleDateFormat("yyyy-MM-dd");
                appointmentString = formatter.format(nextApptDate);
            } catch (Exception e) {
                MiscUtils.getLogger().error("Could not parse appointment date " + nextApptDate, e);
            }
        }
        return appointmentString;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<AppointmentListItemDTO> getDayAppointmentDTOs(LoggedInInfo loggedInInfo, Date date, String providerNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getDayAppointmentDTOs",
                "date=" + date + ", providerNo=" + providerNo);
        return appointmentDao.findDayAppointmentDTOs(date, providerNo);
    }


    @Override
    public List<VisitRow> getOwnHistory(LoggedInInfo actor, int patient, Date from, Date through,
                                          int offset, int limit) {
        if (!AppointmentPatientAccess.canReadStrict(actor, securityInfoManager, patient)
                || actor.getCurrentFacility() == null || actor.getCurrentFacility().getId() == null) {
            throw new jakarta.ws.rs.ForbiddenException("Appointment access denied");
        }
        return appointmentDao.getProviderHistory(patient, actor.getLoggedInProviderNo(), actor.getCurrentFacility().getId(),
                from, through, offset, limit);
    }

    @Override
    public List<VisitRow> getOwnHistoryPage(LoggedInInfo actor, int patient, Date from, Date through,
                                            Date beforeDate, java.sql.Time beforeStart, Integer beforeId, int limit) {
        if (!AppointmentPatientAccess.canReadStrict(actor, securityInfoManager, patient)
                || actor.getCurrentFacility() == null || actor.getCurrentFacility().getId() == null) {
            throw new jakarta.ws.rs.ForbiddenException("Appointment access denied");
        }
        return appointmentDao.getProviderHistoryPage(patient, actor.getLoggedInProviderNo(),
                actor.getCurrentFacility().getId(), from, through, beforeDate, beforeStart, beforeId, limit);
    }

    @Override
    public VisitRow getOwnVisit(LoggedInInfo actor, int patient, int id) {
        if (!AppointmentPatientAccess.canReadStrict(actor, securityInfoManager, patient)) {
            throw new jakarta.ws.rs.ForbiddenException("Appointment access denied");
        }
        return appointmentDao.getProviderVisit(actor.getLoggedInProviderNo(), patient, id);
    }

}
