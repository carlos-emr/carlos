/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFilenameValidator;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFilesViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * Struts 7 action for Ontario MOH return-files listing, downloading, archiving, and ZIP
 * extraction ({@code billing/CA/ON/moveMOHFiles}).
 *
 * @since 2026-12-18
 */
@Component(OnMohFiles2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class OnMohFiles2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "onMohFiles2Action";
    public static final String MODEL_ATTRIBUTE = "mohModel";
    public static final String ROLE_NAME_ATTRIBUTE = "__roleName";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OnMohFileTransferService transferService;
    private final transient OnMohFilesViewModelAssembler assembler;

    public OnMohFiles2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(OnMohFileTransferService.class),
                SpringUtils.getBean(OnMohFilesViewModelAssembler.class));
    }

    @Autowired
    public OnMohFiles2Action(
            SecurityInfoManager securityInfoManager,
            OnMohFileTransferService transferService,
            OnMohFilesViewModelAssembler assembler) {
        this.securityInfoManager = securityInfoManager;
        this.transferService = transferService;
        this.assembler = assembler;
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "HTTP method check against ASCII POST token")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);

        List<String> selectedFiles = collectNonBlankParameters(request.getParameterValues("mohFile"));
        String unzipFile = request.getParameter("unzipfile");
        boolean hasMohFileMutationIntent = !selectedFiles.isEmpty();
        boolean hasUnzipIntent = unzipFile != null && !unzipFile.isBlank();
        boolean hasMutationIntent = hasMohFileMutationIntent || hasUnzipIntent;
        boolean isPost = "POST".equalsIgnoreCase(request.getMethod());

        if (hasMutationIntent && !isPost) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        if (!hasMutationIntent && !isPost && request.getParameter("download") != null) {
            transferService.streamDownload(
                    loggedInInfo, request.getParameter("folder"), request.getParameter("download"), response);
            return NONE;
        }

        String folderParam = request.getParameter("folder");
        Optional<OnEdtFolder> resolvedFolderOpt = OnEdtFolder.fromFolderParam(folderParam);
        HttpSession session = request.getSession();
        boolean allowUnzip = false;
        boolean recordInvalidGetFolder = false;

        if (hasMutationIntent || isPost) {
            boolean folderValid = true;
            if (folderParam == null || folderParam.isBlank()) {
                folderValid = false;
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.folderRequired"));
            } else if (resolvedFolderOpt.isEmpty()) {
                folderValid = false;
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.invalidFolder"));
            }

            if (!hasMohFileMutationIntent && !hasUnzipIntent) {
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.fileRequired"));
            } else if (folderValid) {
                if (hasMohFileMutationIntent) {
                    transferService.archiveFiles(resolvedFolderOpt.get(), selectedFiles, locale, session);
                }
                if (hasUnzipIntent) {
                    allowUnzip = true;
                }
            }
        } else {
            recordInvalidGetFolder = true;
        }

        OnMohFilesViewModel model = assembler.assemble(
                resolvedFolderOpt.orElse(null),
                folderParam,
                recordInvalidGetFolder,
                allowUnzip,
                unzipFile,
                locale,
                session);

        request.setAttribute(MODEL_ATTRIBUTE, model);
        request.setAttribute(ROLE_NAME_ATTRIBUTE, buildRoleName(request.getSession(false)));
        return SUCCESS;
    }

    private static List<String> collectNonBlankParameters(String[] rawValues) {
        if (rawValues == null || rawValues.length == 0) {
            return List.of();
        }
        List<String> result = new ArrayList<>(rawValues.length);
        for (String value : rawValues) {
            if (value != null && !value.isBlank()) {
                result.add(value);
            }
        }
        return result;
    }

    private static String buildRoleName(HttpSession session) {
        if (session == null) {
            return ",";
        }
        Object userrole = session.getAttribute("userrole");
        Object user = session.getAttribute("user");
        return (userrole != null ? userrole.toString() : "")
                + ","
                + (user != null ? user.toString() : "");
    }
}
