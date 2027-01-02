/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.DxRegistedPTInfo;
import io.github.carlos_emr.carlos.dxresearch.bean.dxCodeSearchBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.service.DiseaseRegistryReportService;
import io.github.carlos_emr.carlos.dxresearch.service.DiseaseRegistryReportService.Status;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.export.DxResearchExcel;
import io.github.carlos_emr.carlos.report.export.ScopedExportDrafts;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Administration > Disease Registry: the user collects diagnostic codes, which stay in the session, and lists or downloads
 * the patients that the registry has for them.
 */
@Controller
@RequiresPrivilege("_report")
public class DxresearchReportController {

    /**
     * The quick lists of the page, with none chosen. The page must not read {@code allQuickLists} of the session: there the
     * registry of a patient keeps lists with a chosen one, and every Add would post it (issue #4547).
     */
    static final String REPORT_QUICK_LISTS = "dxReportQuickLists";

    private static final String OPEN = "redirect:/report/DxresearchReport";
    private static final String CODES = "codeSearch";
    private static final String STATUS = "dxReportStatus";

    private final DiseaseRegistryReportService report;
    private final SecurityInfoManager rights;
    private final DxRegistryReportViewModelAssembler viewModelAssembler;
    private final QuickListDao quickListDao;

    /**
     * Creates the Disease Registry report controller.
     *
     * @param report             DiseaseRegistryReportService registry query and code service
     * @param rights             SecurityInfoManager privilege check service
     * @param viewModelAssembler DxRegistryReportViewModelAssembler selector view-model assembler
     * @param quickListDao       QuickListDao lookup for available quick lists
     */
    public DxresearchReportController(DiseaseRegistryReportService report,
                                      SecurityInfoManager rights,
                                      DxRegistryReportViewModelAssembler viewModelAssembler,
                                      QuickListDao quickListDao) {
        this.report = report;
        this.rights = rights;
        this.viewModelAssembler = viewModelAssembler;
        this.quickListDao = quickListDao;
    }

    @GetMapping(value = "/report/DxresearchReport", params = "!method")
    public String show(LoggedInInfo user, HttpServletRequest request, Model model) {
        return page(request.getSession(false), List.of(), user, request, model);
    }

    @GetMapping("/report/DxresearchReportSearch")
    public String search(@RequestParam("SearchBy") Status status, @RequestParam("provider_no") String provider,
                         LoggedInInfo user, HttpServletRequest request, Model model) {
        HttpSession session = requireSession(request);
        List<String> providers;
        try {
            providers = report.providers(provider);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        session.setAttribute(STATUS, status);
        model.addAttribute("dxReportUnknownGroup", providers.isEmpty());
        List<DxRegistedPTInfo> patients = providers.isEmpty() ? List.of() : report.patients(status, codes(session), providers);
        if (!patients.isEmpty()) {
            ScopedExportDrafts.putDxRegistry(session, user.getLoggedInProviderNo(), patients)
                    .ifPresent(token -> model.addAttribute("dxExportToken", token));
        }
        return page(session, patients, user, request, model);
    }

    private String page(HttpSession session, List<DxRegistedPTInfo> patients, LoggedInInfo user,
                        HttpServletRequest request, Model model) {
        model.addAttribute("listview", patients);
        model.addAttribute(CODES, codes(session));
        Object status = session == null ? null : session.getAttribute(STATUS);
        model.addAttribute("radiostatus", Objects.requireNonNullElse(status, Status.ALL));
        model.addAttribute("codingSystem", new dxResearchCodingSystem());
        model.addAttribute(REPORT_QUICK_LISTS, new dxQuickListBeanHandler(quickListDao));
        model.addAttribute("page", viewModelAssembler.assemble(user, request));
        return "oscarReport/oscarReportDxReg";
    }

    @SuppressWarnings("unchecked")
    private static List<dxCodeSearchBean> codes(HttpSession session) {
        if (session == null) {
            return List.of();
        }
        return Objects.requireNonNullElse((List<dxCodeSearchBean>) session.getAttribute(CODES), List.of());
    }

    private static HttpSession requireSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return session;
    }

    @PostMapping("/report/DxresearchReportAddCode")
    public String addCode(@RequestParam(required = false) String quickListName, @RequestParam(required = false) String codesystem,
                          @RequestParam(required = false) String codesearch, HttpServletRequest request) {
        HttpSession session = requireSession(request);
        try {
            session.setAttribute(CODES, report.add(codes(session), quickListName, codesystem, codesearch)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- the service returns only codes that a coding system or a stored quick list has
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return OPEN;
    }

    @PostMapping("/report/DxresearchReportClearCodes")
    public String clearCodes(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(CODES);
        }
        return OPEN;
    }

    /** @param exportToken names the list as the user saw it, so another search in a second window does not change the file */
    @PostMapping("/report/DxresearchReportDownload")
    public void download(@RequestParam(ScopedExportDrafts.TOKEN_PARAMETER) String exportToken, LoggedInInfo user,
                         HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!ScopedExportDrafts.isValidTokenFormat(exportToken)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        HttpSession session = requireSession(request);
        List<DxRegistedPTInfo> patients = ScopedExportDrafts.getDxRegistry(session, user.getLoggedInProviderNo(), exportToken)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.GONE));
        Path file = PathValidationUtils.createSecureTempFile("carlos-dx-export-", ".xlsx").toPath();
        try {
            try (OutputStream output = Files.newOutputStream(file)) {
                DxResearchExcel.write(output, patients);
            }
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Content-Disposition",
                    ContentDispositionHeader.attachment("dxResearchReport.xlsx", "dxResearchReport.xlsx"));
            response.setContentLengthLong(Files.size(file));
            Files.copy(file, response.getOutputStream());
        } finally {
            Files.deleteIfExists(file);
        }
    }

    /** The description belongs to the coding system: every chart and report shows it, so only administrators change it. */
    @PostMapping("/report/DxresearchReportEditDescription")
    public String editDescription(@RequestParam String editingCodeType, @RequestParam String editingCodeCode,
                                  @RequestParam String editingCodeDesc, LoggedInInfo user, HttpServletRequest request) {
        if (!rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        if (!report.describe(editingCodeType, editingCodeCode, editingCodeDesc)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        requireSession(request).setAttribute("editingCodeDesc", StringUtils.left(editingCodeDesc, 1000)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- the page of the editor encodes it
        return OPEN;
    }
}
