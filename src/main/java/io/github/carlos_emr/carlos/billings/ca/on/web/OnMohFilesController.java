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
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohFilesViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService.ArchiveOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.support.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 Pattern-2 prototype action serving {@code billing/CA/ON/moveMOHFiles}.
 *
 * <p>Handles listing of Ontario MOH EDT folders, secure file download on GET, and archiving or
 * unzipping exclusively on POST after verifying {@code _admin.billing} write privilege.</p>
 *
 * @since 2026-12-19
 */
@PageController
public class OnMohFilesController extends PageSupport {

    /** Request attribute storing the immutable {@code OnMohFilesViewModel}. */
    public static final String VIEW_MODEL_ATTR = "mohFilesViewModel";

    /** Request attribute storing the session-derived role string for JSP defense-in-depth checks. */
    public static final String ROLE_NAME_ATTR = "roleName";

    /** Request attribute storing the resolved ISO language code for {@code <html lang>}. */
    public static final String PAGE_LANG_ATTR = "pageLang";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OnMohFileTransferService fileTransferService;
    private final transient OnMohFilesViewModelAssembler viewModelAssembler;

    /**
     * Fallback no-arg constructor for Struts instantiation paths without Spring constructor wiring.
     */
    public OnMohFilesController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(OnMohFileTransferService.class),
                SpringUtils.getBean(OnMohFilesViewModelAssembler.class));
    }

    /**
     * Constructor-injected entry point for Spring prototype creation and unit testing.
     *
     * @param securityInfoManager SecurityInfoManager privilege verification collaborator
     * @param fileTransferService OnMohFileTransferService download and archive transfer collaborator
     * @param viewModelAssembler OnMohFilesViewModelAssembler directory snapshot and view-model builder
     */
    @Autowired
    public OnMohFilesController(
            SecurityInfoManager securityInfoManager,
            OnMohFileTransferService fileTransferService,
            OnMohFilesViewModelAssembler viewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.fileTransferService = fileTransferService;
        this.viewModelAssembler = viewModelAssembler;
    }

    /**
     * Authorizes the request, enforces POST for mutations, handles GET downloads, or renders the
     * Ontario MOH EDT folder view.
     *
     * @return String {@link #SUCCESS} to render {@code viewMOHFiles.jsp}, or {@link #NONE} for direct responses
     * @throws IOException if writing an HTTP error or file stream fails
     * @throws SecurityException if the viewer lacks {@code _admin.billing} write privilege
     */
    @RequestMapping(path = "/billing/CA/ON/moveMOHFiles", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        List<String> selectedFiles = collectNonBlankValues(request.getParameterValues("mohFile"));
        String unzipFile = request.getParameter("unzipfile");
        boolean hasUnzipIntent = unzipFile != null && !unzipFile.isBlank();
        boolean hasMutationIntent = !selectedFiles.isEmpty() || hasUnzipIntent;
        boolean isPost = isPostMethod(request.getMethod());

        if (!isPost && hasMutationIntent) {
            response.setHeader("Allow", "POST");
            response.sendError(
                    HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                    "POST is required for MOH file modifications.");
            return NONE;
        }

        String downloadParam = request.getParameter("download");
        if (!isPost && downloadParam != null) {
            OnEdtFolder downloadFolder = resolveFolderForDownload(request.getParameter("folder"));
            fileTransferService.downloadFile(downloadFolder, downloadParam, loggedInInfo, response);
            return NONE;
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String folderParam = request.getParameter("folder");
        HttpSession session = request.getSession(true);
        OnEdtFolder displayFolder = OnEdtFolder.INBOX;
        boolean performUnzip = false;

        if (isPost) {
            if (folderParam == null || folderParam.isBlank()) {
                WebUtils.addErrorMessage(
                        session,
                        OnMohFileTransferService.formatLocalized(
                                locale, "billing.moveMohFiles.error.folderRequired"));
            } else {
                Optional<OnEdtFolder> parsed = OnEdtFolder.parse(folderParam);
                if (parsed.isEmpty()) {
                    WebUtils.addErrorMessage(
                            session,
                            OnMohFileTransferService.formatLocalized(
                                    locale, "billing.moveMohFiles.error.invalidFolder"));
                } else {
                    displayFolder = parsed.get();
                    if (!hasMutationIntent) {
                        WebUtils.addErrorMessage(
                                session,
                                OnMohFileTransferService.formatLocalized(
                                        locale, "billing.moveMohFiles.error.fileRequired"));
                    } else {
                        if (!selectedFiles.isEmpty()) {
                            ArchiveOutcome outcome = fileTransferService.archiveFiles(
                                    displayFolder, selectedFiles, locale);
                            for (String errorMsg : outcome.errorMessages()) {
                                WebUtils.addErrorMessage(session, errorMsg);
                            }
                            for (String infoMsg : outcome.infoMessages()) {
                                WebUtils.addInfoMessage(session, infoMsg);
                            }
                        }
                        if (hasUnzipIntent) {
                            if (displayFolder.directAccessPermitted()) {
                                performUnzip = true;
                            } else {
                                WebUtils.addErrorMessage(
                                        session,
                                        OnMohFileTransferService.formatLocalized(
                                                locale, "billing.moveMohFiles.error.invalidFolder"));
                            }
                        }
                    }
                }
            }
        } else if (folderParam != null && !folderParam.isBlank()) {
            Optional<OnEdtFolder> parsed = OnEdtFolder.parse(folderParam);
            if (parsed.isEmpty()) {
                WebUtils.addErrorMessage(
                        session,
                        OnMohFileTransferService.formatLocalized(
                                locale, "billing.moveMohFiles.error.invalidFolder"));
                displayFolder = OnEdtFolder.INBOX;
            } else {
                displayFolder = parsed.get();
            }
        }

        OnMohFilesViewModel viewModel = viewModelAssembler.assemble(
                displayFolder, unzipFile, performUnzip, locale, session);
        request.setAttribute(VIEW_MODEL_ATTR, viewModel);
        request.setAttribute(ROLE_NAME_ATTR, buildRoleName(session));
        request.setAttribute(PAGE_LANG_ATTR, locale.getLanguage());
        return SUCCESS;
    }

    private static boolean isPostMethod(String method) {
        return method != null && "POST".equals(method.toUpperCase(Locale.ROOT));
    }

    private static List<String> collectNonBlankValues(String[] rawValues) {
        if (rawValues == null || rawValues.length == 0) {
            return List.of();
        }
        List<String> filtered = new ArrayList<>(rawValues.length);
        for (String value : rawValues) {
            if (value != null && !value.isBlank()) {
                filtered.add(value);
            }
        }
        return filtered;
    }

    private static OnEdtFolder resolveFolderForDownload(String rawFolder) {
        if (rawFolder == null || rawFolder.isBlank()) {
            return OnEdtFolder.INBOX;
        }
        return OnEdtFolder.parse(rawFolder).orElse(null);
    }

    private static String buildRoleName(HttpSession session) {
        if (session == null) {
            return ",";
        }
        Object userRole = session.getAttribute("userrole");
        Object user = session.getAttribute("user");
        return (userRole != null ? userRole.toString() : "")
                + ","
                + (user != null ? user.toString() : "");
    }
}
