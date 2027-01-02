/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp
 * and antenatalplannerprint.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decision;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import jakarta.servlet.ServletContext;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.AntenatalReportDao;
import io.github.carlos_emr.carlos.commn.dao.DesapriskDao;
import io.github.carlos_emr.carlos.commn.model.Desaprisk;

/**
 * Builds {@link AntenatalPlannerViewModel} instances for the antenatal planner screen and print view.
 *
 * @since 2027-01-01
 */
@Service
public class AntenatalPlannerViewModelAssembler {

    private static final String RISK_PARSE_ERROR = "Error: unable to find/parse the risks xml file";

    private final AntenatalReportDao reportDao;
    private final DesapriskDao planDao;

    /**
     * Creates an assembler backed by the antenatal report and saved risk-plan DAOs.
     *
     * @param reportDao AntenatalReportDao used to load the antenatal record row
     * @param planDao   DesapriskDao used to load the last saved antenatal plan
     */
    public AntenatalPlannerViewModelAssembler(AntenatalReportDao reportDao, DesapriskDao planDao) {
        this.reportDao = reportDao;
        this.planDao = planDao;
    }

    /**
     * Assembles the view model for either the interactive antenatal planner or its print view.
     *
     * @param patientId    validated patient demographic number
     * @param formId       validated antenatal record form identifier ({@code 0} when unsaved)
     * @param includeRisks {@code true} for the interactive planner, {@code false} for the print view
     * @param context      servlet context for locating the packaged or overridden XML lists
     * @return immutable view model ready for JSP rendering
     * @throws IOException when a required configuration file location cannot be resolved
     */
    public AntenatalPlannerViewModel assemble(int patientId, int formId, boolean includeRisks, ServletContext context)
            throws IOException {
        AntenatalReportDao.PlannerRow plannerRow = AntenatalPlanner.find(reportDao, formId, patientId);
        String finalEdb = AntenatalPlanner.deliveryDate(plannerRow);
        String patientName = plannerRow == null ? null : plannerRow.patientName();

        Desaprisk plan = planDao.search(formId, patientId);
        Properties riskDataBean = new Properties();
        String checkedFieldsJson = "[]";
        PlannerXmlReader.RiskListResult riskResult = null;

        if (includeRisks || plan != null) {
            String riskLocation = AntenatalConfigLocation.readableResourceLocation(
                    AntenatalConfigLocation.RISK_FILE_NAME,
                    context.getResource("/decision/antenatal/" + AntenatalConfigLocation.RISK_FILE_NAME));
            riskResult = PlannerXmlReader.readRisks(riskLocation, Map.of(), RISK_PARSE_ERROR);
        }

        if (plan != null) {
            String riskContent = plan.getRiskContent();
            String checklistContent = plan.getChecklistContent();
            checkedFieldsJson = AntenatalPlannerCheckedFields.toJsonArray(riskContent, checklistContent);
            riskDataBean = PlannerSelections.savedRisks(riskResult.riskNames(), riskContent);
        }

        AntenatalPlanner.apply(plannerRow, riskDataBean);

        List<AntenatalPlannerViewModel.ChecklistWeek> checklistWeeks = List.of();
        String checklistError = null;
        if (finalEdb != null) {
            String checklistLocation = AntenatalConfigLocation.readableResourceLocation(
                    AntenatalConfigLocation.CHECKLIST_FILE_NAME,
                    context.getResource("/decision/antenatal/" + AntenatalConfigLocation.CHECKLIST_FILE_NAME));
            PlannerXmlReader.AntenatalChecklistResult checklistResult =
                    PlannerXmlReader.readAntenatalChecklist(checklistLocation, finalEdb, riskDataBean);
            checklistWeeks = checklistResult.weeks();
            checklistError = checklistResult.error();
        }

        return new AntenatalPlannerViewModel(
                String.valueOf(patientId),
                String.valueOf(formId),
                patientName,
                finalEdb,
                finalEdb != null,
                checkedFieldsJson,
                includeRisks && riskResult != null ? riskResult.rows() : List.of(),
                includeRisks && riskResult != null ? riskResult.error() : null,
                checklistWeeks,
                checklistError);
    }
}
