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
package io.github.carlos_emr.carlos.decisionSupport.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.model.DecisionSupportException;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shows the decision support guidelines of a provider and, when a patient is named, what they say about that patient.
 */
@Controller
@RequiresPrivilege("_demographic")
public class DSGuidelineController {
    private final SecurityInfoManager securityInfoManager;
    private final DSService dsService;
    private final DemographicManager demographicManager;
    private final GuidelineConditionLoader conditions;
    private final CarlosGuidelineListViewModelAssembler listViewModel;
    private final CarlosGuidelineDetailViewModelAssembler detailViewModel;

    public DSGuidelineController(SecurityInfoManager securityInfoManager, DSService dsService,
            DemographicManager demographicManager, GuidelineConditionLoader conditions,
            CarlosGuidelineListViewModelAssembler listViewModel,
            CarlosGuidelineDetailViewModelAssembler detailViewModel) {
        this.securityInfoManager = securityInfoManager;
        this.dsService = dsService;
        this.demographicManager = demographicManager;
        this.conditions = conditions;
        this.listViewModel = listViewModel;
        this.detailViewModel = detailViewModel;
    }

    @GetMapping("/encounter/decisionSupport/guidelineList")
    public String list(@RequestParam(name = "provider_no", required = false) String providerNo,
            @RequestParam(name = "demographic_no", required = false) String demographicNo,
            LoggedInInfo user, Locale locale, Model model)
            throws DecisionSupportException {
        String patient = patient(demographicNo, user);
        List<DSGuideline> guidelines = providerNo == null ? List.of() : dsService.getDsGuidelinesByProvider(providerNo);
        Map<Integer, Boolean> results = new LinkedHashMap<>();
        if (patient != null) {
            for (DSGuideline guideline : guidelines) {
                results.put(guideline.getId(), guideline.evaluateBoolean(user, patient));
            }
        }
        model.addAttribute("guidelines", guidelines);
        model.addAttribute("guidelineResults", results);
        model.addAttribute("page", listViewModel.assemble(guidelines, results, patient, providerNo, locale));
        return "encounter/decisionSupport/guidelineList";
    }

    @GetMapping("/encounter/decisionSupport/guidelineDetail")
    public String detail(@RequestParam int guidelineId,
            @RequestParam(name = "demographic_no", required = false) String demographicNo,
            @RequestParam(name = "provider_no", required = false) String providerNo,
            LoggedInInfo user, Model model)
            throws DecisionSupportException {
        String patient = patient(demographicNo, user);
        DSGuideline guideline = dsService.findGuideline(guidelineId);
        if (guideline == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String patientName = null;
        List<DSConsequence> consequences = null;
        List<GuidelineCondition> conditionResults;
        if (patient == null) {
            conditionResults = conditions.load(guideline);
        } else {
            Demographic chart = demographicManager.getDemographic(user, patient);
            if (chart == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            patientName = chart.getFirstName() + " " + chart.getLastName();
            consequences = guideline.evaluate(user, patient);
            conditionResults = conditions.evaluate(guideline, user, patient);
            model.addAttribute("patientName", patientName);
            model.addAttribute("consequences", consequences);
        }
        model.addAttribute("conditionResults", conditionResults);
        model.addAttribute("guideline", guideline);
        model.addAttribute("page", detailViewModel.assemble(
                guideline, patientName, consequences, conditionResults, patient, providerNo));
        return "encounter/decisionSupport/guidelineDetail";
    }

    /**
     * The address in the answers of the REST services {@code RecordUxService} ({@code list}) and
     * {@code DecisionSupportSummary} ({@code detail}).
     */
    @GetMapping("/encounter/decisionSupport/guidelineAction")
    public String published(@RequestParam String method) {
        return switch (method) {
            case "list" -> "forward:/encounter/decisionSupport/guidelineList";
            case "detail" -> "forward:/encounter/decisionSupport/guidelineDetail";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
    }

    /** The patient that the rules are asked about, whose chart the user may read, or null for the guidelines alone. */
    private String patient(String demographicNo, LoggedInInfo user) {
        if (!securityInfoManager.hasPrivilege(user, "_eChart", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        if (demographicNo == null || demographicNo.isBlank()) {
            return null;
        }
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo);
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PatientRecordAccess.require(securityInfoManager, user, patient, "_demographic", SecurityInfoManager.READ);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_eChart", SecurityInfoManager.READ);
        return patient;
    }
}
