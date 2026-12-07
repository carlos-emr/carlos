/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.web;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramFacilityScopeResolver;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.ProviderScopeResolver;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FunctionalCentreDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FunctionalCentre;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EncounterUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;

public final class MisReportUIBean {

    private static Logger logger = MiscUtils.getLogger();

    private FunctionalCentreDao functionalCentreDao = (FunctionalCentreDao) SpringUtils.getBean(FunctionalCentreDao.class);
    private AdmissionDao admissionDao = (AdmissionDao) SpringUtils.getBean(AdmissionDao.class);
    private ProgramDao programDao = (ProgramDao) SpringUtils.getBean(ProgramDao.class);
    private ProgramProviderDAO programProviderDAO = SpringUtils.getBean(ProgramProviderDAO.class);
    private DemographicDao demographicDao = (DemographicDao) SpringUtils.getBean(DemographicDao.class);
    private CaseManagementNoteDAO caseManagementNoteDAO = (CaseManagementNoteDAO) SpringUtils.getBean(CaseManagementNoteDAO.class);
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private ProviderDataDao providerDataDao;

    private static int ELDERLY_AGE = 65;

    public static class DataRow {
        public int dataReportId;
        public String dataReportDescription;
        public ArrayList<Integer> dataReportResult = new ArrayList<Integer>();

        private DataRow(int dataReportId, String dataReportDescription, int dataReportResult) {
            this.dataReportId = dataReportId;
            this.dataReportDescription = SafeEncode.forHtml(dataReportDescription);
            this.dataReportResult.add(dataReportResult);
        }
    }

    private LoggedInInfo loggedInInfo = null;
    private Optional<Set<String>> allowedProviders = Optional.empty();
    private final Map<Integer, Boolean> readablePatientCache = new HashMap<>();
    private String reportByDescription = null;
    private GregorianCalendar startDate = null;
    private GregorianCalendar endDate = null;
    private List<Program> selectedPrograms = null;
    private List<Admission> admissions = null;
    private ArrayList<DataRow> dataRows = null;
    private ArrayList<String> headerRow = new ArrayList<String>();

    {
        headerRow.add("Id");
        headerRow.add("Description");
        headerRow.add("Results");
    }

    /**
     * End dates should be treated as inclusive.
     */
    public MisReportUIBean(LoggedInInfo loggedInInfo, String functionalCentreId, GregorianCalendar startDate, GregorianCalendar endDate) {
        Integer currentFacilityId = ProgramFacilityScopeResolver.requireCurrentFacilityId(loggedInInfo);
        this.loggedInInfo = loggedInInfo;
        this.startDate = startDate;
        this.endDate = endDate;
        this.allowedProviders = resolveAllowedProviders(loggedInInfo);

        FunctionalCentre functionalCentre = functionalCentreDao.find(functionalCentreId);
        if (functionalCentre == null) {
            throw new SecurityException("Functional centre not found in current facility");
        }
        reportByDescription = SafeEncode.forHtml(functionalCentre.getAccountId() + ", " + functionalCentre.getDescription());
        Set<Integer> authorizedProgramIds = ProgramFacilityScopeResolver.resolveAuthorizedProgramIds(
                loggedInInfo, programProviderDAO, programDao);
        List<Program> facilityPrograms = programDao.getProgramsByFacilityIdAndFunctionalCentreId(currentFacilityId, functionalCentreId);
        selectedPrograms = new ArrayList<>();
        if (facilityPrograms != null) {
            for (Program program : facilityPrograms) {
                if (ProgramFacilityScopeResolver.isProgramAuthorized(program, currentFacilityId, authorizedProgramIds)) {
                    selectedPrograms.add(program);
                }
            }
        }

        populateAdmissions();
        generateDataRows();
    }

