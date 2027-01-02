/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.prescript.web.DrugProfileOutcome;
import io.github.carlos_emr.carlos.prescript.web.RxTopLinks2ViewModel;
import io.github.carlos_emr.carlos.prescript.web.RxTopLinks2ViewModelAssembler;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.WebUtils;

/**
 * Authorises and assembles {@link RxSearchDrugViewModel} (plus shared {@code page} and {@code rxSideMenu}
 * fragment models) for {@code rx/SearchDrug3.jsp} and {@code carlosrx/SearchDrug.jsp}.
 *
 * <p>Performing every redirect check here stops rendering before any clinical query runs (DEF-260).</p>
 *
 * @since 2027-01-01
 */
@Service
public class RxSearchDrugViewModelAssembler {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final SecurityInfoManager securityInfoManager;
    private final RxPharmacyService pharmacyService;
    private final CaseManagementManager caseManagementManager;
    private final RxTopLinks2ViewModelAssembler topLinks2Assembler;
    private final RxSideMenuViewModelAssembler sideMenuAssembler;

    /**
     * Creates a new assembler with constructor-injected dependencies.
     *
     * @param securityInfoManager SecurityInfoManager for {@code _rx} privilege checks
     * @param pharmacyService RxPharmacyService for patient pharmacy list
     * @param caseManagementManager CaseManagementManager for OMeds notes
     * @param topLinks2Assembler RxTopLinks2ViewModelAssembler for {@code TopLinks2.jspf}
     * @param sideMenuAssembler RxSideMenuViewModelAssembler for {@code SideLinksEditFavorites2.jsp}
     */
    public RxSearchDrugViewModelAssembler(SecurityInfoManager securityInfoManager,
            RxPharmacyService pharmacyService, CaseManagementManager caseManagementManager,
            RxTopLinks2ViewModelAssembler topLinks2Assembler, RxSideMenuViewModelAssembler sideMenuAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.pharmacyService = pharmacyService;
        this.caseManagementManager = caseManagementManager;
        this.topLinks2Assembler = topLinks2Assembler;
        this.sideMenuAssembler = sideMenuAssembler;
    }

