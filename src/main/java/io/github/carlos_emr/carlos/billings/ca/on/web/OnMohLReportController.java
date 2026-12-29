/**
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohLReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohLReportViewModelAssembler.AssemblyResult;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingMohReportHtmlComposer;
import io.github.carlos_emr.carlos.billings.ca.on.support.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohLReportViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 Pattern-2 prototype action serving {@code billing/CA/ON/billingLreport}.
 *
 * <p>Enforces {@code _admin.billing} write privilege before validating folder and filename inputs
 * and delegating XML loading to {@link OnMohLReportViewModelAssembler} and its transformation to
 * {@link BillingMohReportHtmlComposer}.</p>
 *
 * @since 2026-12-19
 */
@PageController
public class OnMohLReportController extends PageSupport {

    /** Request attribute storing the immutable {@code OnMohLReportViewModel}. */
    public static final String VIEW_MODEL_ATTR = "mohLReportViewModel";

    /** Request attribute storing a fixed non-PHI read error message when present. */
    public static final String ERROR_MESSAGE_ATTR = "mohLReportError";

    /**
     * Request attribute storing the report as an HTML fragment whose report values are escaped, absent when the
     * report could not be read or built.
     */
    public static final String REPORT_HTML_ATTR = "mohLReportHtml";

    /** Request attribute storing the resolved ISO language code for {@code <html lang>}. */
    public static final String PAGE_LANG_ATTR = "pageLang";

    private static final String INVALID_REQUEST_MESSAGE = "Invalid MOH report request.";
    private static final String STYLESHEET_FOLDER = "/billing/CA/ON/";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OnMohFilenameValidator filenameValidator;
    private final transient OnMohLReportViewModelAssembler viewModelAssembler;

    /**
     * Fallback no-arg constructor for Struts instantiation paths without Spring constructor wiring.
     */
    public OnMohLReportController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(OnMohFilenameValidator.class),
                SpringUtils.getBean(OnMohLReportViewModelAssembler.class));
    }

    /**
     * Constructor-injected entry point for Spring prototype creation and unit testing.
     *
     * @param securityInfoManager SecurityInfoManager privilege verification collaborator
     * @param filenameValidator OnMohFilenameValidator pure-Java MOH filename validator
     * @param viewModelAssembler OnMohLReportViewModelAssembler report reader and view-model builder
     */
    @Autowired
    public OnMohLReportController(
            SecurityInfoManager securityInfoManager,
            OnMohFilenameValidator filenameValidator,
            OnMohLReportViewModelAssembler viewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.filenameValidator = filenameValidator;
        this.viewModelAssembler = viewModelAssembler;
    }

    /**
     * Validates authorization, folder, and filename, populates the immutable view model, and
     * renders {@code billingLreport.jsp}.
     *
     * @return String {@link #SUCCESS} on valid request, or {@link #NONE} after sending HTTP 400
     * @throws IOException if sending an HTTP error response fails
     * @throws SecurityException if the viewer lacks {@code _admin.billing} write privilege
     */
    @RequestMapping(path = "/billing/CA/ON/billingLreport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingLreport.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        OnEdtFolder targetFolder = resolveDirectlyAccessibleFolder(request.getParameter("folder"));
        if (targetFolder == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, INVALID_REQUEST_MESSAGE);
            return NONE;
        }

        String fileName = resolveFileName(request);
        if (!fileName.isEmpty() && !filenameValidator.isValidLReportFilename(fileName)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, INVALID_REQUEST_MESSAGE);
            return NONE;
        }

        AssemblyResult result = viewModelAssembler.assemble(targetFolder, fileName);
        request.setAttribute(VIEW_MODEL_ATTR, result.viewModel());
        if (result.readErrorMessage() != null) {
            request.setAttribute(ERROR_MESSAGE_ATTR, result.readErrorMessage());
            request.removeAttribute(REPORT_HTML_ATTR);
        } else {
            request.removeAttribute(ERROR_MESSAGE_ATTR);
            request.setAttribute(REPORT_HTML_ATTR, composeHtml(request.getServletContext(), result.viewModel()));
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        request.setAttribute(PAGE_LANG_ATTR, locale.getLanguage());

        return SUCCESS;
    }

    /** Applies the WAR's own {@code ES.xsl} or {@code OU.xsl}; {@code null} when there is no report to show. */
    private static String composeHtml(ServletContext context, OnMohLReportViewModel report) throws IOException {
        try (InputStream stylesheet = context.getResourceAsStream(
                STYLESHEET_FOLDER + report.stylesheetName() + ".xsl")) {
            return BillingMohReportHtmlComposer.compose(report.reportXml(), stylesheet).orElse(null);
        }
    }

    private static OnEdtFolder resolveDirectlyAccessibleFolder(String rawFolder) {
        if (rawFolder == null || rawFolder.isBlank()) {
            return OnEdtFolder.INBOX;
        }
        Optional<OnEdtFolder> parsed = OnEdtFolder.parse(rawFolder);
        if (parsed.isEmpty() || !parsed.get().directAccessPermitted()) {
            return null;
        }
        return parsed.get();
    }

    private static String resolveFileName(HttpServletRequest request) {
        Object chainedAttr = request.getAttribute("filename");
        if (chainedAttr != null) {
            return chainedAttr.toString();
        }
        String param = request.getParameter("filename");
        return param == null ? "" : param;
    }
}
