/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.appointment.dto.AppointmentListItemDTO;
import io.github.carlos_emr.carlos.appointment.dto.PatientAppointmentExportRow;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Repository;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import org.hibernate.ScrollMode;
import org.hibernate.ScrollableResults;

import jakarta.persistence.NoResultException;
import jakarta.persistence.LockModeType;
import jakarta.persistence.NonUniqueResultException;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.util.*;
import java.util.function.Consumer;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Repository
@SuppressWarnings("unchecked")
public class OscarAppointmentDaoImpl extends AbstractDaoImpl<Appointment> implements OscarAppointmentDao {
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.APPOINTMENT);
    }


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.APPOINTMENTS);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.APPOINTMENTS, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.APPOINTMENTS, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.APPOINTMENTS, patient, rowId, column, offset, length);
    }


    @Override
    // S2077: sort must equal one of eight fixed columns; predicate variants are literals,
    // and date, time and provider values remain bound parameters.
    @SuppressWarnings("java:S2077")
    public List<AppointmentDaySheetRow> findDaySheet(String start, String end, String startTime, String endTime,
            String providerNo, boolean newOnly, String sort) {
        if (!java.util.Set.of("start_time", "name", "phone", "sex", "hin", "ver", "chart_no", "roster_status").contains(sort)) {
            throw new IllegalArgumentException("Invalid day-sheet sort");
        }
        String sql = "SELECT concat(d.year_of_birth,'/',d.month_of_birth,'/',d.date_of_birth), d.family_doctor,"
                + " CAST(a.appointment_date AS CHAR), a.provider_no, CAST(a.start_time AS CHAR), CAST(a.end_time AS CHAR),"
                + " a.reason, a.name, a.bookingSource, p.last_name, p.first_name, d.sex, d.hin, d.ver, d.provider_no,"
                + " d.phone, d.roster_status, p2.last_name, p2.first_name, d.chart_no, a.appointment_no, a.updatedatetime"
                + " FROM appointment a JOIN provider p ON a.provider_no=p.provider_no"
                + " LEFT JOIN demographic d ON a.demographic_no=d.demographic_no"
                + " LEFT JOIN provider p2 ON d.provider_no=p2.provider_no WHERE "
                + (newOnly ? "a.appointment_date=:start AND a.status LIKE BINARY 't'"
                        : "a.appointment_date>=:start AND a.appointment_date<=:end AND a.start_time>=:fromTime"
                                + " AND a.end_time<:untilTime AND BINARY a.status NOT LIKE 'C%'")
                + (providerNo == null ? "" : " AND a.provider_no=:provider")
                + " ORDER BY " + (providerNo == null ? "p.last_name, p.first_name, " : "")
                + "a.appointment_date, " + sort;
        Query query = entityManager.createNativeQuery(sql, Object[].class).setParameter("start", start);
        if (!newOnly) query.setParameter("end", end).setParameter("fromTime", startTime).setParameter("untilTime", endTime);
        if (providerNo != null) query.setParameter("provider", providerNo);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        return rows.stream().map(AppointmentDaySheetRow::from).toList();
    }

    public OscarAppointmentDaoImpl() {
        super(Appointment.class);
    }

    @Override
    public List<Appointment> findRecurringSeries(Appointment anchor, Date endDate) {
        // Pre-#5199 rows can contain CRLF while new copies store LF. Compare the
        // canonical text without rewriting the original appointment or its archive.
        return entityManager.createQuery("SELECT a FROM Appointment a WHERE a.providerNo=:provider "
                + "AND a.appointmentDate BETWEEN :start AND :end "
                + "AND a.startTime=:startTime AND a.endTime=:endTime "
                + "AND a.demographicNo=:demographic AND a.programId is not distinct from :program "
                + "AND COALESCE(a.name,'')=COALESCE(:name,'') "
                + "AND REPLACE(REPLACE(COALESCE(a.notes,''),:crlf,:lf),:cr,:lf)=COALESCE(:notes,'') "
                + "AND REPLACE(REPLACE(COALESCE(a.reason,''),:crlf,:lf),:cr,:lf)=COALESCE(:reason,'') "
                + "AND COALESCE(a.creator,'')=COALESCE(:creator,'') "
                + "AND (a.createDateTime=:created OR (a.createDateTime IS NULL AND :created IS NULL)) "
                + "ORDER BY a.appointmentDate, a.id", Appointment.class)
                .setParameter("provider", anchor.getProviderNo())
                .setParameter("start", anchor.getAppointmentDate()).setParameter("end", endDate)
                .setParameter("startTime", anchor.getStartTime()).setParameter("endTime", anchor.getEndTime())
                .setParameter("demographic", anchor.getDemographicNo()).setParameter("program", anchor.storedProgramId())
                .setParameter("name", anchor.getName()).setParameter("notes", Appointment.normalizeLineEndings(anchor.getNotes()))
                .setParameter("reason", Appointment.normalizeLineEndings(anchor.getReason())).setParameter("creator", anchor.getCreator())
                .setParameter("crlf", "\r\n").setParameter("lf", "\n").setParameter("cr", "\r")
                .setParameter("created", anchor.getCreateDateTime()).setMaxResults(367)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    @Override
    public Appointment findForUpdate(Integer appointmentNo) {
        if (appointmentNo == null) {
            return null;
        }
        Query query = entityManager.createNativeQuery(
                "SELECT * FROM appointment WHERE appointment_no = ?1 FOR UPDATE",
                Appointment.class);
        query.setParameter(1, appointmentNo);
        List<Appointment> rows = query.getResultList();
        if (rows.isEmpty()) {
            return null;
        }
        Appointment appointment = rows.get(0);
        // A native lock query may resolve to an entity already in the persistence context.
        // Use a locking refresh so MariaDB REPEATABLE READ also returns the current row.
        entityManager.refresh(appointment, LockModeType.PESSIMISTIC_WRITE);
        return appointment;
    }

    @Override
    public boolean hasBooking(String providerNo, Date day, Date start, Date end) {
        // CARLOS stores the last occupied minute, e.g. 09:29 for a 09:00–09:30 booking.
        // Compare the first character numerically so even a case-insensitive collation
        // distinguishes C, CS and CV from a custom lowercase c. Missing statuses still block.
        return !entityManager.createQuery("select a.id from Appointment a where a.providerNo = :provider "
                        + "and a.appointmentDate = :day and coalesce(ascii(a.status), 0) <> ascii(:cancelled) "
                        + "and (a.endTime < a.startTime or (a.startTime < :end and a.endTime >= :start))", Integer.class)
                .setParameter("provider", providerNo).setParameter("day", day)
                .setParameter("cancelled", AppointmentStatus.APPOINTMENT_STATUS_CANCELLED)
                .setParameter("start", start).setParameter("end", end).setMaxResults(1).getResultList().isEmpty();
    }

    @Override
    public boolean checkForConflict(Appointment appt) {
        String sb = "select a from Appointment a where a.appointmentDate = ?1 and a.startTime >= ?2 and a.endTime <= ?3" +
        "and a.providerNo = ?4 and a.status != 'N' and a.status != 'C'";

        Query query = entityManager.createQuery(sb);

        query.setParameter(1, appt.getAppointmentDate());
        query.setParameter(2, appt.getStartTime());
        query.setParameter(3, appt.getEndTime());
        query.setParameter(4, appt.getProviderNo());

        List<Appointment> results = query.getResultList();

        if (!results.isEmpty())
            return true;

        return false;
    }

    @Override
    public List<Appointment> getAppointmentHistory(Integer demographicNo, Integer offset, Integer limit) {
        String sql = "select a from Appointment a where a.demographicNo=?1 and a.status not in ('D') order by a.appointmentDate DESC, a.startTime DESC";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        query.setFirstResult(offset);
        query.setMaxResults(limit);

        List<Appointment> result = query.getResultList();

        return result;
    }

    @Override
    public List<Appointment> getAllAppointmentHistory(Integer demographicNo, Integer offset, Integer limit) {
        String sql = "select a from Appointment a where a.demographicNo=?1 order by a.appointmentDate DESC, a.startTime DESC";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        query.setFirstResult(offset);
        query.setMaxResults(limit);

        List<Appointment> result = query.getResultList();

        return result;
    }

    @Override
    public List<AppointmentArchive> getDeletedAppointmentHistory(Integer demographicNo, Integer offset, Integer limit) {

        List<Object> result = new ArrayList<Object>();

        String sql2 = "select a from AppointmentArchive a where a.demographicNo=?1 order by a.appointmentDate DESC, a.startTime DESC, id desc";
        Query query2 = entityManager.createQuery(sql2);
        query2.setParameter(1, demographicNo);
        query2.setFirstResult(offset);
        query2.setMaxResults(limit);

        List<AppointmentArchive> results = query2.getResultList();

        return results;
    }

    @Override
    public List<Appointment> getAppointmentHistory(Integer demographicNo) {
        String sql = "select a from Appointment a where a.demographicNo=?1 and a.status not in ('C','D') order by a.appointmentDate DESC, a.startTime DESC";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    @Override
    public void archiveAppointment(int appointmentNo) {
        Appointment appointment = this.find(appointmentNo);
        if (appointment != null) {
            AppointmentArchive apptArchive = new AppointmentArchive();
            BeanUtils.copyProperties(appointment, apptArchive, "id", "programId");
            apptArchive.copyProgramFrom(appointment);
            apptArchive.setAppointmentNo(appointment.getId());
            entityManager.persist(apptArchive);
        }
    }

    @Override
    public List<Appointment> getAllByDemographicNo(Integer demographicNo) {
        String sql = "SELECT a FROM Appointment a WHERE a.demographicNo = ?1 ORDER BY a.id";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    /**
     * @return results ordered by lastUpdateDate
     */
    @Override
    public List<Appointment> findByUpdateDate(Date updatedAfterThisDateExclusive, int itemsToReturn) {
        String sqlCommand = "select x from Appointment x where x.updateDateTime>?1 order by x.updateDateTime, x.id";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, updatedAfterThisDateExclusive);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Appointment> results = query.getResultList();
        return (results);
    }

    /**
     * @return results ordered by lastUpdateDate
     */
    @Override
    public List<Appointment> findByDemographicIdUpdateDate(Integer demographicId, Date updatedAfterThisDateExclusive) {
        String sqlCommand = "select x from " + modelClass.getSimpleName()
                + " x where x.demographicNo=?1 and x.updateDateTime>?2 order by x.updateDateTime, x.id";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, updatedAfterThisDateExclusive);

        @SuppressWarnings("unchecked")
        List<Appointment> results = query.getResultList();
        return (results);
    }

    @Override
    public List<Appointment> getAllByDemographicNoSince(Integer demographicNo, Date lastUpdateDate) {
        String sql = "SELECT a FROM Appointment a WHERE a.demographicNo = ?1 and a.updateDateTime > ?2 ORDER BY a.id";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, lastUpdateDate);

        List<Appointment> rs = query.getResultList();
        return rs;
    }

    @Override
    public List<Integer> getAllDemographicNoSince(Date lastUpdateDate, List<Program> programs) {
        if (programs == null || programs.isEmpty()) {
            return Collections.emptyList();
        }

        String sql = "select a.demographicNo FROM Appointment a WHERE a.updateDateTime > ?1 and a.programId in (?2) ORDER BY a.id";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, lastUpdateDate);
        query.setParameter(2, programs.stream().map(Program::getId).toList());

        List<Integer> rs = query.getResultList();
        return rs;
    }

    @Override
    public List<Appointment> findByDateRange(Date startTime, Date endTime) {
        String sql = "SELECT a FROM Appointment a WHERE a.appointmentDate >=?1 and a.appointmentDate < ?2";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, startTime);
        query.setParameter(2, endTime);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    @Override
    public List<Date> findDoNotBookDates(Appointment template, List<Date> dates) {
        if (dates.isEmpty()) return java.util.Collections.emptyList();
        Integer program = template.storedProgramId();
        boolean defaultProgram = program == null || program == 0;
        String programClause = defaultProgram
                ? "(a.programId IS NULL OR a.programId = 0)"
                : "a.programId = :program";
        var query = entityManager.createQuery("SELECT DISTINCT a.appointmentDate FROM Appointment a "
                        + "WHERE a.providerNo = :provider AND " + programClause + " "
                        + "AND a.appointmentDate IN :dates AND LOWER(a.name) = 'do_not_book' "
                        + "AND (a.status IS NULL OR a.status NOT IN ('C', 'D')) "
                        + "AND a.startTime <= :endTime AND a.endTime >= :startTime", Date.class)
                .setParameter("provider", template.getProviderNo())
                .setParameter("dates", dates)
                .setParameter("startTime", template.getStartTime())
                .setParameter("endTime", template.getEndTime());
        if (!defaultProgram) {
            query.setParameter("program", program);
        }
        return query.getResultList();
    }

    @Override
    public List<Appointment> findByDateRangeAndProvider(Date startTime, Date endTime, String providerNo) {
        String sql = "SELECT a FROM Appointment a WHERE a.appointmentDate >=?1 and a.appointmentDate < ?2 and a.providerNo = ?3";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, startTime);
        query.setParameter(2, endTime);
        query.setParameter(3, providerNo);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    @Override
    public List<Appointment> getByProviderAndDay(Date date, String providerNo) {
        String sql = "SELECT a FROM Appointment a WHERE a.providerNo=?1 and a.appointmentDate = ?2 and a.status != 'N' and a.status != 'C' order by a.startTime";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        query.setParameter(2, date);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    @Override
    public List<Appointment> getByDemoNoAndDay(int demoNo, Date date) {
        Query q = entityManager.createQuery(
                "select a from Appointment a where a.demographicNo=?1 and a.appointmentDate = ?2 and a.status !='D'");
        q.setParameter(1, demoNo);
        q.setParameter(2, date);
        return q.getResultList();
    }

    @Override
    public List<Appointment> findByProviderAndDayandNotStatuses(String providerNo, Date date, String[] notThisStatus) {
        String sql = "SELECT a FROM Appointment a WHERE a.providerNo=?1 and a.appointmentDate = ?2 and a.status NOT IN ( ?3 )";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        query.setParameter(2, date);
        query.setParameter(3, Arrays.asList(notThisStatus));

        List<Appointment> results = query.getResultList();
        return results;
    }

    @Override
    public List<Appointment> findByProviderAndDayandNotStatus(String providerNo, Date date, String notThisStatus) {
        String sql = "SELECT a FROM Appointment a WHERE a.providerNo=?1 and a.appointmentDate = ?2 and a.status != ?3 " +
        "ORDER BY a.appointmentDate, a.startTime";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        query.setParameter(2, date);
        query.setParameter(3, notThisStatus);

        List<Appointment> results = query.getResultList();
        return results;
    }

    @Override
    public List<Appointment> findByProviderDayAndStatus(String providerNo, Date date, String status) {
        String sql = "SELECT a FROM Appointment a WHERE a.providerNo=?1 and a.appointmentDate = ?2 and a.status=?3";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        query.setParameter(2, date);
        query.setParameter(3, status);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    @Override
    public List<Appointment> findByDayAndStatus(Date date, String status) {
        String sql = "SELECT a FROM Appointment a WHERE a.appointmentDate = ?1 and a.status=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, date);
        query.setParameter(2, status);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    @Override
    public List<Appointment> find(Date date, String providerNo, Date startTime, Date endTime, String name,
                                  String notes, String reason, Date createDateTime, String creator, Integer demographicNo) {

        String sql = "SELECT a FROM Appointment a " +
                "WHERE a.appointmentDate = ?1 and a.providerNo=?2 and a.startTime=?3" +
                "and a.endTime=?4 and a.name=?5 and a.notes=?6 and a.reason=?7 and a.createDateTime=?8" +
                "and a.creator=?9 and a.demographicNo=?10";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, date);
        query.setParameter(2, providerNo);
        query.setParameter(3, startTime);
        query.setParameter(4, endTime);
        query.setParameter(5, name);
        query.setParameter(6, notes);
        query.setParameter(7, reason);
        query.setParameter(8, createDateTime);
        query.setParameter(9, creator);
        query.setParameter(10, demographicNo);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    /**
     * @return return results ordered by appointmentDate, most recent first
     */
    @Override
    public List<Appointment> findByDemographicId(Integer demographicId, int startIndex, int itemsToReturn) {
        String sql = "SELECT a FROM Appointment a WHERE a.demographicNo = ?1 ORDER BY a.appointmentDate desc";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicId);
        query.setFirstResult(startIndex);
        query.setMaxResults(itemsToReturn);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    @Override
    public List<Appointment> findAll() {
        String sql = "SELECT a FROM Appointment a";
        Query query = entityManager.createQuery(sql);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    @Override
    public List<Appointment> findNonCancelledFutureAppointments(Integer demographicId) {
        Query query = entityManager.createQuery(
                "SELECT appt FROM Appointment appt WHERE appt.demographicNo = ?1 AND appt.status NOT LIKE '%C%' AND appt.status NOT LIKE '%D%' AND appt.appointmentDate >= CURRENT_DATE ORDER BY appt.appointmentDate");
        query.setParameter(1, demographicId);
        return query.getResultList();
    }

    /**
     * Finds appointment after current date and time for the specified demographic
     *
     * @param demographicId Demographic to find appointment for
     * @return Returns the next non-cancelled future appointment or null if there
     * are no appointments
     * scheduled
     */
    @Override
    public Appointment findNextAppointment(Integer demographicId) {
        Query query = entityManager.createQuery(
                "SELECT appt FROM Appointment appt WHERE appt.demographicNo = ?1 AND appt.status NOT LIKE '%C%' AND (appt.appointmentDate > CURRENT_DATE OR (appt.appointmentDate = CURRENT_DATE AND appt.startTime >= CURRENT_TIME)) ORDER BY appt.appointmentDate");
        query.setParameter(1, demographicId);
        query.setMaxResults(1);
        return getSingleResultOrNull(query);
    }

    @Override
    public Map<Integer, Date> findNextAppointmentDates(Collection<Integer> demographicIds) {
        Map<Integer, Date> nextAppointmentDates = new HashMap<>();
        if (demographicIds == null || demographicIds.isEmpty()) {
            return nextAppointmentDates;
        }
        // The same predicate as findNextAppointment(Integer), aggregated: MIN over the rows that
        // query orders by is the date its first row carries. Keep the two in step.
        Query query = entityManager.createQuery(
                "SELECT appt.demographicNo, MIN(appt.appointmentDate) FROM Appointment appt WHERE appt.demographicNo IN (:demographicIds) AND appt.status NOT LIKE '%C%' AND (appt.appointmentDate > CURRENT_DATE OR (appt.appointmentDate = CURRENT_DATE AND appt.startTime >= CURRENT_TIME)) GROUP BY appt.demographicNo");
        query.setParameter("demographicIds", demographicIds);
        for (Object[] row : (List<Object[]>) query.getResultList()) {
            if (row[0] != null && row[1] != null) {
                nextAppointmentDates.put(((Number) row[0]).intValue(), (Date) row[1]);
            }
        }
        return nextAppointmentDates;
    }

    @Override
    public Appointment findDemoAppointmentToday(Integer demographicNo) {
        String sql = "SELECT a FROM Appointment a WHERE a.demographicNo = ?1 AND a.appointmentDate = CURRENT_DATE";
        String orderedSql = "SELECT a FROM Appointment a WHERE a.demographicNo = ?1 AND a.appointmentDate = CURRENT_DATE ORDER BY a.startTime ASC, a.id ASC";
        TypedQuery<Appointment> query = entityManager.createQuery(sql, Appointment.class);
        query.setParameter(1, demographicNo);

        try {
            return query.getSingleResult();
        } catch (NoResultException _) {
            return null;
        } catch (NonUniqueResultException _) {
            // Expected fallback: keep identifiers and persistence exception payloads out of logs.
            MiscUtils.getLogger().warn("Multiple appointments found today; returning earliest appointment");
            TypedQuery<Appointment> fallbackQuery = entityManager.createQuery(orderedSql, Appointment.class);
            fallbackQuery.setParameter(1, demographicNo);
            fallbackQuery.setMaxResults(1);
            List<Appointment> results = fallbackQuery.getResultList();
            return results.isEmpty() ? null : results.get(0);
        } catch (PersistenceException e) {
            throw e;
        }
    }

    @Override
    public List<Appointment> findByProviderAndDate(String providerNo, Date appointmentDate) {
        Query query = createQuery("a", "a.providerNo = :pNo and a.appointmentDate= :aDate");
        query.setParameter("pNo", providerNo);
        query.setParameter("aDate", appointmentDate);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findAppointments(Date sDate, Date eDate) {
        String sql = "SELECT a, d FROM Appointment a, Demographic d WHERE a.demographicNo = d.demographicNo AND d.hin <> '' AND a.appointmentDate >= ?1 AND a.appointmentDate <= ?2 AND (UPPER(d.hcType) = 'ONTARIO' OR d.hcType='ON') GROUP BY d.demographicNo ORDER BY d.lastName";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, sDate == null ? new Date(Long.MIN_VALUE) : sDate);
        query.setParameter(2, eDate == null ? new Date(Long.MAX_VALUE) : eDate);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findPatientAppointments(String providerNo, Date from, Date to) {
        return createPatientAppointmentsQuery(providerNo, from, to).getResultList();
    }

    @Override
    public void streamPatientAppointments(String providerNo, Date from, Date to,
                                          Consumer<PatientAppointmentExportRow> rowConsumer) {
        Objects.requireNonNull(rowConsumer, "rowConsumer");

        org.hibernate.query.Query<PatientAppointmentExportRow> query =
                createPatientAppointmentExportQuery(providerNo, from, to)
                        .unwrap(org.hibernate.query.Query.class);
        query.setReadOnly(true);
        // Connector/J only streams a forward-only result set without
        // useCursorFetch when the special MIN_VALUE fetch size is used. Keep a
        // conventional batch hint for other JDBC drivers (including H2 tests).
        boolean mysql = entityManager.unwrap(org.hibernate.Session.class)
                .doReturningWork(connection -> "MySQL".equals(
                        connection.getMetaData().getDatabaseProductName()));
        query.setFetchSize(mysql ? Integer.MIN_VALUE : 500);

        try (ScrollableResults<PatientAppointmentExportRow> cursor =
                     query.scroll(ScrollMode.FORWARD_ONLY)) {
            while (cursor.next()) {
                rowConsumer.accept(cursor.get());
            }
        }
    }

    private Query createPatientAppointmentExportQuery(String providerNo, Date from, Date to) {
        String projection = "SELECT new io.github.carlos_emr.carlos.appointment.dto."
                + "PatientAppointmentExportRow(d.lastName, d.firstName, d.phone, d.phone2, "
                + "a.startTime, a.appointmentDate, a.type, p.firstName, p.lastName, a.location) ";
        return createPatientAppointmentsQuery(projection, providerNo, from, to);
    }

    private Query createPatientAppointmentsQuery(String providerNo, Date from, Date to) {
        return createPatientAppointmentsQuery(
                "SELECT d, a, p ", providerNo, from, to);
    }

    private Query createPatientAppointmentsQuery(String projection, String providerNo,
                                                 Date from, Date to) {
        String baseHql = projection
                + "FROM Demographic d, Appointment a, Provider p "
                + "WHERE a.demographicNo = d.demographicNo AND a.providerNo = p.providerNo ";
        StringBuilder sql = new StringBuilder(baseHql);

        List<Object> params = new ArrayList<>();
        int paramIndex = 1;

        if (providerNo != null && !providerNo.trim().equals("")) {
            sql.append("and a.providerNo = ?" + paramIndex++ + " ");
            params.add(providerNo);
        }

        if (from != null) {
            sql.append("AND a.appointmentDate >= ?" + paramIndex++ + " ");
            params.add(from);
        }
        if (to != null) {
            sql.append("AND a.appointmentDate <= ?" + paramIndex++ + " ");
            params.add(to);
        }
        sql.append("ORDER BY a.appointmentDate, a.startTime, a.id");

        Query query = entityManager.createQuery(sql.toString());
        for (int i = 0; i < params.size(); i++) {
            query.setParameter(i + 1, params.get(i));
        }
        return query;
    }

    @Override
    public List<Appointment> search_unbill_history_daterange(String providerNo, Date startDate, Date endDate) {
        return findUnbilledAppointments(providerNo, startDate, endDate, false, false);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Ported from open-osp/Open-O PR #134 / #186 (Chitrank Davé), which added
     * the No-Show/Cancelled filter to the BC unbilled report. CARLOS inverts the
     * flags to "include" so the default call excludes both statuses on every
     * unbilled screen (issue #3960), and binds the status prefixes as
     * parameters.</p>
     */
    @Override
    public List<Appointment> findUnbilledAppointments(String providerNo, Date startDate, Date endDate,
                                                             boolean includeNoShow, boolean includeCancelled) {
        StringBuilder jpql = new StringBuilder("select a from Appointment a where a.providerNo = :providerNo"
                + " and a.appointmentDate >= :startDate and a.appointmentDate <= :endDate"
                + " and a.status not like :billedPrefix");
        if (!includeCancelled) {
            jpql.append(" and a.status not like :cancelledPrefix");
        }
        if (!includeNoShow) {
            jpql.append(" and a.status not like :noShowPrefix");
        }
        jpql.append(" and a.demographicNo <> 0 order by a.appointmentDate desc, a.startTime desc");

        Query query = entityManager.createQuery(jpql.toString());
        query.setParameter("providerNo", providerNo);
        query.setParameter("startDate", startDate);
        query.setParameter("endDate", endDate);
        query.setParameter("billedPrefix", AppointmentStatus.APPOINTMENT_STATUS_BILLED + "%");
        if (!includeCancelled) {
            query.setParameter("cancelledPrefix", AppointmentStatus.APPOINTMENT_STATUS_CANCELLED + "%");
        }
        if (!includeNoShow) {
            query.setParameter("noShowPrefix", AppointmentStatus.APPOINTMENT_STATUS_NO_SHOW + "%");
        }
        return query.getResultList();
    }

    @Override
    public List<Appointment> findByDateAndProvider(Date date, String provider_no) {
        Query query = createQuery("a",
                "a.providerNo = ?1 and a.appointmentDate = ?2 order by a.startTime asc");
        query.setParameter(1, provider_no);
        query.setParameter(2, date);
        return query.getResultList();
    }

    @Override
    public List<Appointment> search_appt(Date startTime, Date endTime, String providerNo) {
        String sql = "SELECT a FROM Appointment a WHERE a.appointmentDate >=?1 and a.appointmentDate <= ?2 " +
        "and a.providerNo = ?3 order by a.appointmentDate,a.startTime,a.endTime";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, startTime);
        query.setParameter(2, endTime);
        query.setParameter(3, providerNo);

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    // search_appt_name
    @Override
    public List<Appointment> search_appt(Date date, String providerNo, Date startTime1, Date startTime2, Date endTime1,
                                         Date endTime2, Date startTime3, Date endTime3, Integer programId) {
        boolean defaultProgram = programId == null || programId == 0;
        String programClause = defaultProgram
                ? "(a.programId is null or a.programId = 0)"
                : "a.programId=?9";
        String sql = "select a from Appointment a where a.appointmentDate = ?1 and a.providerNo = ?2 and " +
        "a.status <>'C' and a.status<>'D' and ((a.startTime >= ?3 and a.startTime<= ?4) or " +
        "(a.endTime>= ?5 and a.endTime<= ?6) or (a.startTime <= ?7 and a.endTime>= ?8) ) and " + programClause;
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, date);
        query.setParameter(2, providerNo);
        query.setParameter(3, startTime1);
        query.setParameter(4, startTime2);
        query.setParameter(5, endTime1);
        query.setParameter(6, endTime2);
        query.setParameter(7, startTime3);
        query.setParameter(8, endTime3);
        if (!defaultProgram) {
            query.setParameter(9, programId);
        }

        List<Appointment> rs = query.getResultList();

        return rs;
    }

    @Override
    public List<Object[]> search_appt_future(Integer demographicNo, Date from, Date to) {
        String baseHql = "SELECT a, p FROM Appointment a, Provider p WHERE a.providerNo = p.providerNo and a.demographicNo = ?1 and a.appointmentDate >= ?2 and a.appointmentDate < ?3 order by a.appointmentDate desc, a.startTime desc";
        StringBuilder sql = new StringBuilder(baseHql);

        Query query = entityManager.createQuery(sql.toString());
        query.setParameter(1, demographicNo);
        query.setParameter(2, from);
        query.setParameter(3, to);

        return query.getResultList();
    }

    @Override
    public List<Object[]> search_appt_past(Integer demographicNo, Date from, Date to) {
        String baseHql = "SELECT a, p FROM Appointment a, Provider p WHERE a.providerNo = p.providerNo and a.demographicNo = ?1 and a.appointmentDate < ?2 and a.appointmentDate > ?3 order by a.appointmentDate desc, a.startTime desc";
        StringBuilder sql = new StringBuilder(baseHql);

        Query query = entityManager.createQuery(sql.toString());
        query.setParameter(1, demographicNo);
        query.setParameter(2, from);
        query.setParameter(3, to);

        return query.getResultList();
    }

    @Override
    public Appointment search_appt_no(String providerNo, Date appointmentDate, Date startTime, Date endTime,
                                      Date createDateTime, String creator, Integer demographicNo) {
        String sql = "select a from Appointment a where a.providerNo=?1 and a.appointmentDate=?2 and a.startTime=?3 and " +
                "a.endTime=?4 and a.createDateTime=?5 and a.creator=?6 and a.demographicNo=?7 order by a.id desc";
        Query query = entityManager.createQuery(sql.toString());
        query.setParameter(1, providerNo);
        query.setParameter(2, appointmentDate);
        query.setParameter(3, startTime);
        query.setParameter(4, endTime);
        query.setParameter(5, createDateTime);
        query.setParameter(6, creator);
        query.setParameter(7, demographicNo);
        query.setMaxResults(1);

        return this.getSingleResultOrNull(query);
    }

    @Override
    public List<Object[]> search_appt_data1(String providerNo, Date appointmentDate, Date startTime, Date endTime,
                                            Date createDateTime, String creator, Integer demographicNo) {
        String sql = "SELECT app, prov FROM Provider prov, Appointment app where app.providerNo = prov.providerNo and app.providerNo=?1 and app.appointmentDate=?2 and app.startTime=?3 and app.endTime=?4 and app.createDateTime=?5 and app.creator=?6 and app.demographicNo=?7 order by app.id desc";
        Query query = entityManager.createQuery(sql);
        query.setMaxResults(1);
        query.setParameter(1, providerNo);
        query.setParameter(2, appointmentDate);
        query.setParameter(3, startTime);
        query.setParameter(4, endTime);
        query.setParameter(5, createDateTime);
        query.setParameter(6, creator);
        query.setParameter(7, demographicNo);

        return query.getResultList();
    }

    @Override
    public List<Object[]> export_appt(Integer demographicNo) {
        String sql = "select app, prov from Appointment app, Provider prov where app.providerNo = prov.providerNo and app.demographicNo = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);

        return query.getResultList();
    }

    @Override
    public List<Appointment> search_otherappt(Date appointmentDate, Date startTime1, Date endTime1, Date startTime2,
                                              Date startTime3) {
        String sql = "SELECT a from Appointment a where a.appointmentDate=?1 and ((a.startTime <= ?2 and a.endTime >= ?3) or (a.startTime > ?4 and a.startTime < ?5) ) order by a.providerNo, a.startTime";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, appointmentDate);
        query.setParameter(2, startTime1);
        query.setParameter(3, endTime1);
        query.setParameter(4, startTime2);
        query.setParameter(5, startTime3);

        return query.getResultList();
    }

    @Override
    public List<Appointment> search_group_day_appt(String myGroup, Integer demographicNo, Date appointmentDate) {
        String sql = "select a  from Appointment a, MyGroup m " +
                "where m.id.providerNo = a.providerNo " +
                "and a.status <> 'C' " +
                "and m.id.myGroupNo = ?1 " +
                "and a.demographicNo = ?2 " +
                "and a.appointmentDate = ?3";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, myGroup);
        query.setParameter(2, demographicNo);
        query.setParameter(3, appointmentDate);

        return query.getResultList();
    }

    @Override
    public Appointment findByDate(Date appointmentDate) {
        Query query = createQuery("a", "a.appointmentDate < ?1 ORDER BY a.appointmentDate DESC");
        query.setMaxResults(1);
        query.setParameter(1, appointmentDate);
        return getSingleResultOrNull(query);
    }

    @Override
    public List<io.github.carlos_emr.carlos.commn.dao.projection.AppointmentProviderRow> findAppointmentAndProviderByAppointmentNo(Integer apptNo) {
        // Provider is annotation-mapped with JavaBean property names; HQL uses providerNo and ohipNo.
        String sql = "SELECT new io.github.carlos_emr.carlos.commn.dao.projection.AppointmentProviderRow(a.location, a.providerNo, p.ohipNo) FROM Appointment a, Provider p WHERE a.providerNo = p.providerNo AND a.id = ?1";
        jakarta.persistence.TypedQuery<io.github.carlos_emr.carlos.commn.dao.projection.AppointmentProviderRow> query =
                entityManager.createQuery(sql, io.github.carlos_emr.carlos.commn.dao.projection.AppointmentProviderRow.class);
        query.setParameter(1, apptNo);
        return query.getResultList();
    }

    @Override
    public List<Appointment> searchappointmentday(String providerNo, Date appointmentDate, Integer programId) {
        return searchAppointmentDaySite(providerNo, appointmentDate, programId, null);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public List<Appointment> searchAppointmentDaySite(String providerNo, Date appointmentDate, Integer programId,
                                                      String selectedSiteId) {
        boolean bySite = selectedSiteId != null && !"none".equalsIgnoreCase(selectedSiteId);
        boolean byProgram = io.github.carlos_emr.CarlosProperties.getInstance().isProgramsEnabled();
        Query query = createQuery("appt",
                "appt.providerNo = :provider AND appt.appointmentDate = :day AND appt.status <> 'D'"
                + (byProgram ? " AND appt.programId = :program" : "")
                + (bySite ? " AND appt.location = :site" : "")
                + " ORDER BY appt.startTime, appt.status DESC");
        query.setParameter("provider", providerNo);
        query.setParameter("day", appointmentDate);
        if (byProgram) query.setParameter("program", programId);
        if (bySite) query.setParameter("site", selectedSiteId);
        return query.getResultList();
    }

    @NativeSql({"demographic", "appointment", "drugs", "provider"})
    @Override
    public List<Object[]> findAppointmentsByDemographicIds(Set<String> demoIds, Date from, Date to) {
        String sql = "" +
                "select " +
                "a.appointment_date, " +
                "concat(pAppt.first_name, ' ', pAppt.last_name), " +
                "concat(pFam.first_name, ' ', pFam.last_name), " +
                "bi.service_code, " +
                "drugs.BN, " +
                "concat(pDrug.first_name,' ',pDrug.last_name), " +
                "a.demographic_no, " +
                "drugs.GN, " +
                "drugs.customName " +
                "from demographic d," +
                "appointment a left outer join drugs " +
                "on drugs.demographic_no = a.demographic_no and drugs.rx_date = a.appointment_date and a.appointment_date >= ?1 and a.appointment_date <= ?2 and a.demographic_no in (?3) "
                +
                " left join provider pDrug on pDrug.provider_no = drugs.provider_no, billing_on_cheader1 bc, billing_on_item bi, provider pAppt, provider pFam where a.appointment_date >= ?1 and a.appointment_date <= ?2 and a.demographic_no = d.demographic_no"
                +
                " and a.provider_no = pAppt.provider_no and d.provider_no = pFam.provider_no and bc.appointment_no = a.appointment_no and bi.ch1_id = bc.id and a.demographic_no in (?3) order by a.demographic_no, a.appointment_date";

        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, from);
        query.setParameter(2, to);
        query.setParameter(3, demoIds);
        return query.getResultList();
    }

    @Override
    public List<Appointment> findByProgramProviderDemographicDate(Integer programId, String providerNo,
                                                                  Integer demographicId, Date updatedAfterThisDateExclusive, int itemsToReturn) {
        Query query = entityManager.createQuery(
                "select x from Appointment x where (x.programId=?1 or x.programId is null or x.programId=0) and x.demographicNo=?2 and x.providerNo=?3 and x.updateDateTime>?4 order by x.updateDateTime, x.id");
        query.setParameter(1, programId);
        query.setParameter(2, demographicId);
        query.setParameter(3, providerNo);
        query.setParameter(4, updatedAfterThisDateExclusive);

        setLimit(query, itemsToReturn);

        List<Appointment> results = query.getResultList();
        return results;
    }

    /**
     * @param programId can be null for all
     */
    @Override
    public List<Integer> findAllDemographicIdByProgramProvider(Integer programId, String providerNo) {
        // SOAP discovery treats both representations of an unassigned program alike.
        String sql = "select distinct x.demographicNo from Appointment x where x.providerNo=?1";
        if (programId != null) {
            sql += programId == 0 ? " and (x.programId=?2 or x.programId is null)" : " and x.programId=?2";
        }
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        if (programId != null)
            query.setParameter(2, programId);

        setDefaultLimit(query);

        List<Integer> rs = query.getResultList();
        return rs;
    }

    @Override
    public List<Appointment> findDemoAppointmentsToday(Integer demographicNo) {
        String sql = "SELECT a FROM Appointment a WHERE a.demographicNo = ?1 AND a.appointmentDate = CURRENT_DATE ORDER BY a.appointmentDate, a.startTime";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);

        @SuppressWarnings("unchecked")
        List<Appointment> results = query.getResultList();

        return results;
    }

    @Override
    public List<Appointment> findDemoAppointmentsOnDate(Integer demographicNo, Date date) {
        String sql = "SELECT a FROM Appointment a WHERE a.demographicNo = ?1 AND a.appointmentDate=?2 ORDER BY a.appointmentDate, a.startTime";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, date);

        @SuppressWarnings("unchecked")
        List<Appointment> results = query.getResultList();

        return results;
    }

    @Override
    public int findProvideAppointmentTodayNum(String provide, String appdate) {
        Date appointDate = UtilDateUtilities.StringToDate(appdate);
        String sql = "SELECT COUNT(a) FROM Appointment a WHERE a.providerNo = ?1 AND a.status != 'C' AND a.status != 'D' AND a.status != 'CS' AND a.appointmentDate= ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, provide);
        query.setParameter(2, appointDate);
        return Integer.parseInt(String.valueOf(query.getSingleResult()));
    }

    @Override
    public int updateApptStatus(String ids, String status) {
        List<Integer> appointmentIds = new ArrayList<>();
        for (String id : ids.split(",")) {
            if (!StringUtils.isNumeric(id)) {
                continue;
            }
            try {
                appointmentIds.add(Integer.valueOf(id));
            } catch (NumberFormatException ignored) {
                // Values outside the appointment INTEGER key space cannot match a row.
            }
        }
        if (appointmentIds.isEmpty()) {
            return 0;
        }
        Query q = entityManager.createQuery("update Appointment set status=:status, "
                + "updateDateTime=greatest(current_timestamp, coalesce(timestampadd(second, 1, updateDateTime), current_timestamp)) "
                + "where id in (:ids)");
        q.setParameter("status", status);
        q.setParameter("ids", appointmentIds);
        return q.executeUpdate();
    }

    @Override
    public List<io.github.carlos_emr.carlos.commn.dao.projection.BillingOnNewReportUnbilledRow>
    findBillingOnNewReportUnbilledRows(String providerNo, String startDate, String endDate) {
        String sql = "select appointment_no, provider_no, appointment_date, start_time, demographic_no, name, reason, location "
                + "from appointment where provider_no=?1 and appointment_date >=?2 and appointment_date<=?3 "
                + "and (BINARY status NOT LIKE 'B%' AND BINARY status NOT LIKE 'C%' AND BINARY status NOT LIKE 'N%') "
                + "and demographic_no != 0 order by appointment_date, start_time";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, providerNo);
        query.setParameter(2, startDate);
        query.setParameter(3, endDate);

        List<io.github.carlos_emr.carlos.commn.dao.projection.BillingOnNewReportUnbilledRow> rows =
                new ArrayList<>();
        for (Object[] r : (List<Object[]>) query.getResultList()) {
            rows.add(new io.github.carlos_emr.carlos.commn.dao.projection.BillingOnNewReportUnbilledRow(
                    value(r[0]), value(r[1]), value(r[2]), value(r[3]),
                    value(r[4]), value(r[5]), value(r[6]), value(r[7])));
        }
        return rows;
    }

    @Override
    public List<Object[]> listAppointmentsByPeriodProvider(Date sDate, Date eDate, List<Integer> providerNos) {
        String sql = "SELECT a.appointment_no, a.provider_no, a.appointment_date, a.start_time, a.demographic_no, a.notes, a.location, "
                +
                "a.resources, a.status,d.last_name, d.first_name, d.phone, d.phone2,  d.email, e1.value as demo_cell, e2.value as reminderPreference, "
                +
                "e3.value as hPhoneExt,  e4.value as wPhoneExt " +
                "FROM appointment a LEFT JOIN demographic d ON a.demographic_no = d.demographic_no " +
                getJoin4LatestDemographicExtValue("demo_cell", 1) +
                getJoin4LatestDemographicExtValue("reminderPreference", 2) +
                getJoin4LatestDemographicExtValue("hPhoneExt", 3) +
                getJoin4LatestDemographicExtValue("wPhoneExt", 4) +
                "WHERE a.provider_no IN (?1) AND a.appointment_date >= ?2 AND a.appointment_date <= ?3";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, providerNos != null && providerNos.size() > 0 ? providerNos : Arrays.asList());
        query.setParameter(2, sDate == null ? new Date(Long.MIN_VALUE) : sDate);
        query.setParameter(3, eDate == null ? new Date(Long.MAX_VALUE) : eDate);
        return query.getResultList();
    }

    private String getJoin4LatestDemographicExtValue(String keyval, int seqNum) {
        StringBuilder sb = new StringBuilder();
        Formatter f = new Formatter(sb, Locale.US);
        f.format("LEFT JOIN demographicExt %1$s ON a.demographic_no = %1$s.demographic_no AND %1$s.key_val = '%3$s' " +
                "AND %1$s.date_time=(SELECT max(%2$s.date_time) from demographicExt %2$s WHERE %2$s.demographic_no=a.demographic_no "
                + "and key_val='%3$s') ", "e" + seqNum, "e1" + seqNum, keyval);
        return sb.toString();
    }

    /*
     * List active providers and their appontments count
     */
    @Override
    public List<Object[]> listProviderAppointmentCounts(Date sDate, Date eDate) {
        String sql = "SELECT a.provider_no, p.first_name, p.last_name, COUNT(a.provider_no) as count " +
                "FROM appointment a JOIN provider p ON a.provider_no=p.provider_no " +
                "WHERE a.appointment_date BETWEEN ?1 AND ?2 AND p.status=1 " +
                "GROUP BY a.provider_no";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, sDate == null ? new Date(Long.MIN_VALUE) : sDate);
        query.setParameter(2, eDate == null ? new Date(Long.MIN_VALUE) : eDate);
        return query.getResultList();
    }

    /**
     * Returns lightweight appointment list DTOs for a provider's day schedule.
     * Uses annotation-mapped Demographic JavaBean property names ({@code d.demographicNo}, {@code d.lastName}, {@code d.firstName}).
     *
     * @param date Date the appointment date to query
     * @param providerNo String the provider number to filter by
     * @return List&lt;AppointmentListItemDTO&gt; ordered by start time ascending; empty if none found
     * @since 2026-04-11
     */
    @Override
    public List<AppointmentListItemDTO> findDayAppointmentDTOs(Date date, String providerNo) {
        // Demographic is annotation-mapped with JavaBean property names; HQL uses demographicNo, lastName, and firstName.
        Query query = entityManager.createQuery("""
                SELECT NEW io.github.carlos_emr.carlos.appointment.dto.AppointmentListItemDTO(
                    a.id, a.providerNo, a.appointmentDate, a.startTime, a.endTime,
                    a.name, a.demographicNo, a.status, a.type, a.reason, a.location,
                    a.notes, a.urgency, a.remarks, a.reasonCode,
                    d.lastName, d.firstName)
                FROM Appointment a
                LEFT JOIN Demographic d ON d.demographicNo = a.demographicNo
                WHERE a.appointmentDate = :date AND a.providerNo = :providerNo
                ORDER BY a.startTime
                """);
        query.setParameter("date", date);
        query.setParameter("providerNo", providerNo);
        return query.getResultList();
    }

    private static String value(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Appointment> findByUpdateDateAndId(Date after, int afterId, int limit) {
        Query query = entityManager.createQuery("select x from Appointment x where "
                + "(x.updateDateTime>?1 or (x.updateDateTime=?1 and x.id>?2)) order by x.updateDateTime, x.id");
        query.setParameter(1, after);
        query.setParameter(2, afterId);
        setLimit(query, limit);
        return query.getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Appointment> findByProgramProviderDemographicDateAndId(Integer programId, String providerNo,
            Integer demographicId, Date after, int afterId, int limit) {
        Query query = entityManager.createQuery("select x from Appointment x where "
                + "(x.programId=?1 or x.programId is null or x.programId=0) and x.demographicNo=?2 and x.providerNo=?3 "
                + "and (x.updateDateTime>?4 or (x.updateDateTime=?4 and x.id>?5)) order by x.updateDateTime, x.id");
        query.setParameter(1, programId);
        query.setParameter(2, demographicId);
        query.setParameter(3, providerNo);
        query.setParameter(4, after);
        query.setParameter(5, afterId);
        setLimit(query, limit);
        return query.getResultList();
    }


    // Keep SQL NULL distinct from the legacy getter’s zero for unresolved programs.
    // The scheduler archives the prior clock values before a native edit. A status-only edit
    // preserves the original convention. Do not return the imported free text or archive fields.
    private static final String VISIT_COLUMNS = """
            select a.id, clinician.providerNo, a.demographicNo, cast(a.appointmentDate as string),
                   cast(a.startTime as string), cast(a.endTime as string),
                   a.status, a.programId, p.facilityId,
            """;

    private static final String VISIT_FROM = """
            from Appointment a join Provider clinician on clinician.providerNo=a.providerNo
            left join Program p on p.id=a.programId
            """;

    private static final String VISIT = VISIT_COLUMNS + """
                   case when a.importedStatus is null then false
                        when exists (select prior.id from AppointmentArchive prior where prior.appointmentNo=a.id
                             and (prior.startTime<>a.startTime or prior.endTime<>a.endTime)) then false
                        else true end
            """ + VISIT_FROM;

    // Historical reads only report start time and status, so skip the archive clock-change check.
    private static final String HISTORY_VISIT = VISIT_COLUMNS + "       false\n" + VISIT_FROM;

    private static final com.fasterxml.jackson.databind.ObjectMapper CDS_JSON =
            new com.fasterxml.jackson.databind.ObjectMapper()
                    .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    @Override
    public List<VisitRow> getProviderDay(String provider, Date day, int limit) {
        if (limit < 1) throw new IllegalArgumentException("Invalid day limit");
        var rows = entityManager.createQuery(VISIT + """
                where a.providerNo=:provider and a.appointmentDate=:day
                  and exists (select d.demographicNo from Demographic d where d.demographicNo=a.demographicNo
                              and (d.patientStatus is null or d.patientStatus<>'DE'))
                order by a.startTime, a.id
                """, VisitRow.class)
                .setParameter("provider", provider).setParameter("day", day)
                .setMaxResults(limit).getResultList();
        return reconcileCdsEndConventions(rows);
    }

    @Override
    public List<VisitRow> getProviderDayPage(String provider, Date day, java.sql.Time afterStart,
                                             Integer afterId, int limit) {
        if (limit < 1 || limit > 250) throw new IllegalArgumentException("Invalid day batch");
        // The projection returns clinic wall time. A JDBC Time binding would shift that
        // clock when hibernate.jdbc.time_zone differs from the JVM zone.
        String cursorClause = afterStart == null || afterId == null ? ""
                : "  and (a.startTime > cast(:afterStart as time) or (a.startTime = cast(:afterStart as time) and a.id > :afterId))\n";
        var query = entityManager.createQuery(VISIT + """
                where a.providerNo=:provider and a.appointmentDate=:day
                  and exists (select d.demographicNo from Demographic d where d.demographicNo=a.demographicNo
                              and (d.patientStatus is null or d.patientStatus<>'DE'))
                """ + cursorClause + """
                order by a.startTime, a.id
                """, VisitRow.class)
                .setParameter("provider", provider).setParameter("day", day);
        if (afterStart != null && afterId != null) {
            query.setParameter("afterStart", afterStart.toString()).setParameter("afterId", afterId);
        }
        return reconcileCdsEndConventions(query.setMaxResults(limit).getResultList());
    }

    @Override
    public VisitRow getProviderVisit(String provider, int patient, int id) {
        var row = entityManager.createQuery(VISIT + """
                where a.providerNo=:provider and a.demographicNo=:patient and a.id=:id
                """, VisitRow.class)
                .setParameter("provider", provider).setParameter("patient", patient).setParameter("id", id)
                .getSingleResultOrNull();
        if (row == null) return null;
        return reconcileCdsEndConventions(List.of(row)).getFirst();
    }

    @Override
    public List<VisitRow> getProviderHistory(int patient, String provider, int facility,
                                                Date from, Date through, int offset, int limit) {
        if (offset < 0 || limit < 1 || limit > 250) throw new IllegalArgumentException("Invalid history batch");
        return entityManager.createQuery(HISTORY_VISIT + """
                where a.demographicNo=:patient and a.providerNo=:provider
                  and a.appointmentDate between :start and :end
                  and (p.facilityId=:facility or p.facilityId is null or p.facilityId<=0)
                order by a.appointmentDate desc, a.startTime desc, a.id desc
                """, VisitRow.class)
                .setParameter("patient", patient).setParameter("provider", provider)
                .setParameter("facility", facility).setParameter("start", from).setParameter("end", through)
                .setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    @Override
    public List<VisitRow> getProviderHistoryPage(int patient, String provider, int facility,
                                                 Date from, Date through, Date beforeDate,
                                                 java.sql.Time beforeStart, Integer beforeId, int limit) {
        if (limit < 1 || limit > 250) throw new IllegalArgumentException("Invalid history batch");
        String cursorClause = beforeDate == null || beforeStart == null || beforeId == null ? ""
                : """
                  and (a.appointmentDate < :beforeDate
                       or (a.appointmentDate = :beforeDate and a.startTime < cast(:beforeStart as time))
                       or (a.appointmentDate = :beforeDate and a.startTime = cast(:beforeStart as time) and a.id < :beforeId))
                """;
        var query = entityManager.createQuery(HISTORY_VISIT + """
                where a.demographicNo=:patient and a.providerNo=:provider
                  and a.appointmentDate between :start and :end
                  and (p.facilityId=:facility or p.facilityId is null or p.facilityId<=0)
                """ + cursorClause + """
                order by a.appointmentDate desc, a.startTime desc, a.id desc
                """, VisitRow.class)
                .setParameter("patient", patient).setParameter("provider", provider)
                .setParameter("facility", facility).setParameter("start", from).setParameter("end", through);
        if (beforeDate != null && beforeStart != null && beforeId != null) {
            query.setParameter("beforeDate", beforeDate)
                    .setParameter("beforeStart", beforeStart.toString())
                    .setParameter("beforeId", beforeId);
        }
        return query.setMaxResults(limit).getResultList();
    }

    /**
     * Aligns {@link VisitRow#exclusiveEnd()} with the CDS import ledger's recorded end-time
     * convention (matching {@code CdsExportAppointmentFieldReconciler}): imported rows written with
     * {@code source.nativeEnd == true} stay inclusive even when {@code importedStatus} is present,
     * while imported rows without {@code nativeEnd} stay exclusive (even when {@code importedStatus}
     * is omitted) until a scheduler clock edit is archived.
     */
    private List<VisitRow> reconcileCdsEndConventions(List<VisitRow> rows) {
        if (rows == null || rows.isEmpty()) return rows;
        // The chart can change after import. Only the immutable appointment ID links a
        // visit to its receipt. Use the generated index before loading any preparation.
        var appointmentIds = new java.util.LinkedHashSet<String>();
        for (VisitRow row : rows) {
            if (row != null && row.id() != null) appointmentIds.add(row.id().toString());
        }
        if (appointmentIds.isEmpty()) return rows;
        List<Object[]> receipts = entityManager.createNativeQuery("""
                SELECT u.target_references, pr.payload
                FROM cds_import_unit u
                LEFT JOIN cds_import_preparation pr ON pr.run_id = u.run_id AND pr.unit_key = u.unit_key
                WHERE u.appointment_target IN (:ids)
                  AND u.category = :category
                  AND u.state IN ('COMMITTED', 'ALREADY_COMPLETE')
                """, Object[].class)
                .setParameter("ids", appointmentIds)
                .setParameter("category", io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory.APPOINTMENTS.wireName())
                .getResultList();
        var nativeEndByAppointment = new HashMap<Integer, Boolean>();
        for (Object[] receipt : receipts) {
            Integer id = appointmentTarget(receipt[0]);
            if (id == null || !appointmentIds.contains(id.toString())) throw invalidTiming();
            boolean nativeEnd = isPreparedNativeEnd(receipt[1]);
            Boolean prior = nativeEndByAppointment.putIfAbsent(id, nativeEnd);
            if (prior != null && prior != nativeEnd) throw invalidTiming();
        }
        if (nativeEndByAppointment.isEmpty()) return rows;
        var checkArchive = new java.util.LinkedHashSet<Integer>();
        for (VisitRow row : rows) {
            if (row != null && row.id() != null && !row.exclusiveEnd()
                    && Boolean.FALSE.equals(nativeEndByAppointment.get(row.id()))) {
                checkArchive.add(row.id());
            }
        }
        var clockEdited = new java.util.HashSet<Integer>();
        if (!checkArchive.isEmpty()) {
            clockEdited.addAll(entityManager.createQuery("""
                    select distinct a.id
                    from Appointment a
                    where a.id in :ids
                      and exists (select prior.id from AppointmentArchive prior
                                  where prior.appointmentNo = a.id
                                    and (prior.startTime <> a.startTime or prior.endTime <> a.endTime))
                    """, Integer.class).setParameter("ids", checkArchive).getResultList());
        }
        var adjusted = new java.util.ArrayList<VisitRow>(rows.size());
        for (VisitRow row : rows) {
            if (row == null || row.id() == null || !nativeEndByAppointment.containsKey(row.id())) {
                adjusted.add(row);
                continue;
            }
            boolean nativeEnd = nativeEndByAppointment.get(row.id());
            boolean exclusive = !nativeEnd && (row.exclusiveEnd() || !clockEdited.contains(row.id()));
            if (exclusive == row.exclusiveEnd()) {
                adjusted.add(row);
            } else {
                adjusted.add(new VisitRow(row.id(), row.provider(), row.patient(), row.date(), row.start(),
                        row.end(), row.status(), row.program(), row.facility(), exclusive));
            }
        }
        return adjusted;
    }

    private static Integer appointmentTarget(Object receipt) {
        var refs = readCdsObject(receipt).path("refs");
        if (!refs.isArray() || refs.isEmpty()) throw invalidTiming();
        for (var ref : refs) {
            // Non-representable imports have a demographic receipt and no appointment.
            if (!"appointment".equals(ref.path("table").asText())) continue;
            int id = ref.path("id").asInt(-1);
            if (id <= 0 || !Integer.toString(id).equals(ref.path("id").asText())) throw invalidTiming();
            return id;
        }
        return null;
    }

    private static com.fasterxml.jackson.databind.JsonNode readCdsObject(Object stored) {
        if (!(stored instanceof String json)) throw invalidTiming();
        try {
            var value = CDS_JSON.readTree(json);
            if (!value.isObject()) throw invalidTiming();
            return value;
        } catch (com.fasterxml.jackson.core.JsonProcessingException malformed) {
            // Do not attach a parser exception containing patient data to the audit path.
            throw invalidTiming();
        }
    }

    private static boolean isPreparedNativeEnd(Object payload) {
        var source = readCdsObject(payload).get("source");
        // Before source restoration was added, all prepared clocks were exclusive.
        if (source == null || source.isNull()) return false;
        var nativeEnd = source.path("nativeEnd");
        if (!nativeEnd.isBoolean()) throw invalidTiming();
        return nativeEnd.booleanValue();
    }

    private static PersistenceException invalidTiming() {
        return new PersistenceException("Cannot determine the CDS appointment end convention");
    }
}
