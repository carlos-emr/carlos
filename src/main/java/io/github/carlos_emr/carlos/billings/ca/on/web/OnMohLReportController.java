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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohLReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohLReportViewModelAssembler.AssemblyResult;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingMohReportHtmlComposer;
import io.github.carlos_emr.carlos.billings.ca.on.support.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohLReportViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Shows an outside use report or an enrolment summary of the Ministry of Health, a file of the kind {@code L}. The
 * list of the files opens it with the folder and the name of the file; the upload of a report forwards to it, with the
 * name under which the file was stored in the inbox.
 *
 * @since 2026-12-19
 */
@Controller
public class OnMohLReportController {

    /** Request attribute storing the immutable {@code OnMohLReportViewModel}. */
    public static final String VIEW_MODEL_ATTR = "mohLReportViewModel";

    /** Request attribute storing a fixed non-PHI read error message when present. */
    public static final String ERROR_MESSAGE_ATTR = "mohLReportError";

    /**
     * Request attribute storing the report as an HTML fragment whose report values are escaped, absent when the
     * report could not be read or built.
     */
    public static final String REPORT_HTML_ATTR = "mohLReportHtml";

    /**
     * Request attribute storing the structured report view model for safe JSTL rendering, absent when the
     * report could not be read or built.
     */
    public static final String REPORT_CONTENT_ATTR = "mohLReport";

    /** Request attribute storing the resolved ISO language code for {@code <html lang>}. */
    public static final String PAGE_LANG_ATTR = "pageLang";

    private static final String INVALID_REQUEST_MESSAGE = "Invalid MOH report request.";
    private static final String STYLESHEET_FOLDER = "/billing/CA/ON/";

    private final OnMohFilenameValidator filenameValidator;
    private final OnMohLReportViewModelAssembler viewModelAssembler;

    public OnMohLReportController(
            OnMohFilenameValidator filenameValidator,
            OnMohLReportViewModelAssembler viewModelAssembler) {
        this.filenameValidator = filenameValidator;
        this.viewModelAssembler = viewModelAssembler;
    }

    /**
     * @param folder   the inbox, also if it is missing, or the archive; the other folders are not shown
     * @param filename the name of the file; a name that a forward brings along goes first
     */
    @GetOrPostMapping("/billing/CA/ON/billingLreport")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String show(@RequestParam(required = false) String folder,
            @RequestParam(required = false, defaultValue = "") String filename, Locale locale,
            HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        OnEdtFolder source = resolveDirectlyAccessibleFolder(folder);
        String name = request.getAttribute("filename") instanceof String stored ? stored : filename;
        if (source == null || !name.isEmpty() && !filenameValidator.isValidLReportFilename(name)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, INVALID_REQUEST_MESSAGE);
            return null;
        }

        AssemblyResult result = viewModelAssembler.assemble(source, name);
        model.addAttribute(VIEW_MODEL_ATTR, result.viewModel());
        model.addAttribute(PAGE_LANG_ATTR, locale.getLanguage());
        if (result.readErrorMessage() != null) {
            model.addAttribute(ERROR_MESSAGE_ATTR, result.readErrorMessage());
        } else {
            model.addAttribute(REPORT_HTML_ATTR, composeHtml(request.getServletContext(), result.viewModel()));
            model.addAttribute(REPORT_CONTENT_ATTR, BillingMohReportHtmlComposer.composeContent(
                    result.viewModel().reportXml(), "OU".equals(result.viewModel().stylesheetName())).orElse(null));
        }
        return "billing/CA/ON/billingLreport";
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
        return OnEdtFolder.parse(rawFolder).filter(OnEdtFolder::directAccessPermitted).orElse(null);
    }
}