    /**
     * Constructs a facility- and program-domain-scoped MIS report for explicit program IDs.
     * End dates should be treated as inclusive.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context with a current facility
     * @param programIds   String[] selected program IDs
     * @param startDate    GregorianCalendar start date
     * @param endDate      GregorianCalendar end date (exclusive upper bound)
     * @throws SecurityException if any requested program is outside the current facility or caller's program domain
     */
    public MisReportUIBean(LoggedInInfo loggedInInfo, String[] programIds, GregorianCalendar startDate, GregorianCalendar endDate) {
        Integer currentFacilityId = ProgramFacilityScopeResolver.requireCurrentFacilityId(loggedInInfo);
        this.loggedInInfo = loggedInInfo;
        this.startDate = startDate;
        this.endDate = endDate;
        this.allowedProviders = resolveAllowedProviders(loggedInInfo);

        Set<Integer> authorizedProgramIds = ProgramFacilityScopeResolver.resolveAuthorizedProgramIds(
                loggedInInfo, programProviderDAO, programDao);
        selectedPrograms = new ArrayList<Program>();
        StringBuilder programNameList = new StringBuilder();
        if (programIds == null || programIds.length == 0) {
            throw new IllegalArgumentException("At least one program must be selected");
        }
        for (String programIdString : programIds) {
            int programId = Integer.parseInt(programIdString);
            Program program = programDao.getProgram(programId);
            if (!ProgramFacilityScopeResolver.isProgramAuthorized(program, currentFacilityId, authorizedProgramIds)) {
                throw new SecurityException("Program is outside current facility or provider program domain");
            }
            selectedPrograms.add(program);

            if (programNameList.length() > 0) programNameList.append(", ");
            programNameList.append(program.getName());
        }
        reportByDescription = SafeEncode.forHtml(programNameList.toString());

        populateAdmissions();
        generateDataRows();
    }

    /**
     * Legacy constructor without session context. Fails closed so arbitrary program IDs
     * cannot be queried across facilities or outside the caller's program domain.
     *
     * @deprecated Use {@link #MisReportUIBean(LoggedInInfo, String[], GregorianCalendar, GregorianCalendar)}
     */
    @Deprecated
    public MisReportUIBean(String[] programIds, GregorianCalendar startDate, GregorianCalendar endDate) {
        throw new SecurityException("MisReportUIBean requires LoggedInInfo for facility and program scoping");
    }

    private Optional<Set<String>> resolveAllowedProviders(LoggedInInfo actor) {
        return ProviderScopeResolver.resolveAllowedProviderNos(
                securityInfoManager,
                () -> providerDataDao != null ? providerDataDao : SpringUtils.getBean(ProviderDataDao.class),
                actor,
                false,
                IsPropertiesOn::isMultisitesEnable);
    }

