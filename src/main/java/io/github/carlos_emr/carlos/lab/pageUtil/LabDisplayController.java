/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.IOException;
import java.util.Objects;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao;
import io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao;
import io.github.carlos_emr.carlos.commn.dao.MdsMSHDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPrintoutComposer;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.MDSResultsData;
import io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Shows one lab report, each kind on the page that knows its layout, and prints it.
 *
 * <p>The right to read labs does not open the report of a patient whose record is closed to the user. That is decided
 * for the patients under whom the report and the versions beside it are filed, never for one that the request names.
 * The Inbox includes the pages with GET or POST into its own one.</p>
 *
 * @since 2026-04-13
 */
@Controller
public class LabDisplayController {

    private static final Logger LOG = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final PatientLabRoutingDao routings;
    private final LabPrintoutComposer printouts;
    private final ConsultDocsDao consultDocsDao;
    private final ConsultResponseDocDao consultResponseDocDao;
    private final LabPatientPhysicianInfoDao labPatientPhysicianInfoDao;
    private final EFormDocsDao eformDocsDao;
    private final LabTestResultsDao labTestResultsDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final MdsMSHDao mdsMSHDao;
    private final LabDisplayViewModelAssembler viewModelAssembler;
    private final LabDisplayAjaxViewModelAssembler ajaxDisplayPages;
    private final CmlLabDisplayViewModelAssembler cmlDisplayPages;
    private final PathNetLabDisplayViewModelAssembler pathNetDisplayPages;
    private final MdsSegmentDisplayViewModelAssembler mdsSegmentDisplayViewModelAssembler;

    public LabDisplayController(SecurityInfoManager rights, PatientLabRoutingDao routings,
                                LabPrintoutComposer printouts,
                                ConsultDocsDao consultDocsDao,
                                ConsultResponseDocDao consultResponseDocDao,
                                LabPatientPhysicianInfoDao labPatientPhysicianInfoDao,
                                EFormDocsDao eformDocsDao,
                                LabTestResultsDao labTestResultsDao,
                                ProviderLabRoutingDao providerLabRoutingDao,
                                MdsMSHDao mdsMSHDao,
                                LabDisplayViewModelAssembler viewModelAssembler,
                                LabDisplayAjaxViewModelAssembler ajaxDisplayPages,
                                CmlLabDisplayViewModelAssembler cmlDisplayPages,
                                PathNetLabDisplayViewModelAssembler pathNetDisplayPages,
                                MdsSegmentDisplayViewModelAssembler mdsSegmentDisplayViewModelAssembler) {
        this.rights = rights;
        this.routings = routings;
        this.printouts = printouts;
        this.consultDocsDao = consultDocsDao;
        this.consultResponseDocDao = consultResponseDocDao;
        this.labPatientPhysicianInfoDao = labPatientPhysicianInfoDao;
        this.eformDocsDao = eformDocsDao;
        this.labTestResultsDao = labTestResultsDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.mdsMSHDao = mdsMSHDao;
        this.viewModelAssembler = viewModelAssembler;
        this.ajaxDisplayPages = ajaxDisplayPages;
        this.cmlDisplayPages = cmlDisplayPages;
        this.pathNetDisplayPages = pathNetDisplayPages;
        this.mdsSegmentDisplayViewModelAssembler = mdsSegmentDisplayViewModelAssembler;
    }

    private MDSResultsData newMdsResultsData() {
        return new MDSResultsData(consultDocsDao, consultResponseDocDao, labPatientPhysicianInfoDao,
                routings, eformDocsDao, labTestResultsDao, providerLabRoutingDao, mdsMSHDao);
    }

