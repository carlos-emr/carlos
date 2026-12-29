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
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.report.export.DxResearchExcel;
import io.github.carlos_emr.carlos.report.export.ScopedExportDrafts;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.owasp.encoder.Encode;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.commn.dao.AbstractCodeSystemDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.DxRegistedPTInfo;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.dxresearch.bean.dxCodeSearchBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListItemsHandler;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;


/**
 * @author toby
 */
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class DxresearchReportController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private static final String LIST_VIEW = "listview";
    /** Request attribute holding the opaque export draft token for {@code oscarReportDxReg.jsp}. */
    public static final String EXPORT_TOKEN_ATTRIBUTE = "dxExportToken";
    private final static String SUCCESS = "success";
    /** The {@code method} value that writes a code description; POST only. */
    static final String EDIT_DESC_METHOD = "editDesc";
    private final DxresearchDAO dxresearchdao;
    private final MyGroupDao mygroupdao;

    /**
     * Allowlist of valid values for the {@code radiovaluestatus} session attribute.
     * Note: "patientRegistedDistincted" is an intentional legacy identifier used consistently
     * across this Action class and the companion JSP (oscarReportDxReg.jsp). Changing it
     * would require a coordinated rename of both server-side method names and JSP references,
     * and is therefore preserved as-is to avoid breakage.
     */
    private static final Set<String> VALID_STATUS_VALUES = Set.of(
            "patientRegistedAll",
            "patientRegistedDistincted",
            "patientRegistedDeleted",
            "patientRegistedActive",
            "patientRegistedResolve"
    );

    /** Provider number: alphanumeric 1-6 characters (matches {@code provider} table VARCHAR(6)), or {@code *} for "All Providers" (DAO treats {@code *} as wildcard to include every provider's patients). */
    private static final Pattern PROVIDER_NO_PATTERN = Pattern.compile("^([a-zA-Z0-9]{1,6}|\\*)$");

    /** Prefix used by the JSP provider selector for provider group expansion. */
    private static final String GROUP_PREFIX = "_grp_";

    /**
     * Request attribute holding the quick-list names the report's "Add Dx QuickList" selector
     * offers, none of them marked selected.
     *
     * <p>Deliberately not the session's {@code allQuickLists}: the patient Disease Registry
     * ({@code DxSetupResearchController}) stores a per-provider handler there with a default list
     * marked selected. While the report rendered that handler, its selector came back preselected
     * after any re-render, and the next single-code Add posted the whole list with it (issue #4547).
     */
    static final String REPORT_QUICK_LISTS = "dxReportQuickLists";

    /** Request attribute set when the chosen group has no providers, so that no search was made. */
    static final String UNKNOWN_GROUP = "dxReportUnknownGroup";

    /** Diagnostic code: alphanumeric with dots, 1-10 characters (e.g. ICD-9 "250.0"). Intentionally permissive — DAO lookup rejects unknown codes. */
    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-zA-Z0-9.]{1,10}$");
    private final CodingSystemManager codingSystemManager;

    public DxresearchReportController(SecurityInfoManager securityInfoManager, DxresearchDAO dxresearchdao,
            MyGroupDao mygroupdao, CodingSystemManager codingSystemManager) {
        this.securityInfoManager = securityInfoManager;
        this.dxresearchdao = dxresearchdao;
        this.mygroupdao = mygroupdao;
        this.codingSystemManager = codingSystemManager;
    }

    /**
     * Validates the {@code provider_no} request parameter and returns the resolved
     * list of provider numbers. Provider numbers are alphanumeric (1-6 chars) or
     * {@code *} (all providers). A value with {@link #GROUP_PREFIX} names a provider group. Group
     * names are free text (the group pages store any), so the name is looked up, not checked.
     *
     * @return list of provider numbers, empty when no such group has providers, or {@code null} if the
     *         parameter is missing or invalid
     */
    private List<String> getValidatedProviderNoList(HttpServletRequest request) {
        String providerNo = request.getParameter("provider_no");
        if (providerNo == null || providerNo.isEmpty()) {
            return null;
        }

        List<String> providerNoList = new ArrayList<>();
        if (providerNo.startsWith(GROUP_PREFIX)) {
            List<String> groupDoctors = mygroupdao.getGroupDoctors(providerNo.substring(GROUP_PREFIX.length()));
            if (groupDoctors != null) {
                providerNoList.addAll(groupDoctors);
            }
        } else {
            if (!PROVIDER_NO_PATTERN.matcher(providerNo).matches()) {
                return null;
            }
            providerNoList.add(providerNo);
        }
        return providerNoList;
    }

    /**
     * Validates the {@code provider_no} request parameter and returns the bare
     * provider number (with {@link #GROUP_PREFIX} stripped if present).
     * Used by {@link #patientExcelReport} which needs the single value, not a list.
     *
     * @return validated provider number string, or {@code null} if invalid
     */
    private String getValidatedProviderNo(HttpServletRequest request) {
        String providerNo = request.getParameter("provider_no");
        if (providerNo == null || providerNo.isEmpty()) {
            return null;
        }

        if (providerNo.startsWith(GROUP_PREFIX)) {
            return providerNo.substring(GROUP_PREFIX.length());
        } else {
            if (!PROVIDER_NO_PATTERN.matcher(providerNo).matches()) {
                return null;
            }
            return providerNo;
        }
    }

    @RequestMapping(path = "/report/DxresearchReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportDxReg.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }

        String method = request.getParameter("method");
        // editDesc rewrites a coding system's description for every chart and report that shows the
        // code, and its only form (editCodeDesc.jsp) posts it. The method name starts with no verb
        // HttpMethodGuardFilter knows, and a GET carries no CSRF token, so a link alone could reach the
        // write: refuse it before dispatch (issue #3394). The reports themselves stay open to GET.
        if (EDIT_DESC_METHOD.equals(method)) {
            if (!"POST".equals(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
            // Only administrators may rewrite the reference data shown across charts.
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null)) {
                throw new SecurityException("missing required sec object (_admin)");
            }
        }

        String result = dispatch(request, response, method);
        if (SUCCESS.equals(result)) {
            // Built for every render of oscarReportDxReg.jsp, never kept in the session: see
            // REPORT_QUICK_LISTS. A list created elsewhere appears on the next render.
            request.setAttribute(REPORT_QUICK_LISTS, new dxQuickListBeanHandler());
        }
        return result;
    }

    /**
     * Routes the {@code method} parameter to its handler. Without one, opens the report with no
     * results and the previously chosen status filter, when it is still a valid one.
     *
     * @return the handler's result; {@code success} renders {@code oscarReportDxReg.jsp}
     */
    private String dispatch(HttpServletRequest request, HttpServletResponse response,
            String method) throws IOException {
        if ("patientRegistedAll".equals(method)) {
            return patientRegistedAll(request);
        } else if ("patientExcelReport".equals(method)) {
            return patientExcelReport(request, response);
        } else if ("patientRegistedDistincted".equals(method)) {
            return patientRegistedDistincted(request);
        } else if ("patientRegistedDeleted".equals(method)) {
            return patientRegistedDeleted(request);
        } else if ("patientRegistedActive".equals(method)) {
            return patientRegistedActive(request);
        } else if ("patientRegistedResolve".equals(method)) {
            return patientRegistedResolve(request);
        } else if (EDIT_DESC_METHOD.equals(method)) {
            return editDesc(request);
        } else if ("addSearchCode".equals(method)) {
            return addSearchCode(request);
        } else if ("clearSearchCode".equals(method)) {
            return clearSearchCode(request);
        }

        request.setAttribute(LIST_VIEW, new ArrayList<DxRegistedPTInfo>());
        request.getSession().removeAttribute(LIST_VIEW);
        dxResearchCodingSystem codingSys = new dxResearchCodingSystem();
        request.getSession().setAttribute("codingSystem", codingSys); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- new coding system reference object, no user input
        // Whitelist-validate the existing session value before writing it back (CWE-501).
        // If the value is null or not in the allowlist, remove it from session so that the
        // JSP fallback defaults to "patientRegistedAll" (see oscarReportDxReg.jsp).
        String radiovaluestatus = (String) request.getSession().getAttribute("radiovaluestatus");
        if (radiovaluestatus != null && VALID_STATUS_VALUES.contains(radiovaluestatus)) {
            request.getSession().setAttribute("radiovaluestatus", radiovaluestatus); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- allowlist-validated against VALID_STATUS_VALUES set
        } else {
            request.getSession().removeAttribute("radiovaluestatus");
        }
        return SUCCESS;
    }

    @SuppressWarnings("unchecked")
    private void publishCohortResults(HttpServletRequest request, List patientInfo, String statusValue) {
        List<DxRegistedPTInfo> rows = new ArrayList<>();
        if (patientInfo != null) {
            for (Object item : patientInfo) {
                if (item instanceof DxRegistedPTInfo info) {
                    rows.add(info);
                }
            }
        }
        request.setAttribute(LIST_VIEW, rows);
        request.setAttribute("radiovaluestatus", statusValue);
        request.getSession().removeAttribute(LIST_VIEW);
        request.getSession().setAttribute("Counter", rows.size()); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- integer derived from list size
        request.getSession().setAttribute("radiovaluestatus", statusValue); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- hardcoded string literal
        if (!rows.isEmpty()) {
            ScopedExportDrafts.putDxRegistry(request.getSession(), currentProviderNo(request), rows)
                    .ifPresent(token -> request.setAttribute(EXPORT_TOKEN_ATTRIBUTE, token));
        }
    }

    /** Shows no results and says why; the DAO would refuse an empty provider list. */
    private String unknownGroup(HttpServletRequest request, String statusValue) {
        request.setAttribute(UNKNOWN_GROUP, Boolean.TRUE);
        publishCohortResults(request, null, statusValue);
        return SUCCESS;
    }

    private String currentProviderNo(HttpServletRequest request) {
        return Optional.ofNullable(LoggedInInfo.getLoggedInInfoFromSession(request))
                .map(LoggedInInfo::getLoggedInProviderNo)
                .orElse(null);
    }

    public String patientRegistedAll(HttpServletRequest request) {

        List<String> providerNoList = getValidatedProviderNoList(request);
        if (providerNoList == null) {
            return ERROR;
        }
        if (providerNoList.isEmpty()) {
            return unknownGroup(request, "patientRegistedAll");
        }

        List codeSearch = (List) request.getSession().getAttribute("codeSearch");
        List patientInfo = dxresearchdao.patientRegistedAll(codeSearch, providerNoList);
        publishCohortResults(request, patientInfo, "patientRegistedAll");
        return SUCCESS;
    }

    /**
     * Downloads the token-bound Dx Research patient cohort as a completed XLSX file.
     * Invalid provider or token parameters return HTTP 400; expired or unknown drafts return
     * HTTP 410; generation failures return HTTP 500 before an attachment is sent. The action's
     * entry point retains the report privilege check.
     *
     * @return String {@link #NONE}, because the response is written directly or an HTTP error is sent
     * @throws IOException if the servlet container cannot send an error response
     */
    public String patientExcelReport(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (getValidatedProviderNo(request) == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String exportToken = request.getParameter(ScopedExportDrafts.TOKEN_PARAMETER);
        if (!ScopedExportDrafts.isValidTokenFormat(exportToken)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Optional<List<DxRegistedPTInfo>> draft = ScopedExportDrafts.getDxRegistry(
                request.getSession(false), currentProviderNo(request), exportToken);
        if (draft.isEmpty()) {
            response.sendError(HttpServletResponse.SC_GONE);
            return NONE;
        }
        Path file = null;
        try {
            List<DxRegistedPTInfo> patients = draft.get();
            file = io.github.carlos_emr.carlos.utility.PathValidationUtils
                    .createSecureTempFile("carlos-dx-export-", ".xlsx").toPath();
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
        } catch (Exception e) {
            MiscUtils.getLogger().error("Dx Research Excel export failed ({})", e.getClass().getName());
            if (!response.isCommitted()) {
                response.reset();
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        } finally {
            if (file != null) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException cleanupError) {
                    MiscUtils.getLogger().warn("Could not remove temporary export file");
                }
            }
        }
        return NONE;
    }

    public String patientRegistedDistincted(HttpServletRequest request) {

        List<String> providerNoList = getValidatedProviderNoList(request);
        if (providerNoList == null) {
            return ERROR;
        }
        if (providerNoList.isEmpty()) {
            return unknownGroup(request, "patientRegistedDistincted");
        }

        List codeSearch = (List) request.getSession().getAttribute("codeSearch");
        List patientInfo = dxresearchdao.patientRegistedDistincted(codeSearch, providerNoList);
        publishCohortResults(request, patientInfo, "patientRegistedDistincted");
        return SUCCESS;
    }

    public String patientRegistedDeleted(HttpServletRequest request) {

        List<String> providerNoList = getValidatedProviderNoList(request);
        if (providerNoList == null) {
            return ERROR;
        }
        if (providerNoList.isEmpty()) {
            return unknownGroup(request, "patientRegistedDeleted");
        }

        List codeSearch = (List) request.getSession().getAttribute("codeSearch");
        List patientInfo = dxresearchdao.patientRegistedDeleted(codeSearch, providerNoList);
        publishCohortResults(request, patientInfo, "patientRegistedDeleted");
        return SUCCESS;
    }

    public String patientRegistedActive(HttpServletRequest request) {

        List<String> providerNoList = getValidatedProviderNoList(request);
        if (providerNoList == null) {
            return ERROR;
        }
        if (providerNoList.isEmpty()) {
            return unknownGroup(request, "patientRegistedActive");
        }

        List codeSearch = (List) request.getSession().getAttribute("codeSearch");
        List patientInfo = dxresearchdao.patientRegistedActive(codeSearch, providerNoList);
        publishCohortResults(request, patientInfo, "patientRegistedActive");
        return SUCCESS;
    }

    public String patientRegistedResolve(HttpServletRequest request) {

        List<String> providerNoList = getValidatedProviderNoList(request);
        if (providerNoList == null) {
            return ERROR;
        }
        if (providerNoList.isEmpty()) {
            return unknownGroup(request, "patientRegistedResolve");
        }

        List codeSearch = (List) request.getSession().getAttribute("codeSearch");
        List patientInfo = dxresearchdao.patientRegistedResolve(codeSearch, providerNoList);
        publishCohortResults(request, patientInfo, "patientRegistedResolve");
        return SUCCESS;
    }

    public String editDesc(HttpServletRequest request) {
        String editingCodeType = request.getParameter("editingCodeType");
        String editingCodeCode = request.getParameter("editingCodeCode");
        String editingCodeDesc = request.getParameter("editingCodeDesc");

        dxQuickListItemsHandler.updatePatientCodeDesc(editingCodeType, editingCodeCode, editingCodeDesc);

        // Length-limit before storing in session to avoid unbounded session storage; output encoding is applied at render time in the JSP.
        editingCodeDesc = editingCodeDesc != null && editingCodeDesc.length() > 1000 ? editingCodeDesc.substring(0, 1000) : editingCodeDesc;
        request.getSession().setAttribute("editingCodeDesc", editingCodeDesc); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- raw value is stored intentionally and output encoding is applied at render time

        return SUCCESS;
    }

    @SuppressWarnings("unchecked")
    public String addSearchCode(HttpServletRequest request) {

        String quickListName = this.getQuickListName();
        List<dxCodeSearchBean> codeSearch = new ArrayList<>(dxresearchdao.getQuickListItems(quickListName));
        String codeSingle = request.getParameter("codesearch");
        String codeSystem = request.getParameter("codesystem");
        dxCodeSearchBean newAddition = null;

        // Validate diagnostic code format (alphanumeric with dots, 1-10 chars)
        if (codeSingle != null && !codeSingle.isEmpty() && !CODE_PATTERN.matcher(codeSingle).matches()) {
            return ERROR;
        }

        // check the code
        String codeDescription = null;

        if (codeSystem != null && !codeSystem.isEmpty()) {
            // Whitelist codeSystem against the known coding-system enum to prevent trust
            // boundary violation (CWE-501) before storing request data in session.
            String normalizedCodeSystem = codeSystem.toLowerCase(Locale.ROOT).trim();
            try {
                // Use valueOf() as an allowlist check; the result is intentionally discarded —
                // only validation is needed here, and getCodeDescription() accepts the String form.
                AbstractCodeSystemDao.codingSystem.valueOf(normalizedCodeSystem);
                codeDescription = codingSystemManager.getCodeDescription(normalizedCodeSystem, codeSingle);
            } catch (IllegalArgumentException ignored) {
                MiscUtils.getLogger().warn("addSearchCode: rejected unrecognised coding system: {}",
                        Encode.forJava(codeSystem));
            }
        }

        if (codeDescription != null && !codeDescription.isEmpty()) {
            newAddition = new dxCodeSearchBean();
            newAddition.setType(codeSystem.toLowerCase(Locale.ROOT).trim());
            newAddition.setDxSearchCode(codeSingle);
            newAddition.setDescription(codeDescription);
        }

        if (request.getSession().getAttribute("codeSearch") != null) {
            List<dxCodeSearchBean> existcodeSearch = (List<dxCodeSearchBean>) request.getSession().getAttribute("codeSearch");
            codeSearch.addAll(existcodeSearch);
        }
        if (newAddition != null) {
            codeSearch.add(newAddition);
        }

        // Applying a list repeatedly, or combining it with an individual code,
        // must not duplicate report criteria. The coding system is part of the key.
        Map<SearchCodeKey, dxCodeSearchBean> uniqueCodes = new LinkedHashMap<>();
        for (dxCodeSearchBean code : codeSearch) {
            uniqueCodes.putIfAbsent(new SearchCodeKey(code.getType(), code.getDxSearchCode()), code);
        }
        codeSearch = new ArrayList<>(uniqueCodes.values());

        request.getSession().setAttribute("codeSearch", codeSearch); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- codeSystem allowlisted via enum valueOf(); codeSingle validated by CODE_PATTERN; codeDescription from DAO lookup
        return SUCCESS;
    }

    public String clearSearchCode(HttpServletRequest request) {

        List<?> codes = (List<?>) request.getSession().getAttribute("codeSearch");
        if (codes != null && !codes.isEmpty()) {
            codes.clear();
        } else {
            codes = null;
        }

        request.getSession().setAttribute("codeSearch", codes); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- cleared list from existing session attribute, no new user input

        return SUCCESS;
    }

    private record SearchCodeKey(String codingSystem, String code) {
        private SearchCodeKey {
            // Code lookup is case-insensitive; preserve the original bean for display.
            code = code == null ? null : code.toUpperCase(Locale.ROOT);
        }
    }

    @FormField
    private String quickListName;

    public String getQuickListName() {
        return quickListName;
    }

    public void setQuickListName(String quickListName) {
        this.quickListName = quickListName;
    }
}
