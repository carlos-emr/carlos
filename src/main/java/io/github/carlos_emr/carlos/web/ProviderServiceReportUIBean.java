/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.web;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO.EncounterCounts;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.util.DateUtils;

public class ProviderServiceReportUIBean {

    /** Maximum inclusive month span accepted per provider service report export (5 years). */
    public static final int MAX_MONTH_SPAN = 60;

    private static Logger logger = MiscUtils.getLogger();

    private final ProgramDao programDao;
    private final SecRoleDao secRoleDao;
    private final CaseManagementNoteDAO caseManagementNoteDAO;

    private Date startDate = null;
    private Date endDate = null;
    private SimpleDateFormat dateFormatter = new SimpleDateFormat("yyyy-MM", Locale.ROOT);

    /**
     * Creates a provider service report bean for the requested month range.
     *
     * @param startDate             Date inclusive start month
     * @param endDate               Date inclusive end month
     * @param programDao            ProgramDao used to load active programs
     * @param secRoleDao            SecRoleDao used to locate the doctor role
     * @param caseManagementNoteDAO CaseManagementNoteDAO used to count encounters
     */
    public ProviderServiceReportUIBean(Date startDate, Date endDate,
            ProgramDao programDao, SecRoleDao secRoleDao, CaseManagementNoteDAO caseManagementNoteDAO) {
        validateDateRange(startDate, endDate);
        this.startDate = startDate;
        this.endDate = endDate;
        this.programDao = programDao;
        this.secRoleDao = secRoleDao;
        this.caseManagementNoteDAO = caseManagementNoteDAO;
    }

    /**
     * Validates that the report date range is non-null, non-reversed, and does not exceed
     * {@link #MAX_MONTH_SPAN} inclusive months.
     *
     * @param startDate Date inclusive start month
     * @param endDate   Date inclusive end month
     * @throws IllegalArgumentException if either date is null, reversed, or exceeds {@link #MAX_MONTH_SPAN}
     */
    public static void validateDateRange(Date startDate, Date endDate) {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("Start and end dates are required");
        }
        if (startDate.after(endDate)) {
            throw new IllegalArgumentException("Start date must not be after end date");
        }
        ZoneId zone = ZoneId.systemDefault();
        YearMonth startYm = YearMonth.from(LocalDate.ofInstant(Instant.ofEpochMilli(startDate.getTime()), zone));
        YearMonth endYm = YearMonth.from(LocalDate.ofInstant(Instant.ofEpochMilli(endDate.getTime()), zone));
        long inclusiveMonths = ChronoUnit.MONTHS.between(startYm, endYm) + 1L;
        if (inclusiveMonths < 1L || inclusiveMonths > MAX_MONTH_SPAN) {
            throw new IllegalArgumentException("Report range cannot exceed " + MAX_MONTH_SPAN + " months");
        }
    }

    /** Quotes a report label as text so spreadsheet programs cannot evaluate saved names as formulas. */
    public static String csvLabel(String value) {
        if (value == null) return "";
        String first = value.stripLeading();
        if (!first.isEmpty() && "=+-@".indexOf(first.charAt(0)) >= 0) value = "'" + value;
        return org.apache.commons.text.StringEscapeUtils.escapeCsv(value);
    }

    public static class DataRow {
        public String programName = null;
        public String programType = null;
        public String date = null;
        public EncounterCounts encounterCounts = null;
    }

    public List<DataRow> getDataRows() {
        Calendar startCal = Calendar.getInstance();
        startCal.setTimeInMillis(startDate.getTime());
        DateUtils.setToBeginningOfMonth(startCal);

        Calendar endCal = Calendar.getInstance();
        endCal.setTimeInMillis(endDate.getTime());
        endCal.add(Calendar.MONTH, 1);
        DateUtils.setToBeginningOfMonth(endCal);

        List<Program> activePrograms = programDao.getAllActivePrograms();
        SecRole doctorRole = null;
        for (SecRole role : secRoleDao.findAll())
            if ("doctor".equals(role.getName()))
                doctorRole = role;
        if (doctorRole == null) {
            logger.error("Error, no caisi role named 'doctor' found in database.");
            return (null);
        }

        ArrayList<DataRow> results = new ArrayList<DataRow>();

        for (Program program : activePrograms) {
            // The report covers active bed and service programs.
            if (!Program.SERVICE_TYPE.equals(program.getType()) && !"Bed".equals(program.getType()))
                continue;

            results.addAll(getProgramNumbers(startCal, endCal, doctorRole, program));
        }

        results.addAll(getEntireAgencyNumbers(startCal, endCal, doctorRole));

        return (results);
    }

    private Collection<? extends DataRow> getEntireAgencyNumbers(Calendar startCal, Calendar endCal,
                                                                 SecRole doctorRole) {
        ArrayList<DataRow> results = new ArrayList<DataRow>();

        Calendar tempStart = (Calendar) startCal.clone();
        while (tempStart.compareTo(endCal) < 0) {
            Calendar tempEnd = (Calendar) tempStart.clone();
            tempEnd.add(Calendar.MONTH, 1);

            DataRow dataRow = new DataRow();
            dataRow.programName = "all programs";
            dataRow.programType = "all program types";
            dataRow.date = dateFormatter.format(tempStart.getTime());
            dataRow.encounterCounts = caseManagementNoteDAO.getDemographicEncounterCountsByProgramAndRoleId(null,
                    doctorRole.getId().intValue(),
                    tempStart.getTime(), tempEnd.getTime());

            results.add(dataRow);

            tempStart.add(Calendar.MONTH, 1);
        }

        DataRow dataRow = new DataRow();
        dataRow.programName = "all programs";
        dataRow.programType = "all program types";
        dataRow.date = dateFormatter.format(startCal.getTime()) + " to " + dateFormatter.format(endDate);
        dataRow.encounterCounts = caseManagementNoteDAO.getDemographicEncounterCountsByProgramAndRoleId(null,
                doctorRole.getId().intValue(), startCal.getTime(),
                endCal.getTime());

        results.add(dataRow);

        return (results);
    }

    private ArrayList<DataRow> getProgramNumbers(Calendar startCal, Calendar endCal, SecRole doctorRole,
                                                 Program program) {
        ArrayList<DataRow> results = new ArrayList<DataRow>();

        Calendar tempStart = (Calendar) startCal.clone();
        while (tempStart.compareTo(endCal) < 0) {
            Calendar tempEnd = (Calendar) tempStart.clone();
            tempEnd.add(Calendar.MONTH, 1);

            DataRow dataRow = new DataRow();
            dataRow.programName = program.getName();
            dataRow.programType = program.getType();
            dataRow.date = dateFormatter.format(tempStart.getTime());
            dataRow.encounterCounts = caseManagementNoteDAO.getDemographicEncounterCountsByProgramAndRoleId(
                    program.getId(), doctorRole.getId().intValue(),
                    tempStart.getTime(), tempEnd.getTime());

            results.add(dataRow);

            tempStart.add(Calendar.MONTH, 1);
        }

        DataRow dataRow = new DataRow();
        dataRow.programName = program.getName();
        dataRow.programType = program.getType();
        dataRow.date = dateFormatter.format(startCal.getTime()) + " to " + dateFormatter.format(endDate);
        dataRow.encounterCounts = caseManagementNoteDAO.getDemographicEncounterCountsByProgramAndRoleId(
                program.getId(),
                doctorRole.getId().intValue(), startCal.getTime(),
                endCal.getTime());

        results.add(dataRow);

        return (results);
    }
}
