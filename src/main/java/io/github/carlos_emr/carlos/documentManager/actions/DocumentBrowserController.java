/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.DocumentBrowserViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.DocumentBrowserViewModelAssembler.Criteria;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.MultiPageDocDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.ShowDocumentViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ScheduleNav;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The lists of the documents of a patient or a provider, and the pages that show one stored document. The pages read the
 * documents themselves, so everything that decides who sees them is checked here first.
 *
 * @since 2026-04-13
 */
@Controller
public class DocumentBrowserController {

    private static final String DEMOGRAPHIC = "demographic";
    private static final Set<String> OWNERS = Set.of(DEMOGRAPHIC, "provider", "providers");

    private final SecurityInfoManager rights;
    private final DocumentBrowserViewModelAssembler browser;
    private final DocumentReportViewModelAssembler reportAssembler;
    private final ShowDocumentViewModelAssembler showDocumentAssembler;
    private final MultiPageDocDisplayViewModelAssembler multiPageAssembler;

    /**
     * Request fields accepted by {@link #browse}.
     *
     * @param demographicID patient identifier parameter
     * @param categorykey   scope token ({@code private} or {@code public}) or legacy heading
     * @param errorMessage  optional refile error message supplied via redirect query parameter
     * @param viewstatus    document status filter ({@code active}, {@code deleted}, or {@code all})
     * @param view          document type filter
     * @param function      module name ({@code demographic}, {@code provider}, or {@code providers})
     * @param functionid    owner identifier within {@code function}
     * @param winwidth      requested popup width
     * @param winheight     requested popup height
     * @param sortorder     sort order ({@code Content}, {@code Observation}, or {@code Update})
     */
    public record BrowserRequest(String demographicID, String categorykey, String errorMessage, String viewstatus,
            String view, String function, String functionid, String winwidth, String winheight, String sortorder) {
    }

    /**
     * Constructs the controller with its access manager and view model assemblers.
     *
     * @param rights                SecurityInfoManager access checks
     * @param browser               DocumentBrowserViewModelAssembler for {@code documentBrowser.jsp}
     * @param reportAssembler       DocumentReportViewModelAssembler for {@code documentReport.jsp}
     * @param showDocumentAssembler ShowDocumentViewModelAssembler for {@code showDocument.jsp}
     * @param multiPageAssembler    MultiPageDocDisplayViewModelAssembler for {@code MultiPageDocDisplay.jsp}
     */
    public DocumentBrowserController(SecurityInfoManager rights,
            DocumentBrowserViewModelAssembler browser,
            DocumentReportViewModelAssembler reportAssembler,
            ShowDocumentViewModelAssembler showDocumentAssembler,
            MultiPageDocDisplayViewModelAssembler multiPageAssembler) {
        this.rights = rights;
        this.browser = browser;
        this.reportAssembler = reportAssembler;
        this.showDocumentAssembler = showDocumentAssembler;
        this.multiPageAssembler = multiPageAssembler;
    }

    /**
     * The documents of a patient or provider by category. For {@code function=provider}/{@code providers} and private
     * scope, callers may list their own private documents; another provider's private documents require document
     * management read rights ({@code _admin.document} or {@code _admin}).
     *
     * @param browserRequest bound browser request parameters
     * @param user           signed-in provider session
     * @param model          Spring MVC model receiving the {@code page} view model
     * @param request        HTTP request for locale and fallback forward attributes
     * @param response       HTTP response used for refusal status codes
     * @return JSP view name, or {@code null} when refused
     * @throws IOException if sending an error response fails
     */
    @GetOrPostMapping("/documentManager/ViewDocumentBrowser")
    @RequiresPrivilege("_edoc")
    public String browse(@ModelAttribute BrowserRequest browserRequest, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        String category = browserRequest.categorykey();
        if (category == null || category.isBlank()) {
            return refuse(response, "missing categorykey");
        }
        String module = browserRequest.function() != null
                ? browserRequest.function() : attribute(request, "function");
        String moduleId = browserRequest.function() != null
                ? browserRequest.functionid() : attribute(request, "functionid");
        String view = browserRequest.view() != null
                ? browserRequest.view() : attribute(request, "view");
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", LocaleUtils.resolveBundleLocale(request));
        String categoryScope = DocumentBrowserViewModelAssembler.resolveCategoryScope(category, bundle);

        if (EDocUtil.isProviderModule(module)
                && DocumentBrowserViewModelAssembler.SCOPE_PRIVATE.equals(categoryScope)) {
            String targetProviderNo = moduleId == null ? "" : moduleId.trim();
            String currentProviderNo = user == null ? "" : user.getLoggedInProviderNo();
            boolean ownProvider = currentProviderNo != null && !currentProviderNo.isBlank()
                    && currentProviderNo.equals(targetProviderNo);
            if (!ownProvider
                    && !rights.hasPrivilege(user, "_admin.document", SecurityInfoManager.READ, null)
                    && !rights.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN,
                        "unauthorized access to provider private documents");
                return null;
            }
        }

