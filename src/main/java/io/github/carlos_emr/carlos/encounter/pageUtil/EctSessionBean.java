/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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


package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EChart;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.service.MessageEncounterService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.encounter.oscarConsultation.data.EctConProviderData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

@Deprecated
public class EctSessionBean implements java.io.Serializable {
    //data passed from the oscar appointment screen these members are constant for the duration of
    // a session
    public Date currentDate;
    public String eChartId;
    public Date eChartTimeStamp;
    public String providerNo;
    public String userName;
    public String demographicNo;
    public String appointmentNo;
    public String curProviderNo;
    public String reason;
    public String reasonCode;
    public String encType;
    public String appointmentDate;
    public String startTime;
    public String status;
    public String date;
    public String check;
    public String patientFirstName;
    public String patientLastName;
    public String patientSex;
    public String patientAge;
    public String familyDoctorNo;
    public String monthOfBirth;
    public String yearOfBirth;
    public String dateOfBirth;
    public String address;
    public String city;
    public String postal;
    public String phone;
    public String roster;
    public String team = null;
    public String consultationRequestId = null;
    public String currentTeam = null;
    public String socialHistory;
    public String familyHistory;
    public String medicalHistory;
    public String ongoingConcerns;
    public String reminders;
    public String encounter;
    public String subject;
    public String template = "";
    public String oscarMsgID;
    public String oscarMsg = "";
    public ArrayList<String> templateNames;
    public ArrayList<String> measurementGroupNames;
    public String source;

    public void resetAll() {
        eChartTimeStamp = null;
        eChartId = "";
        patientLastName = "";
        patientFirstName = "";
        yearOfBirth = "";
        monthOfBirth = "";
        dateOfBirth = "";
        patientSex = "";
        patientAge = "";
        familyDoctorNo = "";
        socialHistory = "";
        familyHistory = "";
        medicalHistory = "";
        ongoingConcerns = "";
        reminders = "";
        encounter = "";
        subject = "";
        address = "";
        city = "";
        postal = "";
        phone = "";
        roster = "";
        template = "";
        oscarMsg = "";
    }

