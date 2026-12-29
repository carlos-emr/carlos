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


/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.decisionSupport.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.decisionSupport.model.DSCondition;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.decisionSupport.model.DSDemographicAccess;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuidelineFactory;
import io.github.carlos_emr.carlos.decisionSupport.model.DecisionSupportException;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import io.github.carlos_emr.carlos.demographic.data.DemographicData;

/**
 * @author apavel
 */
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class DSGuidelineController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final DSService dsService;

    public DSGuidelineController(SecurityInfoManager securityInfoManager, DSService dsService) {

        this.securityInfoManager = securityInfoManager;
        this.dsService = dsService;
    }


    @RequestMapping(path = "/encounter/decisionSupport/guidelineAction",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "guidelineList", view = "/WEB-INF/jsp/encounter/decisionSupport/guidelineList.jsp")
    @Outcome(name = "guidelineDetail", view = "/WEB-INF/jsp/encounter/decisionSupport/guidelineDetail.jsp")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        // The views require chart access; check it before evaluating any patient rules.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }

        String patient = request.getParameter("demographic_no");
        if (patient != null && !patient.isBlank()) {
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, patient, "_demographic", "r");
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, patient, "_eChart", "r");
        }
        if ("detail".equals(request.getParameter("method"))) {
            return detail();
        }
        return list();
    }

    public String list() throws DecisionSupportException {
        String providerNo = request.getParameter("provider_no");
        List<DSGuideline> providerGuidelines = new ArrayList<DSGuideline>();
        if (providerNo != null)
            providerGuidelines = dsService.getDsGuidelinesByProvider(providerNo);
        request.setAttribute("guidelines", providerGuidelines);
        String demographicNo = request.getParameter("demographic_no");
        Map<Integer, Boolean> guidelineResults = new LinkedHashMap<>();
        if (demographicNo != null && !demographicNo.isBlank()) {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            for (DSGuideline guideline : providerGuidelines) {
                guidelineResults.put(guideline.getId(), guideline.evaluateBoolean(loggedInInfo, demographicNo));
            }
        }
        request.setAttribute("guidelineResults", guidelineResults);
        return "guidelineList";
    }

    public String detail() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String guidelineId = request.getParameter("guidelineId");
        String demographicNo = request.getParameter("demographic_no");
        if (guidelineId == null) {
            response.getWriter().println("guidelineId cannot be null");
            return null;
        }
        DSGuidelineFactory factory = new DSGuidelineFactory();
        DSGuideline dsGuideline = dsService.findGuideline(Integer.parseInt(guidelineId));
        if (demographicNo == null || demographicNo.isBlank()) { //if just viewing details about guideline.
            request.setAttribute("guideline", dsGuideline);
            List<DSCondition> dsConditions = dsGuideline.getConditions();
            List<ConditionResult> conditionResults = new ArrayList<ConditionResult>();
            for (DSCondition dsCondition : dsConditions) {
                conditionResults.add(new ConditionResult(dsCondition, null, null));
            }
            request.setAttribute("conditionResults", conditionResults);
            return "guidelineDetail";
        }
        List<DSCondition> dsConditions = dsGuideline.getConditions();
        List<ConditionResult> conditionResults = new ArrayList<ConditionResult>();
        for (DSCondition dsCondition : dsConditions) { //if viewing details about guideline in regards to patient
            DSGuideline testGuideline = factory.createBlankGuideline();
            //BeanUtils.copyProperties(dsCondition, testGuideline);
            ArrayList<DSCondition> testCondition = new ArrayList<DSCondition>();
            testCondition.add(dsCondition);
            testGuideline.setConditions(testCondition);
            testGuideline.setConsequences(new ArrayList<DSConsequence>());
            testGuideline.setTitle(dsGuideline.getTitle());
            testGuideline.setParsed(true); //supress parsing of xml, othewrise would overwrite the condition
            boolean result = testGuideline.evaluateBoolean(loggedInInfo, demographicNo);
            DSDemographicAccess demographicAccess = new DSDemographicAccess(loggedInInfo, demographicNo);
            String actualValues = demographicAccess.getDemogrpahicValues(dsCondition.getConditionType());
            conditionResults.add(new ConditionResult(dsCondition, result, actualValues));
        }
        DemographicData demographicData = new DemographicData();
        Demographic demographic = demographicData.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo);

        request.setAttribute("patientName", demographic.getFirstName() + " " + demographic.getLastName());
        request.setAttribute("guideline", dsGuideline);
        request.setAttribute("consequences", dsGuideline.evaluate(loggedInInfo, demographicNo));
        request.setAttribute("conditionResults", conditionResults);
        request.setAttribute("demographicAccess", new DSDemographicAccess(loggedInInfo, demographicNo));
        return "guidelineDetail";

    }

    /**
     * One row of the guideline detail view: a condition, its result for the patient and the
     * patient values shown beside it.
     */
    public class ConditionResult {
        DSCondition condition;
        Boolean result;
        String actualValues;

        public ConditionResult(DSCondition condition, Boolean result, String actualValues) {
            this.condition = condition;
            this.result = result;
            this.actualValues = actualValues;
        }

        /**
         * Whether the view lists patient values for this condition's module. When it does not,
         * the view says so instead of reporting a missing value as an error (#6328).
         *
         * @return {@code true} when the condition's module has displayable patient values
         */
        public boolean isValuesShown() {
            DSDemographicAccess.Module module = condition == null ? null : condition.getConditionType();
            return module != null && module.displaysPatientValues();
        }

        public void setCondition(DSCondition condition) {
            this.condition = condition;
        }

        public DSCondition getCondition() {
            return this.condition;
        }

        public void setResult(Boolean result) {
            this.result = result;
        }

        public Boolean getResult() {
            return this.result;
        }

        public void setActualValues(String actualValues) {
            this.actualValues = actualValues;
        }

        public String getActualValues() {
            return this.actualValues;
        }
    }
}
