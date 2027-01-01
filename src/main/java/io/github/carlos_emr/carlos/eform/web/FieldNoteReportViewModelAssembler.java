/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.eform.web;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.service.FieldNoteDateRange;
import io.github.carlos_emr.carlos.commn.service.FieldNoteManager;
import io.github.carlos_emr.carlos.eform.viewmodel.FieldNoteReportViewModel;
import io.github.carlos_emr.carlos.util.StringUtils;

/**
 * Builds immutable page models for the Field Note report summary and resident detail screens.
 *
 * @since 2027-01-01
 */
@Service
public class FieldNoteReportViewModelAssembler {

    private static final Map<String, String> PURPOSES = orderedMap(
            "case.discussion", "Case Discussion",
            "direct.observation", "Direct Observation",
            "chart.review", "Chart Review");

    private static final Map<String, String> ROLE_SKILLS = orderedMap(
            "fm.expert", "FM Expert",
            "knowledge", "Knowledge",
            "comprehensiveness", "Comprehensiveness",
            "communicator", "Communicator",
            "collaborator", "Collaborator",
            "professional", "Professional",
            "advocate", "Advocate",
            "scholar", "Scholar",
            "manager", "Manager");

    private static final Map<String, String> IMPRESSIONS = orderedMap(
            "can.teach", "Can Teach",
            "performs.with.independence", "Performs with Independence",
            "minimal.supervision", "Minimal Supervision",
            "close.supervision", "Close Supervision",
            "supervisor.takeover", "Supervisor Required to Take Over");

    private static final Map<String, String> CLINICAL_DOMAINS = orderedMap(
            "n/a", "N/A",
            "adults", "Adults",
            "care of the elderly", "Care of the Elderly",
            "children and adolescents", "Children and Adolescents",
            "mental health", "Mental Health/Behavioural Science",
            "newborn", "Newborn",
            "obstetrics", "Obstetrics",
            "palliative care", "Palliative Care",
            "vulnerable population", "Vulnerable Population",
            "women's health", "Women's Health");

    /**
     * Assembles the summary report model for {@code fieldnotereport.jsp}.
     *
     * @param manager             FieldNoteManager request-local manager
     * @param requestedStart      raw {@code date_start} parameter (may be {@code null})
     * @param requestedEnd        raw {@code date_end} parameter (may be {@code null})
     * @param canManageFieldNotes whether the caller holds {@code _admin.fieldnote} write rights
     * @return FieldNoteReportViewModel.Report immutable summary page model
     */
    public FieldNoteReportViewModel.Report assembleReport(
            FieldNoteManager manager,
            String requestedStart,
            String requestedEnd,
            boolean canManageFieldNotes) {
        Calendar cal = Calendar.getInstance();
        int year = cal.get(Calendar.YEAR);
        if (cal.get(Calendar.MONTH) < 7) {
            year--;
        }
        String dateStartDefault = year + "-07-01";
        String dateEndDefault = new SimpleDateFormat("yyyy-MM-dd").format(new Date());

        boolean showData = !(requestedStart == null && requestedEnd == null);
        String dateStart = StringUtils.isNullOrEmpty(requestedStart) ? dateStartDefault : requestedStart;
        String dateEnd = StringUtils.isNullOrEmpty(requestedEnd) ? dateEndDefault : requestedEnd;

        Date startDate = null;
        Date endDate = null;
        boolean invalidDate = false;
        try {
            FieldNoteDateRange range = FieldNoteDateRange.parse(dateStart, dateEnd);
            startDate = range.startDate();
            endDate = range.endExclusiveDate();
        } catch (IllegalArgumentException _) {
            invalidDate = true;
        }

        TreeSet<Integer> fieldNoteEforms = manager.getFieldNoteEforms();
        boolean noEformAssigned = fieldNoteEforms == null || fieldNoteEforms.isEmpty();
        List<FieldNoteReportViewModel.SupervisorGroup> supervisorGroups = new ArrayList<>();
        List<FieldNoteReportViewModel.ResidentEntry> residentEntries = new ArrayList<>();
        int totalCount = 0;

        if (showData && !invalidDate) {
            TreeMap<String, String> residentNameList = manager.getResidentNameList(fieldNoteEforms, startDate, endDate);
            TreeMap<String, TreeMap<String, Integer>> supervisorMap = manager.getSupervisorResidentCountList();
            if (supervisorMap != null) {
                for (Map.Entry<String, TreeMap<String, Integer>> supervisorEntry : supervisorMap.entrySet()) {
                    TreeMap<String, Integer> residentCounts = supervisorEntry.getValue();
                    int supervisorTotal = 0;
                    List<FieldNoteReportViewModel.ResidentCount> counts = new ArrayList<>();
                    if (residentCounts != null) {
                        for (Map.Entry<String, Integer> resEntry : residentCounts.entrySet()) {
                            int count = resEntry.getValue() == null ? 0 : resEntry.getValue();
                            supervisorTotal += count;
                            counts.add(new FieldNoteReportViewModel.ResidentCount(resEntry.getKey(), count));
                        }
                    }
                    totalCount += supervisorTotal;
                    supervisorGroups.add(new FieldNoteReportViewModel.SupervisorGroup(
                            supervisorEntry.getKey(), supervisorTotal, counts));
                }
            }
            if (residentNameList != null) {
                for (Map.Entry<String, String> entry : residentNameList.entrySet()) {
                    residentEntries.add(new FieldNoteReportViewModel.ResidentEntry(entry.getValue(), entry.getKey()));
                }
            }
        }

        return new FieldNoteReportViewModel.Report(
                dateStart,
                dateEnd,
                dateStartDefault,
                dateEndDefault,
                showData,
                invalidDate,
                noEformAssigned,
                canManageFieldNotes,
                totalCount,
                supervisorGroups,
                residentEntries,
                new FieldNoteReportViewModel.Settings(
                        dateStartDefault,
                        dateEndDefault,
                        invalidDate,
                        "Invalid Start/End dates"));
    }