    private boolean isDemographicCountable(Demographic demographic) {
        if (demographic == null || demographic.getDemographicNo() == null) {
            return false;
        }
        Integer demoNo = demographic.getDemographicNo();
        return readablePatientCache.computeIfAbsent(demoNo, id ->
                securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, id)
                        && securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, id)
                        && ProviderScopeResolver.isProviderInScope(allowedProviders, demographic.getProviderNo()));
    }


    public ArrayList<String> getHeaderRow() {
        return (headerRow);
    }

    public String getReportByDescription() {
        return (reportByDescription);
    }

    public static String getDateRangeForDisplay(GregorianCalendar startDate, GregorianCalendar endDate) {
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd");
        return (SafeEncode.forHtml(simpleDateFormat.format(startDate.getTime()) + " to " + simpleDateFormat.format(endDate.getTime()) + " (inclusive)"));
    }

    /**
     * The dates an MIS report covers, from the report form's start and end month lists.
     *
     * <p>The lists number months 1 to 12, while {@link GregorianCalendar} counts them from 0.
     * Passing them straight through made every report cover the month after the one chosen
     * (issue #4846), so the conversion lives here, in one tested place.</p>
     *
     * @param start        the first instant of the start month
     * @param endExclusive the first instant of the month after the end month: the end bound the
     *                     report's constructors and queries take
     * @since 2026-10-17
     */
    public record ReportPeriod(GregorianCalendar start, GregorianCalendar endExclusive) {

        /**
         * @param startYear  the year of the first month
         * @param startMonth the first month, 1 = January
         * @param endYear    the year of the last month
         * @param endMonth   the last month, 1 = January; it is included in the period
         * @return the period from the first day of the start month through the last day of the end month
         * @throws IllegalArgumentException when a month is outside 1 to 12
         */
        public static ReportPeriod ofMonths(int startYear, int startMonth, int endYear, int endMonth) {
            GregorianCalendar endExclusive = firstDayOf(endYear, endMonth);
            endExclusive.add(Calendar.MONTH, 1);
            return new ReportPeriod(firstDayOf(startYear, startMonth), endExclusive);
        }

        /** @return the first day of the period, yyyy-MM-dd */
        public String firstDay() {
            return new SimpleDateFormat("yyyy-MM-dd").format(start.getTime());
        }

        /** @return the last day of the period (the end month's last day), yyyy-MM-dd */
        public String lastDay() {
            GregorianCalendar lastDay = (GregorianCalendar) endExclusive.clone();
            lastDay.add(Calendar.DAY_OF_MONTH, -1);
            return new SimpleDateFormat("yyyy-MM-dd").format(lastDay.getTime());
        }

        private static GregorianCalendar firstDayOf(int year, int month) {
            if (month < 1 || month > 12) {
                throw new IllegalArgumentException("month must be 1 to 12");
            }
            return new GregorianCalendar(year, month - 1, 1);
        }
    }

    private void populateAdmissions() {

        admissions = new ArrayList<Admission>();

        for (Program program : selectedPrograms) {
            List<Admission> programAdmissions = admissionDao.getAdmissionsByProgramAndDate(program.getId(), startDate.getTime(), endDate.getTime());

            logger.debug("corresponding mis admissions count:" + admissions.size());

            for (Admission admission : programAdmissions) {
                admissions.add(admission);
                logger.debug("valid mis admission, id=" + admission.getId());
            }
        }
    }

    public void generateDataRows() {
        dataRows = new ArrayList<DataRow>();


        dataRows.add(getFaceToFace());
        dataRows.add(getPhone());
        dataRows.add(getIndividualsSeen());
        dataRows.add(getTotalIndividualsServed());
    }

    public ArrayList<DataRow> getDataRows() {
        return (dataRows);
    }






    private DataRow getFaceToFace() {
        int visitsCount = 0;

        // count face to face notes in the system pertaining to the allowed programs during that time frame.
        for (Program program : selectedPrograms) {
            visitsCount = visitsCount + countFaceToFaceNotesInProgram(program);
        }

        return (new DataRow(4502440, "Visits Face to Face (must have client record)", visitsCount));
    }

    private int countFaceToFaceNotesInProgram(Program program) {
        List<CaseManagementNote> notes = caseManagementNoteDAO.getCaseManagementNoteByProgramIdAndObservationDate(program.getId(), startDate.getTime(), endDate.getTime());

        int count = 0;

        for (CaseManagementNote note : notes) {
            if (EncounterUtil.EncounterType.FACE_TO_FACE_WITH_CLIENT.getOldDbValue().equals(note.getEncounter_type())) {
                // as per request/requirements only count individuals with a client record.
                // I know, this doesn't entirely make sense as a note must have a client record...
                Demographic demographic = demographicDao.getDemographic(note.getDemographic_no());
                if (isDemographicCountable(demographic)) count++;
            }
        }

        return (count);
    }

    private DataRow getPhone() {
        int visitsCount = 0;

        // count phone notes in the system pertaining to the allowed programs during that time frame.
        for (Program program : selectedPrograms) {
            visitsCount = visitsCount + countPhoneNotesInProgram(program);
        }

        return (new DataRow(4512440, "Visits - Telephone (named and unique anonymous)", visitsCount));
    }

    private int countPhoneNotesInProgram(Program program) {
        List<CaseManagementNote> notes = caseManagementNoteDAO.getCaseManagementNoteByProgramIdAndObservationDate(program.getId(), startDate.getTime(), endDate.getTime());

        int count = 0;

        for (CaseManagementNote note : notes) {
            if (EncounterUtil.EncounterType.TELEPHONE_WITH_CLIENT.getOldDbValue().equals(note.getEncounter_type())) {
                // as per request/requirements only count individuals who are named or are unique anonymous
                Demographic demographic = demographicDao.getDemographic(note.getDemographic_no());
                if (isDemographicCountable(demographic)) {
                    if (demographic.getAnonymous() == null || Demographic.UNIQUE_ANONYMOUS.equals(demographic.getAnonymous()))
                        count++;
                }
            }
        }

        return (count);
    }

    private DataRow getIndividualsSeen() {
        HashSet<Integer> individuals = new HashSet<Integer>();

        // count face to face individuals in the system pertaining to the allowed programs during that time frame.
        for (Program program : selectedPrograms) {
            addIndividualsSeenInProgram(individuals, program);
        }

        return (new DataRow(4526000, "Service Recipients Seen, (anonymous or no client record, excluding unique anonymous)", individuals.size()));
    }

    private void addIndividualsSeenInProgram(HashSet<Integer> individuals, Program program) {
        List<CaseManagementNote> notes = caseManagementNoteDAO.getCaseManagementNoteByProgramIdAndObservationDate(program.getId(), startDate.getTime(), endDate.getTime());

        for (CaseManagementNote note : notes) {
            if (EncounterUtil.EncounterType.FACE_TO_FACE_WITH_CLIENT.getOldDbValue().equals(note.getEncounter_type())) {
                // as per request/requirements only count individuals who are anonymous or have no client record, excluding unique_anonymous
                // sorry can only count people who have demographic records.
                Demographic demographic = demographicDao.getDemographic(note.getDemographic_no());
                if (isDemographicCountable(demographic) && Demographic.ANONYMOUS.equals(demographic.getAnonymous()))
                    individuals.add(demographic.getDemographicNo());
            }
        }
    }

    private DataRow getTotalIndividualsServed() {
        HashSet<Integer> individuals = new HashSet<Integer>();

        // count individuals in the system pertaining to the allowed programs during that time frame.
        for (Program program : selectedPrograms) {
            addIndividualsServedInProgram(individuals, program);
        }

        return (new DataRow(4552440, "Individuals Served, (total clients)", individuals.size()));
    }

    private void addIndividualsServedInProgram(HashSet<Integer> individuals, Program program) {
        List<CaseManagementNote> notes = caseManagementNoteDAO.getCaseManagementNoteByProgramIdAndObservationDate(program.getId(), startDate.getTime(), endDate.getTime());

        for (CaseManagementNote note : notes) {
            Demographic demographic = demographicDao.getDemographic(note.getDemographic_no());
            if (isDemographicCountable(demographic)) individuals.add(demographic.getDemographicNo());
        }
    }

    /**
     * Generates split per-program MIS reports after verifying every requested program belongs to
     * the caller's current facility and program domain.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param programIds   String[] requested program IDs
     * @param startDate    GregorianCalendar start date
     * @param endDate      GregorianCalendar end date (exclusive upper bound)
     * @return MisReportUIBean combined split report
     * @throws SecurityException if any requested program is outside the current facility or program domain
     */
    public static MisReportUIBean getSplitProgramReports(LoggedInInfo loggedInInfo, String[] programIds, GregorianCalendar startDate, GregorianCalendar endDate) {
        ProgramFacilityScopeResolver.requireCurrentFacilityId(loggedInInfo);
        if (programIds == null || programIds.length == 0) {
            throw new IllegalArgumentException("At least one program must be selected");
        }
        ArrayList<MisReportUIBean> misReportBeans = new ArrayList<MisReportUIBean>();
        StringBuilder description = new StringBuilder();
        MisReportUIBean tempMisReportBean = null;

        ArrayList<String> headerRow = new ArrayList<String>();
        headerRow.add("Id");
        headerRow.add("Description");

        for (String programIdString : programIds) {
            tempMisReportBean = new MisReportUIBean(loggedInInfo, new String[]{programIdString}, startDate, endDate);

            if (description.length() > 0) description.append(", ");
            description.append(tempMisReportBean.getReportByDescription());

            headerRow.add(tempMisReportBean.getReportByDescription());

            misReportBeans.add(tempMisReportBean);
        }

        tempMisReportBean.reportByDescription = description.toString();
        tempMisReportBean.dataRows = combineDataSet(misReportBeans);
        tempMisReportBean.headerRow = headerRow;
        return (tempMisReportBean);
    }

    /**
     * Legacy split-report helper without session context. Fails closed to prevent cross-facility access.
     *
     * @deprecated Use {@link #getSplitProgramReports(LoggedInInfo, String[], GregorianCalendar, GregorianCalendar)}
     */
    @Deprecated
    public static MisReportUIBean getSplitProgramReports(String[] programIds, GregorianCalendar startDate, GregorianCalendar endDate) {
        throw new SecurityException("MisReportUIBean requires LoggedInInfo for facility and program scoping");
    }

    private static ArrayList<DataRow> combineDataSet(ArrayList<MisReportUIBean> misReportBeans) {
        ArrayList<DataRow> combinedData = new ArrayList<DataRow>();

        combineDataIds(combinedData, misReportBeans);
        combineDataResults(combinedData, misReportBeans);

        return (combinedData);
    }

    private static void combineDataIds(ArrayList<DataRow> combinedData, ArrayList<MisReportUIBean> misReportBeans) {
        for (MisReportUIBean misReportUIBean : misReportBeans) combineDataIds(combinedData, misReportUIBean);
    }

    private static void combineDataIds(ArrayList<DataRow> combinedData, MisReportUIBean misReportUIBean) {
        for (DataRow beanRow : misReportUIBean.getDataRows()) {
            DataRow dataRow = getDataRowFromId(combinedData, beanRow.dataReportId);
            if (dataRow == null) combinedData.add(new DataRow(beanRow.dataReportId, beanRow.dataReportDescription, 0));
        }
    }

    private static DataRow getDataRowFromId(ArrayList<DataRow> combinedData, int dataReportId) {
        for (DataRow dataRow : combinedData) {
            if (dataRow.dataReportId == dataReportId) return (dataRow);
        }

        return (null);
    }

    private static void combineDataResults(ArrayList<DataRow> combinedData, ArrayList<MisReportUIBean> misReportBeans) {
        for (DataRow dataRow : combinedData) {
            combineDataResultsFromBeans(dataRow, misReportBeans);
        }
    }

    private static void combineDataResultsFromBeans(DataRow combinedDataRow, ArrayList<MisReportUIBean> misReportBeans) {
        ArrayList<Integer> tempResults = new ArrayList<Integer>();

        for (MisReportUIBean reportBean : misReportBeans) {
            tempResults.add(getDataResultsFromArrayRows(reportBean.getDataRows(), combinedDataRow.dataReportId));
        }

        combinedDataRow.dataReportResult = tempResults;
    }

    private static Integer getDataResultsFromArrayRows(ArrayList<DataRow> dataRows, int dataReportId) {
        DataRow tempDataRow = getDataRowFromId(dataRows, dataReportId);
        if (tempDataRow == null) return (null);
        else return (tempDataRow.dataReportResult.get(0));

    }

}
