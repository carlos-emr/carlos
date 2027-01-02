/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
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
 * and for the
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.dashboard.admin;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.dashboard.handler.ExcludeDemographicHandler;
import io.github.carlos_emr.carlos.dashboard.service.DrilldownPatientsService;
import io.github.carlos_emr.carlos.dxresearch.service.DxRegistryService;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** What can be done with the patients who are ticked in the drill-down of an indicator. */
@Controller
public class DrilldownPatientsController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String ICD9 = "icd9";

    private final SecurityInfoManager securityInfoManager;
    private final DashboardManager dashboardManager;
    private final TicklerManager ticklerManager;
    private final ProviderManager2 providerManager;
    private final DrilldownPatientsService patientsService;
    private final DxRegistryService registry;
    private final Icd9Dao icd9Dao;
    private final ReportCohortAccessResolver cohortAccessResolver;

    public DrilldownPatientsController(SecurityInfoManager securityInfoManager, DashboardManager dashboardManager,
            TicklerManager ticklerManager, ProviderManager2 providerManager, DrilldownPatientsService patientsService,
            DxRegistryService registry, Icd9Dao icd9Dao, ReportCohortAccessResolver cohortAccessResolver) {
        this.securityInfoManager = securityInfoManager;
        this.dashboardManager = dashboardManager;
        this.ticklerManager = ticklerManager;
        this.providerManager = providerManager;
        this.patientsService = patientsService;
        this.registry = registry;
        this.icd9Dao = icd9Dao;
        this.cohortAccessResolver = cohortAccessResolver;
    }

    @PostMapping(path = "/web/dashboard/display/AssignTickler", params = "!method")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.WRITE)
    public String showTicklerForm(@RequestParam String demographics, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        model.addAttribute("demographics", demographics);
        model.addAttribute("ticklerSubmission", TicklerSubmission.issue(request.getSession(), demographics));
        model.addAttribute("ticklerCategories", ticklerManager.getActiveTicklerCategories(user));
        model.addAttribute("providers", providerManager.getProviders(user, Boolean.TRUE));
        model.addAttribute("textSuggestions", ticklerManager.getActiveTextSuggestions(user));
        return "web/dashboard/display/AssignTickler";
    }

    /** Saves one tickler for each patient. The same form sent again gets the answer of the first time. */
    @PostMapping("/web/dashboard/display/AssignTicklerSave")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.WRITE)
    public void saveTicklers(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Map<String, String[]> form = request.getParameterMap();
        TicklerRequest requested;
        String submission;
        try {
            requested = TicklerRequest.parse(form);
            submission = TicklerRequest.single(form, "ticklerSubmission");
        } catch (IllegalArgumentException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            // The message is one of the fixed texts of TicklerRequest and repeats nothing that was sent.
            JsonResponseWriter.write(response, JsonNodeFactory.instance.objectNode()
                    .put("success", "false").put("message", invalid.getMessage()));
            return;
        }
        Boolean saved = TicklerSubmission.execute(request.getSession(), submission, form,
                () -> patientsService.addTicklers(user, requested.tickler(), List.of(requested.patients())));
        if (saved == null) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
        }
        JsonResponseWriter.write(response, Map.of("success", String.valueOf(Boolean.TRUE.equals(saved))));
    }

    /** The diagnosis that {@link #addToDiseaseRegistry} would add, for the question before it. */
    @GetMapping("/web/dashboard/display/ICD9Description")
    @RequiresPrivilege("_dxresearch")
    public void describeDiagnosis(@RequestParam String dxUpdateICD9Code, HttpServletResponse response)
            throws IOException {
        Icd9 diagnosis = icd9Dao.findByCode(dxUpdateICD9Code);
        JsonResponseWriter.write(response, JsonNodeFactory.instance.objectNode()
                .put("icd9code", dxUpdateICD9Code)
                .put("description", diagnosis == null ? null : diagnosis.getDescription()));
    }

    /** Adds the diagnosis to each patient who does not have it yet. */
    @PostMapping("/web/dashboard/display/BulkPatientAddToDiseaseRegistry")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.WRITE)
    public void addToDiseaseRegistry(@RequestParam String dxUpdateICD9Code, @RequestParam String patientIds,
            LoggedInInfo user, HttpServletResponse response) {
        List<Integer> added = patientsToChange(patientIds, user, "_dxresearch").stream()
                .filter(patient -> registry.addUnlessActive(user, patient, ICD9, dxUpdateICD9Code)).toList();
        report(user, added, "Bulk addition to disease registry report.", "Added ICD9 code {" + dxUpdateICD9Code
                + "} to disease registry for patient demographic_no {" + added + "} with provider no {"
                + user.getLoggedInProviderNo() + "}");
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    /** Leaves the patients out of the indicator for a year, on the dashboard of the provider it shows. */
    @PostMapping("/web/dashboard/display/BulkPatientExclude")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public void exclude(@RequestParam Integer indicatorId, @RequestParam String patientIds, LoggedInInfo user,
            HttpServletResponse response) {
        List<Integer> patients = patientsToChange(patientIds, user, "_demographic");
        DrilldownBean drilldown = dashboardManager.getDrilldownData(user, indicatorId, "null");
        if (drilldown == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String indicator = ExcludeDemographicHandler.nameOf(drilldown.getName(), drilldown.getCategory(),
                drilldown.getSubCategory());
        String dashboardProvider = StringUtils.defaultIfEmpty(dashboardManager.getRequestedProviderNo(user),
                user.getLoggedInProviderNo());
        List<Integer> excluded = patients.stream()
                .filter(patient -> patientsService.exclude(user, dashboardProvider, patient, indicator)).toList();
        report(user, excluded, "Patient exclusion report.",
                "Excluded patient demographic_no {" + excluded + "} from indicator {" + indicator + "}");
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    /** Answers 400 when a patient could not be changed. The others are inactive then all the same. */
    @PostMapping("/web/dashboard/display/BulkPatientSetInactive")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public void setInactive(@RequestParam String patientIds, LoggedInInfo user, HttpServletResponse response) {
        List<Integer> patients = patientsToChange(patientIds, user, "_demographic");
        List<Integer> changed = patients.stream().filter(patient -> patientsService.setInactive(user, patient)).toList();
        report(user, changed, "Report on bulk setting of patients to inactive.", "Patient charts with demographic_no(s) {"
                + changed + "} have been set inactive by: " + user.getLoggedInProvider().getFormattedName());
        response.setStatus(changed.size() == patients.size()
                ? HttpServletResponse.SC_NO_CONTENT : HttpServletResponse.SC_BAD_REQUEST);
    }

    /**
     * Reads the ticked patients. One whom the user may not change refuses all.
     *
     * @param ticked the numbers with commas in one text, because the server takes only so many parameters
     */
    private List<Integer> patientsToChange(String ticked, LoggedInInfo user, String securityObject) {
        List<Integer> patients;
        try {
            patients = Stream.of(ticked.split(",")).map(Integer::valueOf).toList();
        } catch (NumberFormatException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Set<Integer> allowed = cohortAccessResolver
                .filterAllowedDemographics(user, patients, securityObject, SecurityInfoManager.WRITE);
        if (!allowed.containsAll(patients)) {
            throw new SecurityException("missing required sec object (" + securityObject + ")");
        }
        return patients;
    }

    /**
     * Tells the user about the change and, when it is someone else (an MOA working a doctor's dashboard), the provider
     * whose dashboard it is. The message links none of the patients. A provider who is no longer active gets none.
     */
    private void report(LoggedInInfo user, List<Integer> changed, String subject, String message) {
        if (changed.isEmpty()) {
            return;
        }
        Set<String> providers = new LinkedHashSet<>();
        providers.add(user.getLoggedInProviderNo());
        String dashboardProvider = dashboardManager.getRequestedProviderNo(user);
        if (dashboardProvider != null) {
            providers.add(dashboardProvider);
        }
        long reached = providers.stream().filter(provider -> patientsService.sendMessage(provider, subject, message)).count();
        LOGGER.info("{} It reached {} of {} provider(s).", subject, reached, providers.size());
    }
}