    /**
     * Authorises the workspace and populates all request attributes needed to render {@code SearchDrug3.jsp}
     * or {@code carlosrx/SearchDrug.jsp}.
     *
     * @param user authenticated caller
     * @param request current HTTP request
     * @param carlosRx {@code true} for CARLOS Rx, {@code false} for classic Rx
     * @return view name to forward or redirect to
     */
    public String prepareView(LoggedInInfo user, HttpServletRequest request, boolean carlosRx) {
        String errorRedirect = carlosRx ? "redirect:/carlosrx/error.html" : "redirect:/rx/error.html";
        if (user == null || !securityInfoManager.hasPrivilege(user, "_rx", SecurityInfoManager.READ, null)) {
            return "redirect:/securityError?type=_rx";
        }
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        if (bean == null || !bean.isValid()) {
            return errorRedirect;
        }
        RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request);
        if (patient == null) {
            return "rx/PatientUnavailable";
        }
        int demoNo = bean.getDemographicNo();
        HttpSession session = request.getSession(false);
        String roleName = session == null ? ""
                : Objects.toString(session.getAttribute("userrole"), "") + ","
                        + Objects.toString(session.getAttribute("user"), "");
        boolean hasRxWriteAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                user, roleName, "_rx", null, SecurityInfoManager.WRITE, String.valueOf(demoNo));
        boolean hasRxUpdateAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                user, roleName, "_rx", null, SecurityInfoManager.UPDATE, String.valueOf(demoNo));
        boolean hasRxPrintAccess = securityInfoManager.hasPrivilege(user, "_rx", "x", null);

        boolean showCurrent = true;
        boolean showAll = true;
        boolean active = true;
        boolean inactive = true;
        boolean longTermAcute = true;
        boolean longTermAcuteInactiveExternal = true;
        if (session != null && session.getAttribute("profileViewSpec") instanceof HashMap<?, ?> hm) {
            showCurrent = Boolean.TRUE.equals(hm.get("show_current"));
            showAll = Boolean.TRUE.equals(hm.get("show_all"));
            active = Boolean.TRUE.equals(hm.get("active"));
            inactive = Boolean.TRUE.equals(hm.get("inactive"));
            longTermAcute = Boolean.TRUE.equals(hm.get("longterm_acute"));
            longTermAcuteInactiveExternal = Boolean.TRUE.equals(hm.get("longterm_acute_inactive_external"));
        }

        List<PharmacyInfo> pharmacyList = pharmacyService.getPatientPharmacies(demoNo);
        boolean hasPharmacies = pharmacyList != null;

        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        String today = dateFormat.format(new Date());
        List<RxSearchDrugViewModel.OtherMedNote> otherMedNotes = loadOtherMedNotes(user, demoNo, dateFormat);
        List<RxSearchDrugViewModel.ReprintGroup> reprintGroups = carlosRx ? List.of() : loadReprintGroups(patient);

        CarlosProperties props = CarlosProperties.getInstance();
        boolean rxEnhanceClose = "true".equals(props.getProperty("rx_enhance")) && request.getParameter("ID") != null;
        boolean showOntarioMdLink = props.hasProperty("ONTARIO_MD_INCOMINGREQUESTOR");
        boolean hideProfileLegend = "true".equals(props.getProperty("rx.profile_legend.hide", "false"));
        boolean hideDeleteDrug = "true".equals(props.getProperty("rx.delete_drug.hide", "false"));
        boolean strictMedTerm = props.isPropertyActive("rx_strict_med_term");
        boolean selectLongTermWhenRepeat = "true".equals(props.getProperty("rx_select_long_term_when_repeat", "true"));
        boolean showAllParam = "all".equals(request.getParameter("show"));
        String chartContext = Objects.toString(ChartProgramContext.token(request), "");
        String flashMessagesHtml = session == null ? "" : Objects.toString(WebUtils.popErrorAndInfoMessagesAsHtml(session), "");

        Map<String, Object> config = new LinkedHashMap<>();
        config.put("ctx", request.getContextPath());
        config.put("actionPath", carlosRx ? "carlosrx" : "rx");
        config.put("demographicNo", demoNo);
        config.put("chartContext", chartContext);
        config.put("today", today);
        config.put("showAll", showAllParam);
        config.put("rxEnhanceClose", rxEnhanceClose);
        config.put("strictMedTerm", strictMedTerm);
        config.put("selectLongTermWhenRepeat", selectLongTermWhenRepeat);
        config.put("usefav", Objects.toString(request.getParameter("usefav"), ""));
        config.put("favid", Objects.toString(request.getParameter("favid"), ""));

        String configJson;
        try {
            configJson = OBJECT_MAPPER.writeValueAsString(config);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize Rx workspace configuration", e);
        }

        RxSearchDrugViewModel viewModel = new RxSearchDrugViewModel(
                carlosRx,
                demoNo,
                Objects.toString(patient.getSurname(), ""),
                Objects.toString(patient.getFirstName(), ""),
                chartContext,
                hasRxWriteAccess,
                hasRxUpdateAccess,
                hasRxPrintAccess,
                showOntarioMdLink,
                showCurrent,
                showAll,
                active,
                inactive,
                longTermAcute,
                longTermAcuteInactiveExternal,
                hideProfileLegend,
                hideDeleteDrug,
                hasPharmacies,
                showAllParam,
                rxEnhanceClose,
                flashMessagesHtml,
                reprintGroups,
                otherMedNotes,
                configJson);

        DrugProfileOutcome<RxTopLinks2ViewModel> headerOutcome = topLinks2Assembler.assemble(user, request, carlosRx);
        if (headerOutcome instanceof DrugProfileOutcome.Ready<RxTopLinks2ViewModel> ready) {
            request.setAttribute("page", ready.model());
        } else {
            return errorRedirect;
        }
        request.setAttribute("rxSideMenu", sideMenuAssembler.assemble(user, request, carlosRx, true));
        request.setAttribute("searchDrugView", viewModel);
        return carlosRx ? "carlosrx/SearchDrug" : "rx/SearchDrug3";
    }

    private List<RxSearchDrugViewModel.OtherMedNote> loadOtherMedNotes(LoggedInInfo user, int demoNo,
            SimpleDateFormat dateFormat) {
        List<Issue> issues = caseManagementManager.getIssueInfoByCode(user.getLoggedInProviderNo(), "OMeds");
        if (issues == null || issues.isEmpty()) {
            return List.of();
        }
        // Preserve existing lookup behaviour (single slot array matching legacy SearchDrug3.jsp).
        String[] issueIds = new String[issues.size()];
        issueIds[0] = String.valueOf(issues.getLast().getId());
        List<CaseManagementNote> notes = caseManagementManager.getNotes(String.valueOf(demoNo), issueIds);
        if (notes == null) {
            return List.of();
        }
        List<RxSearchDrugViewModel.OtherMedNote> rows = new ArrayList<>();
        for (CaseManagementNote note : notes) {
            if (!note.isLocked() && !note.isArchived()) {
                rows.add(new RxSearchDrugViewModel.OtherMedNote(
                        note.getCreate_date() == null ? "" : dateFormat.format(note.getCreate_date()),
                        Objects.toString(note.getNote(), "")));
            }
        }
        return List.copyOf(rows);
    }

    private static List<RxSearchDrugViewModel.ReprintGroup> loadReprintGroups(RxPatientData.Patient patient) {
        RxPrescriptionData.Prescription[] prescribedDrugs = patient.getPrescribedDrugScripts();
        if (prescribedDrugs == null || prescribedDrugs.length == 0) {
            return List.of();
        }
        List<RxSearchDrugViewModel.ReprintGroup> groups = new ArrayList<>();
        String currentScriptNo = null;
        Date currentDate = null;
        int currentPrints = 0;
        List<String> currentItems = new ArrayList<>();
        for (RxPrescriptionData.Prescription drug : prescribedDrugs) {
            String scriptNo = Objects.toString(drug.getScript_no(), "");
            if (currentScriptNo != null && !scriptNo.isEmpty() && currentScriptNo.equals(scriptNo)) {
                currentItems.add(Objects.toString(drug.getRxDisplay(), ""));
            } else {
                if (currentScriptNo != null) {
                    groups.add(new RxSearchDrugViewModel.ReprintGroup(
                            currentScriptNo, currentDate, currentPrints, List.copyOf(currentItems)));
                }
                currentScriptNo = scriptNo;
                currentDate = drug.getScriptEnteredDate();
                currentPrints = drug.getNumPrints();
                currentItems = new ArrayList<>();
                currentItems.add(Objects.toString(drug.getRxDisplay(), ""));
            }
        }
        if (currentScriptNo != null) {
            groups.add(new RxSearchDrugViewModel.ReprintGroup(
                    currentScriptNo, currentDate, currentPrints, List.copyOf(currentItems)));
        }
        return List.copyOf(groups);
    }
}