    /**
     * Assembles the resident detail or Word download model for {@code fieldnotereportdetail.jsp}.
     *
     * @param manager      FieldNoteManager request-local manager already loaded for {@code residentId}
     * @param residentId   resident provider number
     * @param residentName resident display name (nullable)
     * @param dateStart    inclusive start date string
     * @param dateEnd      inclusive end date string
     * @param download     whether rendering as a downloadable Word document
     * @return FieldNoteReportViewModel.Detail immutable detail page model
     */
    public FieldNoteReportViewModel.Detail assembleDetail(
            FieldNoteManager manager,
            String residentId,
            String residentName,
            String dateStart,
            String dateEnd,
            boolean download) {
        HashMap<Integer, List<EFormValue>> residentValues = manager.getResidentFieldNoteValues(residentId);
        int totalNotes = manager.getTotalNumberOfFieldNotes(residentId);

        List<FieldNoteReportViewModel.LabelCount> purposeCounts = new ArrayList<>();
        for (Map.Entry<String, String> entry : PURPOSES.entrySet()) {
            purposeCounts.add(new FieldNoteReportViewModel.LabelCount(
                    entry.getValue(), manager.countItem(residentValues, entry.getKey())));
        }
        purposeCounts.add(new FieldNoteReportViewModel.LabelCount(
                "MHBS tutorial", manager.countItem(residentValues, "location", "BS tutorial")));

        List<FieldNoteReportViewModel.LabelCount> roleSkillCounts = new ArrayList<>();
        for (Map.Entry<String, String> entry : ROLE_SKILLS.entrySet()) {
            roleSkillCounts.add(new FieldNoteReportViewModel.LabelCount(
                    entry.getValue(), manager.countItem(residentValues, entry.getKey())));
        }

        List<FieldNoteReportViewModel.ImpressionSection> impressions = new ArrayList<>();
        for (Map.Entry<String, String> impressionEntry : IMPRESSIONS.entrySet()) {
            HashMap<Integer, List<EFormValue>> byImpression =
                    manager.filterResidentFieldNoteValues(residentValues, impressionEntry.getKey());
            List<FieldNoteReportViewModel.ClinicalDomainSection> domains = new ArrayList<>();
            if (byImpression != null && !byImpression.isEmpty()) {
                for (Map.Entry<String, String> domainEntry : CLINICAL_DOMAINS.entrySet()) {
                    HashMap<Integer, List<EFormValue>> byDomain = manager.filterResidentFieldNoteValues(
                            byImpression, "clinical_domain", domainEntry.getKey());
                    if (byDomain == null || byDomain.isEmpty()) {
                        continue;
                    }
                    List<FieldNoteReportViewModel.NoteEntry> notes = new ArrayList<>(byDomain.size());
                    for (List<EFormValue> values : byDomain.values()) {
                        String topic = manager.getValues(values,
                                "clinical.topic", "clinical.topic2", "clinical.topic3", "clinical.topic4");
                        String doneWell = manager.getValue(values, "done.well");
                        String workOn = manager.getValue(values, "work.on");
                        String followUp = manager.getValue(values, "follow-up");
                        String apptDate = manager.getValue(values, "dateField");
                        StringBuilder skills = new StringBuilder();
                        for (EFormValue eformValue : values) {
                            String skillLabel = ROLE_SKILLS.get(eformValue.getVarName());
                            if (skillLabel != null) {
                                if (skills.length() > 0) {
                                    skills.append(", ");
                                }
                                skills.append(skillLabel);
                            }
                        }
                        notes.add(new FieldNoteReportViewModel.NoteEntry(
                                topic, skills.toString(), doneWell, workOn, followUp, apptDate));
                    }
                    domains.add(new FieldNoteReportViewModel.ClinicalDomainSection(
                            domainEntry.getValue(), byDomain.size(), notes));
                }
            }
            impressions.add(new FieldNoteReportViewModel.ImpressionSection(
                    impressionEntry.getValue(), byImpression == null ? 0 : byImpression.size(), domains));
        }

        return new FieldNoteReportViewModel.Detail(
                residentName, dateStart, dateEnd, totalNotes, download, purposeCounts, roleSkillCounts, impressions);
    }

    private static Map<String, String> orderedMap(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }
}