    /**
     * sets up the encounter page as befits entrance into the encounter module from the oscar
     * appointment scheduling screen
     */
    public void setUpEncounterPage(LoggedInInfo loggedInInfo) {
        resetAll();
        requireRecordAccess(loggedInInfo, demographicNo);

        // Legacy CAISI editors consume the same explicit, patient-linked handoff as modern
        // charts. Authorize before loading clinical rows: a numeric message ID is not access
        // to its body, and an old bean's message must never survive a refused or absent handoff.
        if (oscarMsgID != null && !oscarMsgID.isBlank()) {
            if (!oscarMsgID.matches("[0-9]{1,10}") || Integer.parseInt(oscarMsgID) <= 0) {
                throw new IllegalArgumentException("Invalid encounter message ID");
            }
            int patient = Integer.parseInt(demographicNo);
            if (patient <= 0) throw new IllegalArgumentException("Invalid encounter patient");
            oscarMsg = SpringUtils.getBean(MessageEncounterService.class)
                    .load(loggedInInfo, Integer.parseInt(oscarMsgID), patient);
        }

        templateNames = new ArrayList<String>();
        measurementGroupNames = new ArrayList<String>();

        //This block gets the patient age and
        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        Demographic d = demographicManager.getDemographic(loggedInInfo, demographicNo);

        patientLastName = d.getLastName();
        patientFirstName = d.getFirstName();
        address = d.getAddress();
        city = d.getCity();
        postal = d.getPostal();
        phone = d.getPhone();
        familyDoctorNo = d.getProviderNo();
        yearOfBirth = d.getYearOfBirth();
        monthOfBirth = d.getMonthOfBirth();
        dateOfBirth = d.getDateOfBirth();
        roster = d.getRosterStatus();
        patientSex = d.getSex();

        // Normalize birth date fields - set to "0" if null, empty, or "null" string
        yearOfBirth = (StringUtils.empty(yearOfBirth) || "null".equals(yearOfBirth)) ? "0" : yearOfBirth;
        monthOfBirth = (StringUtils.empty(monthOfBirth) || "null".equals(monthOfBirth)) ? "0" : monthOfBirth;
        dateOfBirth = (StringUtils.empty(dateOfBirth) || "null".equals(dateOfBirth)) ? "0" : dateOfBirth;

        if (StringUtils.filled(yearOfBirth) && !"0".equals(yearOfBirth)) {
            patientAge = UtilDateUtilities
                    .calcAge(UtilDateUtilities.calcDate(yearOfBirth, monthOfBirth, dateOfBirth));
        }

        EncounterTemplateDao ectDao = SpringUtils.getBean(EncounterTemplateDao.class);
        for (EncounterTemplate ect : ectDao.findAll()) {
            templateNames.add(ect.getEncounterTemplateName());
        }

        MeasurementGroupStyleDao mgsDao = SpringUtils.getBean(MeasurementGroupStyleDao.class);
        for (MeasurementGroupStyle mgs : mgsDao.findAll()) {
            measurementGroupNames.add(mgs.getGroupName());
        }

        CarlosProperties properties = CarlosProperties.getInstance();
        if (!Boolean.parseBoolean(properties.getProperty("AbandonOldChart", "false"))) {
            EChartDao ecDao = SpringUtils.getBean(EChartDao.class);
            List<EChart> ecs = ecDao.getChartsForDemographic(ConversionUtils.fromIntString(demographicNo));
            if (!ecs.isEmpty()) {
                EChart ec = ecs.get(0);
                eChartId = ec.getId().toString();
                eChartTimeStamp = ec.getTimestamp();
                socialHistory = ec.getSocialHistory();
                familyHistory = ec.getFamilyHistory();
                medicalHistory = ec.getMedicalHistory();
                ongoingConcerns = ec.getOngoingConcerns();
                reminders = ec.getReminders();
                encounter = ec.getEncounter();
                subject = ec.getSubject();
            } else {
                eChartTimeStamp = null;
                socialHistory = "";
                familyHistory = "";
                medicalHistory = "";
                ongoingConcerns = "";
                reminders = "";
                encounter = "";
                subject = "";
            }
        }

    }

    /**
     * Sets up this bean to print one retained historical revision of one patient's legacy chart.
     * Callers print a request-owned bean for the patient their request names, never the login-wide session bean
     * (issue #4673).
     *
     * @param loggedInInfo the user printing; reading the patient record checks {@code _demographic} read
     * @param echartid the revision to print; a missing, unknown or other patient's revision prints only
     *                 the patient's header
     * @param demographicNo the printed patient
     */
    public void setUpEncounterPage(LoggedInInfo loggedInInfo, String echartid, String demographicNo) {
        resetAll();
        requireRecordAccess(loggedInInfo, demographicNo);

        // Modern chart policy retires legacy editing, not access to retained clinical history.
        // This explicit revision path is read-only and verifies ownership before copying fields.
        int revisionId = ConversionUtils.fromIntString(echartid);
        if (revisionId > 0) {
            EChartDao ecDao = SpringUtils.getBean(EChartDao.class);
            EChart ec = ecDao.find(revisionId);
            if (ec != null && ec.getDemographicNo() != ConversionUtils.fromIntString(demographicNo)) {
                ec = null;
            }

            if (ec != null) {
                eChartId = ec.getId().toString();
                eChartTimeStamp = ec.getTimestamp();
                socialHistory = ec.getSocialHistory();
                familyHistory = ec.getFamilyHistory();
                medicalHistory = ec.getMedicalHistory();
                ongoingConcerns = ec.getOngoingConcerns();
                reminders = ec.getReminders();
                encounter = ec.getEncounter();
                subject = ec.getSubject();
            }
        }

        DemographicManager demogaphicManager = SpringUtils.getBean(DemographicManager.class);
        Demographic demo = demogaphicManager.getDemographic(loggedInInfo, demographicNo);
        if (demo != null) {
            patientLastName = demo.getLastName();
            patientFirstName = demo.getFirstName();
            address = demo.getAddress();
            city = demo.getCity();
            postal = demo.getPostal();
            phone = demo.getPhone();
            familyDoctorNo = demo.getProviderNo();
            yearOfBirth = demo.getYearOfBirth();
            monthOfBirth = demo.getMonthOfBirth();
            dateOfBirth = demo.getDateOfBirth();
            roster = demo.getRosterStatus();
            patientSex = demo.getSex();
            if ("null".equals(yearOfBirth)) {
                yearOfBirth = "0";
            }
            if ("null".equals(monthOfBirth)) {
                monthOfBirth = "0";
            }
            if ("null".equals(dateOfBirth)) {
                dateOfBirth = "0";
            }
        }
        patientAge = UtilDateUtilities
                .calcAge(UtilDateUtilities.calcDate(yearOfBirth, monthOfBirth, dateOfBirth));
    }