    /**
     * A report in HL7 in a window of its own. The page draws the versions that {@code multiID} names if {@code all} is
     * given, otherwise the newest one of those that belong to the report.
     */
    // FindSecBugs IMPROPER_UNICODE: "null" is what older links send for a missing value; no right depends on it.
    @GetMapping("/lab/CA/ALL/ViewLabDisplay")
    @RequiresPrivilege("_lab")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "matches the text null of older links for a missing value; no right depends on it")
    public String show(@RequestParam(required = false) String segmentID,
                       @RequestParam(required = false) String all,
                       @RequestParam(required = false) String multiID,
                       @RequestParam(required = false) String providerNo,
                       @RequestParam(required = false) String searchProviderNo,
                       @RequestParam(required = false) String remoteFacilityId,
                       @RequestParam(required = false) String remoteLabKey,
                       @RequestParam(required = false) String demographicId,
                       @RequestParam(required = false) String showLatest,
                       @RequestParam(required = false) String inWindow,
                       LoggedInInfo user, HttpServletRequest request, Model model) {
        int report = requireReport(user, segmentID, LabResultData.HL7TEXT);
        boolean namesVersions = all != null && !"null".equalsIgnoreCase(all);
        if (namesVersions) {
            requireNamedVersions(user, report, multiID);
        }
        Hl7textResultsData.DisplayLabVersions chain = Hl7textResultsData.getMatchingLabsForDisplay(segmentID);
        if (!namesVersions) {
            requireNamedVersions(user, report, chain.labIds());
        }
        model.addAttribute("cmlVersionChainUnavailable", !chain.reliable());
        LabDisplayViewModelAssembler.DisplayRequest displayRequest =
                new LabDisplayViewModelAssembler.DisplayRequest(
                        segmentID, providerNo, searchProviderNo, remoteFacilityId, remoteLabKey,
                        demographicId, all, multiID, showLatest, inWindow);
        model.addAttribute("page", viewModelAssembler.assemble(displayRequest, chain, user, request, false, true));
        return "lab/CA/ALL/labDisplay";
    }

    /** The same report as a part of the Inbox. */
    @GetOrPostMapping("/lab/CA/ALL/ViewLabDisplayAjax")
    @RequiresPrivilege("_lab")
    public String showInInbox(@RequestParam(required = false) String segmentID,
                              @RequestParam(required = false) String providerNo,
                              @RequestParam(required = false) String searchProviderNo,
                              LoggedInInfo user, HttpServletRequest request, Model model) {
        String trimmedSegmentId = StringUtils.trim(segmentID);
        requireReport(user, trimmedSegmentId, LabResultData.HL7TEXT);
        model.addAttribute("page", ajaxDisplayPages.assemble(
                trimmedSegmentId, providerNo, searchProviderNo, user, request,
                Boolean.TRUE.equals(request.getAttribute("printError"))));
        return "lab/CA/ALL/labDisplayAjax";
    }

    /**
     * Prints a report in HL7. Both pages send the form with the acknowledgement of the report for it. If the printout
     * cannot be made, the report is shown again and says so.
     */
    @GetOrPostMapping("/lab/CA/ALL/PrintPDF")
    @RequiresPrivilege("_lab")
    public String print(@RequestParam(required = false) String segmentID, LoggedInInfo user,
                        HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        int report = requireReport(user, segmentID, LabResultData.HL7TEXT);
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_HL7_LAB, segmentID,
                request.getRemoteAddr(), LabPatientAccess.auditPatient(routings, report, LabResultData.HL7TEXT));
        try {
            printouts.write(report, response);
            return null;
        } catch (ResponseStatusException noReport) {
            throw noReport;
        } catch (IOException | RuntimeException failure) {
            if (response.isCommitted()) {
                // A part of the file is on its way: only a cut connection tells the browser that the rest is missing.
                throw failure;
            }
            // Clear any headers/buffer staged before failure so the error page is never served as an attached PDF/RTF.
            response.reset();
            LOG.error("Laboratory report {} cannot be printed: {}", report, LogSafe.exceptionTrace(failure));
            model.addAttribute("printError", true);
            LabDisplayViewModelAssembler.DisplayRequest displayRequest =
                    new LabDisplayViewModelAssembler.DisplayRequest(
                            segmentID,
                            request.getParameter("providerNo"),
                            request.getParameter("searchProviderNo"),
                            request.getParameter("remoteFacilityId"),
                            request.getParameter("remoteLabKey"),
                            request.getParameter("demographicId"),
                            request.getParameter("all"),
                            request.getParameter("multiID"),
                            request.getParameter("showLatest"),
                            request.getParameter("inWindow"));
            LabDisplayViewModel page = viewModelAssembler.assemble(displayRequest, null, user, request, true, false);
            if (page != null) {
                model.addAttribute("cmlVersionChainUnavailable", !page.versionChainReliable());
            }
            model.addAttribute("page", page);
            return "lab/CA/ALL/labDisplay";
        }
    }

    /** A report of CML in Ontario. The page links its other versions and shows what was written to them. */
    @GetOrPostMapping("/lab/CA/ON/ViewCMLDisplay")
    @RequiresPrivilege("_lab")
    public String showCml(@RequestParam(required = false) String segmentID,
                          @RequestParam(required = false) String providerNo,
                          @RequestParam(required = false) String searchProviderNo,
                          LoggedInInfo user, HttpServletRequest request, Model model) {
        int report = requireReport(user, segmentID, LabResultData.CML);
        requireOtherVersions(user, report, newMdsResultsData().getCmlVersionChain(segmentID).ids(), LabResultData.CML);
        model.addAttribute("page", cmlDisplayPages.assemble(
                segmentID, providerNo, searchProviderNo, user, request.getRemoteAddr(), request.getContextPath()));
        return "lab/CA/ON/CMLDisplay";
    }

    /** A report of PathNet in British Columbia. */
    @GetOrPostMapping("/lab/CA/BC/ViewLabDisplay")
    @RequiresPrivilege("_lab")
    public String showPathNet(@RequestParam(required = false) String segmentID,
                              @RequestParam(required = false) String providerNo,
                              @RequestParam(required = false) String searchProviderNo,
                              LoggedInInfo user, HttpServletRequest request, Model model) {
        requireReport(user, segmentID, LabResultData.EXCELLERIS);
        model.addAttribute("page", pathNetDisplayPages.assemble(
                segmentID, providerNo, searchProviderNo, request.getContextPath()));
        return "lab/CA/BC/labDisplay";
    }

    /** A report of MDS. The page reads its other versions and shows what was written to them. */
    @GetOrPostMapping("/oscarMDS/ViewSegmentDisplay")
    @RequiresPrivilege("_lab")
    public String showMds(@RequestParam(required = false) String segmentID,
                          @RequestParam(required = false) String providerNo,
                          @RequestParam(required = false) String searchProviderNo,
                          @RequestParam(required = false) String status,
                          LoggedInInfo user, Model model) {
        int report = requireReport(user, segmentID, LabResultData.MDS);
        requireOtherVersions(user, report, newMdsResultsData().getMatchingLabs(segmentID), LabResultData.MDS);
        model.addAttribute("page", mdsSegmentDisplayViewModelAssembler.assemble(
                segmentID, providerNo, searchProviderNo, status));
        return "oscarMDS/SegmentDisplay";
    }

    private int requireReport(LoggedInInfo user, String segmentId, String labType) {
        int report = reportNumber(segmentId);
        LabPatientAccess.requireLab(rights, routings, user, report, labType);
        return report;
    }

    /** The versions of an HL7 report that its page reads. A list that is empty or names something else is refused. */
    private void requireNamedVersions(LoggedInInfo user, int selected, String versions) {
        Stream.of(Objects.toString(versions, "").split(",", -1)).map(LabDisplayController::reportNumber).distinct()
                .filter(version -> version != selected).forEach(version ->
                        LabPatientAccess.requireLab(rights, routings, user, version, LabResultData.HL7TEXT));
    }

    private void requireOtherVersions(LoggedInInfo user, int selected, String versions, String labType) {
        if (!LabPatientAccess.requireOtherVersions(rights, routings, user, selected, versions, labType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static int reportNumber(String text) {
        Integer number = LabPatientAccess.positiveIdentity(text);
        if (number == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return number;
    }
}
