/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.eform.viewmodel;

import java.util.List;

/**
 * Immutable page models for the Field Note report screens
 * ({@code fieldnotereport.jsp} and {@code fieldnotereportdetail.jsp}).
 *
 * @since 2027-01-01
 */
public final class FieldNoteReportViewModel {

    private FieldNoteReportViewModel() {
    }

    /**
     * Summary page model for {@code fieldnotereport.jsp}.
     *
     * @param dateStart           displayed start date
     * @param dateEnd             displayed end date
     * @param dateStartDefault    default academic-year start date
     * @param dateEndDefault      default end date (today)
     * @param showData            whether report tables should be rendered
     * @param invalidDate         whether submitted dates were invalid or reversed
     * @param noEformAssigned     whether no field note eForms are currently configured
     * @param canManageFieldNotes whether the caller holds {@code _admin.fieldnote} write rights
     * @param totalCount          total note count across all supervisors
     * @param supervisors         supervisor/resident count rows
     * @param residents           resident list for View/Download actions
     * @param settings            values passed to the external page script as JSON
     */
    public record Report(
            String dateStart,
            String dateEnd,
            String dateStartDefault,
            String dateEndDefault,
            boolean showData,
            boolean invalidDate,
            boolean noEformAssigned,
            boolean canManageFieldNotes,
            int totalCount,
            List<SupervisorGroup> supervisors,
            List<ResidentEntry> residents,
            Settings settings) {

        public Report {
            dateStart = dateStart == null ? "" : dateStart;
            dateEnd = dateEnd == null ? "" : dateEnd;
            dateStartDefault = dateStartDefault == null ? "" : dateStartDefault;
            dateEndDefault = dateEndDefault == null ? "" : dateEndDefault;
            supervisors = supervisors == null ? List.of() : List.copyOf(supervisors);
            residents = residents == null ? List.of() : List.copyOf(residents);
        }

        public String getDateStart() {
            return dateStart;
        }

        public String getDateEnd() {
            return dateEnd;
        }

        public String getDateStartDefault() {
            return dateStartDefault;
        }

        public String getDateEndDefault() {
            return dateEndDefault;
        }

        public boolean isShowData() {
            return showData;
        }

        public boolean isInvalidDate() {
            return invalidDate;
        }

        public boolean isNoEformAssigned() {
            return noEformAssigned;
        }

        public boolean isCanManageFieldNotes() {
            return canManageFieldNotes;
        }

        public int getTotalCount() {
            return totalCount;
        }

        public List<SupervisorGroup> getSupervisors() {
            return supervisors;
        }

        public List<ResidentEntry> getResidents() {
            return residents;
        }

        public Settings getSettings() {
            return settings;
        }
    }

    /** Client-side settings serialized as JSON for {@code fieldnotereport.js}. */
    public record Settings(
            String dateStartDefault,
            String dateEndDefault,
            boolean invalidDate,
            String invalidDateMessage) {
    }

    /** Supervisor count row with nested resident breakdown. */
    public record SupervisorGroup(String name, int totalCount, List<ResidentCount> residents) {

        public SupervisorGroup {
            name = name == null ? "" : name;
            residents = residents == null ? List.of() : List.copyOf(residents);
        }

        public String getName() {
            return name;
        }

        public int getTotalCount() {
            return totalCount;
        }

        public int getRowSpan() {
            return residents.size();
        }

        public List<ResidentCount> getResidents() {
            return residents;
        }
    }

    /** Single resident count inside a supervisor group. */
    public record ResidentCount(String name, int count) {

        public String getName() {
            return name;
        }

        public int getCount() {
            return count;
        }
    }