        Criteria criteria = new Criteria(browserRequest.demographicID(), category, browserRequest.errorMessage(),
                browserRequest.viewstatus(), view, module, moduleId, browserRequest.winwidth(),
                browserRequest.winheight(), browserRequest.sortorder());
        model.addAttribute("page", browser.assemble(user, criteria, categoryScope));
        return "documentManager/documentBrowser";
    }

    private static String attribute(HttpServletRequest request, String name) {
        Object value = request.getAttribute(name);
        return value instanceof String text ? text : null;
    }

    /**
     * The documents of a patient or of a provider, with the panel to add one.
     *
     * @param function      whose documents: {@code demographic}, {@code provider} or {@code providers}, in upper or lower
     *                      case; without it the page is empty
     * @param functionId    the patient, or the number of the provider
     * @param appointmentNo the appointment that a new document belongs to
     */
    // FindSecBugs IMPROPER_UNICODE: the word is compared with a closed ASCII list, and any other is refused
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Locale.ROOT; compared with a closed ASCII list, and any other word is refused")
    @GetOrPostMapping("/documentManager/ViewDocumentReport")
    @RequiresPrivilege("_edoc")
    @SuppressWarnings("unchecked")
    public String list(@RequestParam(required = false) String function,
            @RequestParam(name = "functionid", required = false) String functionId,
            @RequestParam(required = false) String appointmentNo,
            LoggedInInfo user, Model model, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String owner = function == null ? null : function.toLowerCase(Locale.ROOT);
        if (owner != null && !OWNERS.contains(owner)) {
            return refuse(response, "invalid function");
        }
        boolean patient = DEMOGRAPHIC.equals(owner);
        Integer demographicNo = patient ? number(functionId) : null;
        if (patient && (demographicNo == null || demographicNo == 0)) {
            return refuse(response, "invalid functionid");
        }
        if (appointmentNo != null && !appointmentNo.isEmpty() && number(appointmentNo) == null) {
            return refuse(response, "invalid appointmentNo");
        }
        if (patient && !rights.isAllowedAccessToPatientRecord(user, demographicNo)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "unauthorized access to patient record");
            return null;
        }
        if (owner != null) {
            // The page compares the word with regard to upper and lower case.
            model.addAttribute("normalizedFunction", owner);
        }
        String module = owner != null ? owner : attribute(request, "function");
        String moduleId = functionId != null ? functionId : attribute(request, "functionid");
        String view = request.getParameter("view") != null ? request.getParameter("view") : attribute(request, "view");
        String mode = attribute(request, "mode") != null ? attribute(request, "mode") : request.getParameter("mode");
        String parentAjaxId = request.getParameter("parentAjaxId") != null
                ? request.getParameter("parentAjaxId") : attribute(request, "parentAjaxId");
        AddEditDocument2Form completedForm = request.getAttribute("completedForm") instanceof AddEditDocument2Form form
                ? form : null;
        Map<String, String> docErrors = request.getAttribute("docerrors") instanceof Map<?, ?> map
                ? (Map<String, String>) map : null;
        Map<String, String> linkErrors = request.getAttribute("linkhtmlerrors") instanceof Map<?, ?> map
                ? (Map<String, String>) map : null;
        DocumentReportViewModelAssembler.Criteria criteria = new DocumentReportViewModelAssembler.Criteria(
                request.getContextPath(),
                module,
                moduleId,
                view,
                request.getParameter("viewstatus"),
                appointmentNo,
                mode,
                request.getParameter("defaultDocType"),
                parentAjaxId,
                request.getParameter("updateParent"),
                ScheduleNav.isActive(request),
                completedForm,
                docErrors,
                linkErrors);
        model.addAttribute("page", reportAssembler.assemble(user, LocaleUtils.resolveBundleLocale(request), criteria));
        return "documentManager/documentReport";
    }

    /** A stored document in the inbox or in a window of its own, to read, file and sign it. */
    @GetOrPostMapping("/documentManager/ViewShowDocument")
    @RequiresPrivilege("_edoc")
    public String show(@RequestParam(name = "segmentID", required = false) String documentNo, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        if (stored(documentNo, user, response) == null) {
            return null;
        }
        boolean inWindow = "true".equals(request.getParameter("inWindow"));
        model.addAttribute("page", showDocumentAssembler.assemble(
                user, LocaleUtils.resolveBundleLocale(request), request.getContextPath(), request.getRemoteAddr(),
                documentNo, request.getParameter("inQueue"), inWindow));
        return "documentManager/showDocument";
    }

    /** A stored document with all its pages below each other. */
    @GetOrPostMapping("/documentManager/ViewMultiPageDocDisplay")
    @RequiresPrivilege("_edoc")
    public String showAllPages(@RequestParam(name = "segmentID", required = false) String documentNo,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        if (stored(documentNo, user, response) == null) {
            return null;
        }
        String demoName = attribute(request, "demoName");
        String resolvedDocNo = documentNo != null ? documentNo : attribute(request, "segmentID");
        String providerNo = attribute(request, "providerNo");
        String searchProviderNo = attribute(request, "searchProviderNo");
        String status = attribute(request, "status");
        if (providerNo == null && searchProviderNo == null && status == null) {
            if (demoName == null) {
                demoName = request.getParameter("demoName");
            }
            providerNo = request.getParameter("providerNo");
            searchProviderNo = request.getParameter("searchProviderNo");
            status = request.getParameter("status");
        }
        model.addAttribute("page", multiPageAssembler.assemble(
                user, LocaleUtils.resolveBundleLocale(request), request.getContextPath(),
                resolvedDocNo, demoName, providerNo, searchProviderNo, status));
        return "documentManager/MultiPageDocDisplay";
    }

    private String stored(String documentNo, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        response.setHeader("Cache-Control", "no-store");
        if (!IncomingDocumentCapacityResponse.positiveId(documentNo)) {
            return refuse(response, "invalid segmentID");
        }
        IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(rights, user, Integer.parseInt(documentNo));
        return documentNo;
    }

    private static String refuse(HttpServletResponse response, String reason) throws IOException {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, reason);
        return null;
    }

    /** @return the number, or null for everything that is not written with the digits 0 to 9 or is too large */
    private static Integer number(String value) {
        if (value == null || !value.matches("[0-9]{1,10}")) {
            return null;
        }
        long parsed = Long.parseLong(value);
        return parsed > Integer.MAX_VALUE ? null : (int) parsed;
    }
}
