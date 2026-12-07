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

import java.text.Format;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.ProviderScopeResolver;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.LookupListDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.appointment.dto.AppointmentListItemDTO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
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
    @Autowired(required = false)
    private ProviderDataDao providerDataDao;

    private Optional<Set<String>> resolveAllowedProviders(LoggedInInfo loggedInInfo) {
        return ProviderScopeResolver.resolveAllowedProviderNos(
                securityInfoManager,
                () -> providerDataDao != null ? providerDataDao : SpringUtils.getBean(ProviderDataDao.class),
                loggedInInfo,
                false,
                io.github.carlos_emr.carlos.commn.IsPropertiesOn::isMultisitesEnable);
    }

    private void requireProviderInScope(LoggedInInfo loggedInInfo, String providerNo) {
        Optional<Set<String>> allowed = resolveAllowedProviders(loggedInInfo);
        if (!ProviderScopeResolver.isProviderInScope(allowed, providerNo)) {
            throw new SecurityException("Appointment access denied");
        }
    }

    private boolean isPatientAppointmentReadable(LoggedInInfo loggedInInfo, int demographicNo,
                                                 HashMap<Integer, Boolean> decisions) {
        if (demographicNo <= 0) {
            return true;
        }
        return decisions.computeIfAbsent(demographicNo, id ->
                securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", id.toString())
                        && securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, id));
    }

    public List<Appointment> getAppointmentHistoryWithoutDeleted(LoggedInInfo loggedInInfo, Integer demographicNo, Integer offset, Integer limit) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new RuntimeException("Access Denied");
        }
        if (demographicNo != null && demographicNo > 0) {
            AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, demographicNo, "r");
        }
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);

        List<Appointment> result = new ArrayList<Appointment>();
        StringBuilder ids = new StringBuilder();

        List<Appointment> nonDeleted = appointmentDao.getAppointmentHistory(demographicNo, offset, limit);
        for (Appointment tmp : nonDeleted) {
            if (!ProviderScopeResolver.isProviderInScope(allowedProviders, tmp.getProviderNo())) {
                continue;
            }
            ids.append(tmp.getId()).append(",");
            result.add(tmp);
        }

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
        if (demographicNo != null && demographicNo > 0) {
            AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, demographicNo, "r");
        }
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);

        List<Object> result = new ArrayList<Object>();
        StringBuilder ids = new StringBuilder();

        List<Appointment> nonDeleted = appointmentDao.getAppointmentHistory(demographicNo, offset, limit);
        for (Appointment tmp : nonDeleted) {
            if (!ProviderScopeResolver.isProviderInScope(allowedProviders, tmp.getProviderNo())) {
                continue;
            }
            ids.append(tmp.getId()).append(",");
            result.add(tmp);
        }

        List<AppointmentArchive> deleted = appointmentDao.getDeletedAppointmentHistory(demographicNo, offset, limit);

        for (AppointmentArchive aa : deleted) {
            if (!ProviderScopeResolver.isProviderInScope(allowedProviders, aa.getProviderNo())) {
                continue;
            }
            if (!hasAppointmentNo(result, aa.getAppointmentNo()) && !aaIsAlreadyInList(result, aa)) {
                result.add(aa);
                ids.append(aa.getId()).append(",");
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
        requireProviderInScope(loggedInInfo, appointment.getProviderNo());
        appointmentDao.persist(appointment);

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.saveAppointment", "id=" + appointment.getId());
    }

    public void updateAppointment(LoggedInInfo loggedInInfo, Appointment appointment) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)) {
            throw new RuntimeException("Access Denied");
        }

        AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, appointment.getDemographicNo(), "w");
        requireProviderInScope(loggedInInfo, appointment.getProviderNo());
        Appointment existing = appointmentDao.find(appointment.getId());
        if (existing != null) {
            AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, existing.getDemographicNo(), "w");
            requireProviderInScope(loggedInInfo, existing.getProviderNo());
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
            requireProviderInScope(loggedInInfo, existing.getProviderNo());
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
        if (appt != null) {
            AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, appt.getDemographicNo(), "r");
            requireProviderInScope(loggedInInfo, appt.getProviderNo());
        }

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getAppointment", "id=" + apptNo);

        return appt;
    }

    public Appointment updateAppointmentStatus(LoggedInInfo loggedInInfo, int apptNo, String status) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)) {
            throw new RuntimeException("Access Denied");
        }

        Appointment appt = appointmentDao.find(apptNo);
        if (appt != null) {
            AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, appt.getDemographicNo(), "w");
            requireProviderInScope(loggedInInfo, appt.getProviderNo());
            appointmentArchiveDao.archiveAppointment(appt);

            appt.setStatus(status);
        }
        appointmentDao.merge(appt);

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.updateAppointmentStatus", "id=" + appt.getId());

        return appt;

    }


    public Appointment updateAppointmentType(LoggedInInfo loggedInInfo, int apptNo, String type) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)) {
            throw new RuntimeException("Access Denied");
        }

        Appointment appt = appointmentDao.find(apptNo);
        if (appt != null) {
            AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, appt.getDemographicNo(), "w");
            requireProviderInScope(loggedInInfo, appt.getProviderNo());
            appointmentArchiveDao.archiveAppointment(appt);

            appt.setType(type);
        }
        appointmentDao.merge(appt);

        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.updateAppointmentType", "id=" + appt.getId());

        return appt;

    }

    public Appointment updateAppointmentUrgency(LoggedInInfo loggedInInfo, int apptNo, String urgency) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)) {
            throw new RuntimeException("Access Denied");
        }

        Appointment appt = appointmentDao.find(apptNo);
        if (appt != null) {
            AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, appt.getDemographicNo(), "w");
            requireProviderInScope(loggedInInfo, appt.getProviderNo());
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
     * @throws SecurityException if the caller lacks {@code _appointment} read or provider scope
     */
    public List<Appointment> findMonthlyAppointments(LoggedInInfo loggedInInfo, String providerNo, int year, int month) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        if (!ProviderScopeResolver.isProviderInScope(allowedProviders, providerNo)) {
            throw new SecurityException("Appointment access denied");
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

        List<Appointment> rawResults = appointmentDao.findByDateRangeAndProvider(startDate, endDate, providerNo);
        List<Appointment> results = filterReadableAppointments(loggedInInfo, allowedProviders, rawResults);

        if (results.size() > 0) {
            LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.findMonthlyAppointments", "");
        }

        return results;
    }

    private List<Appointment> filterReadableAppointments(LoggedInInfo loggedInInfo,
                                                         Optional<Set<String>> allowedProviders,
                                                         List<Appointment> rows) {
        if (rows == null || rows.isEmpty()) {
            return rows == null ? new ArrayList<>() : rows;
        }
        List<Appointment> permitted = new ArrayList<>(rows.size());
        HashMap<Integer, Boolean> decisions = new HashMap<>();
        for (Appointment row : rows) {
            if (row == null) {
                continue;
            }
            if (!ProviderScopeResolver.isProviderInScope(allowedProviders, row.getProviderNo())) {
                continue;
            }
            if (isPatientAppointmentReadable(loggedInInfo, row.getDemographicNo(), decisions)) {
                permitted.add(row);
            }
        }
        return permitted.size() == rows.size() ? rows : permitted;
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
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        if (!ProviderScopeResolver.isProviderInScope(allowedProviders, providerNo)) {
            throw new SecurityException("Appointment access denied");
        }
        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getDayAppointmentDTOs",
                "date=" + date + ", providerNo=" + providerNo);
        List<AppointmentListItemDTO> rows = appointmentDao.findDayAppointmentDTOs(date, providerNo);
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        List<AppointmentListItemDTO> permitted = new ArrayList<>(rows.size());
        HashMap<Integer, Boolean> decisions = new HashMap<>();
        for (AppointmentListItemDTO dto : rows) {
            if (dto == null) {
                continue;
            }
            if (dto.getProviderNo() != null && !ProviderScopeResolver.isProviderInScope(allowedProviders, dto.getProviderNo())) {
                continue;
            }
            int demoNo = dto.getDemographicNo() == null ? 0 : dto.getDemographicNo();
            if (isPatientAppointmentReadable(loggedInInfo, demoNo, decisions)) {
                permitted.add(dto);
            }
        }
        return permitted.size() == rows.size() ? rows : permitted;
    }

}
