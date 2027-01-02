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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/decision/annualreview/annualreviewplanner.jsp
 * and annualreviewplannerprint.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decision;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import jakarta.servlet.ServletContext;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DesAnnualReviewPlanDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DesAnnualReviewPlan;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/**
 * Builds {@link AnnualReviewViewModel} instances for the annual review planner screen and print view.
 *
 * @since 2027-01-01
 */
@Service
public class AnnualReviewViewModelAssembler {

    private final DemographicDao demographicDao;
    private final DesAnnualReviewPlanDao planDao;

    /**
     * Creates an assembler backed by the demographic and annual-review plan DAOs.
     *
     * @param demographicDao DemographicDao used to load patient age, sex, and name
     * @param planDao        DesAnnualReviewPlanDao used to load the last saved plan
     */
    public AnnualReviewViewModelAssembler(DemographicDao demographicDao, DesAnnualReviewPlanDao planDao) {
        this.demographicDao = demographicDao;
        this.planDao = planDao;
    }

    /**
     * Assembles the view model for either the interactive planner or the print view.
     *
     * @param patientId    validated patient demographic number
     * @param formId       validated annual form identifier ({@code 0} when unsaved)
     * @param includeRisks {@code true} for the interactive planner, {@code false} for the print view
     * @param context      servlet context for locating the packaged or overridden XML lists
     * @return immutable view model ready for JSP rendering
     * @throws IOException when the configured list location cannot be resolved
     */
    public AnnualReviewViewModel assemble(int patientId, int formId, boolean includeRisks, ServletContext context)
            throws IOException {
        String riskLocation = AnnualReviewConfig.RISK.location(context);
        String checklistLocation = AnnualReviewConfig.CHECKLIST.location(context);
        DesAnnualReviewPlan plan = planDao.search(formId, patientId);
        String riskContent = plan == null ? null : plan.getRiskContent();
        String checklistContent = plan == null ? null : plan.getChecklistContent();

        SavedPlanState saved = extractSavedState(includeRisks ? riskContent : null, checklistContent);

        Demographic demographic = demographicDao.getDemographic(String.valueOf(patientId));
        int age = 0;
        String sex = null;
        String patientName = null;
        if (demographic != null) {
            age = UtilDateUtilities.calcAge(demographic.getYearOfBirth(),
                    demographic.getMonthOfBirth(), demographic.getDateOfBirth());
            sex = demographic.getSex();
            patientName = demographic.getFormattedName();
        }

        PlannerXmlReader.RiskListResult riskResult = PlannerXmlReader.readRisks(
                riskLocation,
                includeRisks ? saved.riskFields : Map.of(),
                "Error: unable to find/parse the risks xml file, CHECK if the format is correct");
        Properties selected = PlannerSelections.annualReview(riskResult.riskNames(), plan, age, sex);
        PlannerXmlReader.AnnualChecklistResult checklistResult = PlannerXmlReader.readAnnualChecklist(
                checklistLocation, selected);

        return new AnnualReviewViewModel(
                String.valueOf(patientId),
                String.valueOf(formId),
                patientName,
                sex,
                Integer.toString(age),
                saved.checkedFieldNames,
                includeRisks ? riskResult.rows() : List.of(),
                includeRisks ? riskResult.error() : null,
                checklistResult.sections(),
                checklistResult.error());
    }

    // FindSecBugs XXE_DOCUMENT: XmlUtils.createSecureDocumentBuilderFactory() disables DOCTYPE declarations and external entities.
    @SuppressFBWarnings(value = "XXE_DOCUMENT", justification = "DocumentBuilderFactory is created by XmlUtils.createSecureDocumentBuilderFactory(), which disables DOCTYPE declarations and external entities")
    private static SavedPlanState extractSavedState(String riskContent, String checklistContent) {
        List<String> checkedFieldNames = new ArrayList<>();
        Map<String, String> savedRiskFields = new HashMap<>();
        try {
            String combinedXml = "<planner>"
                    + (riskContent != null ? riskContent : "")
                    + (checklistContent != null ? checklistContent : "")
                    + "</planner>";
            DocumentBuilderFactory dbFactory = XmlUtils.createSecureDocumentBuilderFactory();
            DocumentBuilder db = dbFactory.newDocumentBuilder();
            Document xmlDoc = db.parse(new InputSource(new StringReader(combinedXml)));
            NodeList children = xmlDoc.getDocumentElement().getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                Node child = children.item(i);
                if (child.getNodeType() != Node.ELEMENT_NODE) {
                    continue;
                }
                if (child.getNodeName().startsWith("risk_")) {
                    savedRiskFields.put(child.getNodeName(), child.getTextContent());
                }
                if ("checked".equals(child.getTextContent())) {
                    checkedFieldNames.add(child.getNodeName().toLowerCase(Locale.ROOT));
                }
            }
        } catch (ParserConfigurationException | SAXException | IOException ignored) {
            // XML parse failure: leave saved state empty so no checkboxes are pre-checked.
        }
        return new SavedPlanState(List.copyOf(checkedFieldNames), Map.copyOf(savedRiskFields));
    }

    private record SavedPlanState(List<String> checkedFieldNames, Map<String, String> riskFields) {
    }
}