    /** Record exclusions apply before either the entry or print bean loads clinical rows. */
    private static void requireRecordAccess(LoggedInInfo loggedInInfo, String patient) {
        int patientNo = Integer.parseInt(patient);
        if (patientNo <= 0) throw new IllegalArgumentException("Invalid encounter patient");
        if (loggedInInfo == null || !SpringUtils.getBean(SecurityInfoManager.class)
                .isAllowedAccessToPatientRecord(loggedInInfo, patientNo)) {
            throw new SecurityException("Patient record access denied");
        }
    }

    public String getTeam() {
        if (team == null) {
            EctConProviderData providerData = new EctConProviderData(SpringUtils.getBean(ProviderDao.class));
            team = providerData.getTeam(providerNo);
        }
        return team;
    }

    public void setDemographicNo(String str) {
        demographicNo = str;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public String getCurProviderNo() {
        return curProviderNo;
    }

    public void setConsultationRequestId(String str) {
        consultationRequestId = str;
    }

    public String getConsultationRequestId() {
        return consultationRequestId;
    }

    public void unsetConsultationRequestId() {
        consultationRequestId = null;
    }

    public String getCurrentTeam() {
        if (currentTeam == null) {
            currentTeam = new String();
        }
        return currentTeam;
    }

    public void setCurrentTeam(String str) {
        currentTeam = str;
    }

    public void unsetCurrentTeam() {
        currentTeam = null;
    }

    public boolean isCurrentTeam() {
        boolean retval = true;
        if (currentTeam == null) {
            retval = false;
        }
        return retval;
    }

    public boolean isValid() {
        return demographicNo.length() > 0 && providerNo != null && providerNo.length() > 0;
    }

    public String getPatientLastName() {
        return patientLastName;
    }

    public String getPatientFirstName() {
        return patientFirstName;
    }

    public String getPatientSex() {
        return patientSex;
    }

    public String getPatientAge() {
        return patientAge;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public String getUserName() {
        return userName;
    }

    public String getAppointmentNo() {
        return appointmentNo;
    }

    public String getReason() {
        return reason;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public String getAppointmentDate() {
        return appointmentDate;
    }

    public String getStartTime() {
        return startTime;
    }

    public String getStatus() {
        return status;
    }

    public String getFamilyDoctorNo() {
        return familyDoctorNo;
    }

    public String getYearOfBirth() {
        return yearOfBirth;
    }

    public String getMonthOfBirth() {
        return monthOfBirth;
    }

    public String getDateOfBirth() {
        return dateOfBirth;
    }

    public String getSocialHistory() {
        return socialHistory;
    }

    public String getFamilyHistory() {
        return familyHistory;
    }

    public String getMedicalHistory() {
        return medicalHistory;
    }

    public String getOngoingConcerns() {
        return ongoingConcerns;
    }

    public String getReminders() {
        return reminders;
    }

    public String getEncounter() {
        return encounter;
    }

    public String getSubject() {
        return subject;
    }

    public String getOscarMsg() {
        return oscarMsg;
    }

    public List<String> getTemplateNames() {
        return templateNames;
    }

    public Date getCurrentDate() {
        return currentDate;
    }

    public Date getEChartTimeStamp() {
        return eChartTimeStamp;
    }

    public String getSource() {
        return source;
    }

    public String getEChartId() {
        return eChartId;
    }

}