    /** Resident entry offering View and Download actions. */
    public record ResidentEntry(String id, String name) {

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }
    }

    /**
     * Detail / Word-download model for {@code fieldnotereportdetail.jsp}.
     *
     * @param residentName display name (defaults to {@code "no name"})
     * @param dateStart    inclusive start date string
     * @param dateEnd      inclusive end date string
     * @param totalNotes   total number of field notes
     * @param download     whether rendering as a downloadable Word document
     * @param purposes     purpose label/count pairs
     * @param roleSkills   role/skill label/count pairs
     * @param impressions  impression sections grouped by clinical domain
     */
    public record Detail(
            String residentName,
            String dateStart,
            String dateEnd,
            int totalNotes,
            boolean download,
            List<LabelCount> purposes,
            List<LabelCount> roleSkills,
            List<ImpressionSection> impressions) {

        public Detail {
            residentName = residentName == null || residentName.isEmpty() ? "no name" : residentName;
            dateStart = dateStart == null ? "" : dateStart;
            dateEnd = dateEnd == null ? "" : dateEnd;
            purposes = purposes == null ? List.of() : List.copyOf(purposes);
            roleSkills = roleSkills == null ? List.of() : List.copyOf(roleSkills);
            impressions = impressions == null ? List.of() : List.copyOf(impressions);
        }

        public String getResidentName() {
            return residentName;
        }

        public String getDateStart() {
            return dateStart;
        }

        public String getDateEnd() {
            return dateEnd;
        }

        public int getTotalNotes() {
            return totalNotes;
        }

        public boolean isDownload() {
            return download;
        }

        public List<LabelCount> getPurposes() {
            return purposes;
        }

        public List<LabelCount> getRoleSkills() {
            return roleSkills;
        }

        public List<ImpressionSection> getImpressions() {
            return impressions;
        }
    }

    /** Single label/count summary row. */
    public record LabelCount(String label, int count) {

        public String getLabel() {
            return label;
        }

        public int getCount() {
            return count;
        }
    }

    /** Impression section grouping clinical domains. */
    public record ImpressionSection(String label, int count, List<ClinicalDomainSection> domains) {

        public ImpressionSection {
            domains = domains == null ? List.of() : List.copyOf(domains);
        }

        public String getLabel() {
            return label;
        }

        public int getCount() {
            return count;
        }

        public boolean isHasNotes() {
            return count > 0;
        }

        public List<ClinicalDomainSection> getDomains() {
            return domains;
        }
    }

    /** Clinical domain group holding individual field note cards. */
    public record ClinicalDomainSection(String label, int count, List<NoteEntry> notes) {

        public ClinicalDomainSection {
            notes = notes == null ? List.of() : List.copyOf(notes);
        }

        public String getLabel() {
            return label;
        }

        public int getCount() {
            return count;
        }

        public List<NoteEntry> getNotes() {
            return notes;
        }
    }

    /** Individual field note entry. */
    public record NoteEntry(
            String topic,
            String roleSkills,
            String doneWell,
            String workOn,
            String followUp,
            String apptDate) {

        public NoteEntry {
            topic = topic == null ? "" : topic;
            roleSkills = roleSkills == null ? "" : roleSkills;
            doneWell = doneWell == null ? "" : doneWell;
            workOn = workOn == null ? "" : workOn;
            followUp = followUp == null ? "" : followUp;
            apptDate = apptDate == null ? "" : apptDate;
        }

        public String getTopic() {
            return topic;
        }

        public String getRoleSkills() {
            return roleSkills;
        }

        public String getDoneWell() {
            return doneWell;
        }

        public String getWorkOn() {
            return workOn;
        }

        public String getFollowUp() {
            return followUp;
        }

        public String getApptDate() {
            return apptDate;
        }

        public boolean isHasRoleSkills() {
            return !roleSkills.isEmpty();
        }

        public boolean isHasDoneWell() {
            return !doneWell.isEmpty();
        }

        public boolean isHasWorkOn() {
            return !workOn.isEmpty();
        }

        public boolean isHasFollowUp() {
            return !followUp.isEmpty();
        }
    }
}
