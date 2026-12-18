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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohFilesViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * Struts 7 action for {@code billing/CA/ON/moveMOHFiles}.
 *
 * <p>Handles listing Ontario MOH EDT return folders, audited attachment downloads from
 * {@code INBOX} and {@code ARCHIVE}, and POST-only archiving and ZIP extraction.</p>
 *
 * @since 2026-12-18
 */
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class OnMohFiles2Action extends ActionSupport {

    public static final String MODEL_ATTRIBUTE = "mohModel";
    public static final String ROLE_NAME_ATTRIBUTE = "__roleName";
    public static final String POST_REQUIRED_MESSAGE = "POST required for MOH file mutation";

    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OnMohFileTransferService transferService;
    private final transient OnMohFilesViewModelAssembler viewModelAssembler;

    @Autowired
    public OnMohFiles2Action(
            SecurityInfoManager securityInfoManager,
            OnMohFileTransferService transferService,
            OnMohFilesViewModelAssembler viewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.transferService = transferService;
        this.viewModelAssembler = viewModelAssembler;
    }

    @SuppressFBWarnings(
            value = {"IMPROPER_UNICODE", "PATH_TRAVERSAL_IN"},
            justification = "HTTP method comparison is ASCII protocol verb check; download target is validated through PathValidationUtils with NOFOLLOW_LINKS")
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        List<String> selectedMohFiles = collectNonBlankValues(request.getParameterValues("mohFile"));
        String unzipFile = request.getParameter("unzipfile");
        boolean hasMohFileMutationIntent = !selectedMohFiles.isEmpty();
        boolean hasUnzipIntent = unzipFile != null && !unzipFile.isBlank();
        boolean hasMutationIntent = hasMohFileMutationIntent || hasUnzipIntent;

        String method = request.getMethod();
        boolean isPost = "POST".equalsIgnoreCase(method);

        if (hasMutationIntent && !isPost) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, POST_REQUIRED_MESSAGE);
            return NONE;
        }

        String folderParam = request.getParameter("folder");
        String downloadParam = request.getParameter("download");

        if (!isPost && !hasMutationIntent && downloadParam != null) {
            return handleDownload(loggedInInfo, folderParam, downloadParam, response);
        }

        Locale locale = resolveLocale(request);
        Optional<OnEdtFolder> parsedFolder = OnEdtFolder.parse(folderParam);
        boolean allowUnzip = false;

        if (hasMutationIntent || isPost) {
            allowUnzip = handlePostMutation(
                    request,
                    folderParam,
                    parsedFolder,
                    selectedMohFiles,
                    hasMohFileMutationIntent,
                    hasUnzipIntent,
                    locale);
        } else if (parsedFolder.isEmpty() && folderParam != null && !folderParam.isBlank()) {
            WebUtils.addErrorMessage(
                    request.getSession(true),
                    transferService.formatMessage(locale, OnMohFileTransferService.MSG_INVALID_FOLDER));
        }

        OnEdtFolder displayFolder = parsedFolder.orElse(OnEdtFolder.INBOX);
        HttpSession session = request.getSession(false);
        HttpSession messageSession = allowUnzip ? request.getSession(true) : session;

        OnMohFilesViewModel model = viewModelAssembler.assemble(
                displayFolder,
                allowUnzip ? unzipFile : null,
                allowUnzip,
                locale,
                messageSession);

        request.setAttribute(MODEL_ATTRIBUTE, model);
        request.setAttribute(ROLE_NAME_ATTRIBUTE, buildRoleName(request.getSession(false)));
        return SUCCESS;
    }

    private String handleDownload(
            LoggedInInfo loggedInInfo,
            String folderParam,
            String downloadParam,
            HttpServletResponse response) throws IOException {
        Optional<OnEdtFolder> parsedFolder = OnEdtFolder.parse(folderParam);
        if (parsedFolder.isEmpty()
                || !parsedFolder.get().providesAccessToFiles()
                || downloadParam.isBlank()
                || downloadParam.startsWith(".")
                || downloadParam.toLowerCase(Locale.ROOT).endsWith(".sh")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        OnEdtFolder folder = parsedFolder.get();
        String configuredDir = folder.resolveConfiguredPath();
        if (configuredDir == null || configuredDir.isBlank()) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return NONE;
        }

        OnMohFileTransferService.DownloadTarget target;
        try {
            String component = PathValidationUtils.validatePathComponent(downloadParam, "MOH report");
            PathValidationUtils.resolveConfiguredDirectory(configuredDir, "MOH folder");
            target = transferService.resolveDownloadTarget(folder, configuredDir, component);
        } catch (SecurityException e) {
            logger.warn("Rejected invalid MOH download request: {}", LogSafe.sanitize(e.getMessage()));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Path targetPath = target.path();
        if (!Files.isRegularFile(targetPath, LinkOption.NOFOLLOW_LINKS)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        LogAction.addLogSynchronous(loggedInInfo, "MOH file download", folder.name());
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(target.component(), "report"));
        response.setContentType("application/octet-stream");

        try (InputStream in = Files.newInputStream(targetPath, LinkOption.NOFOLLOW_LINKS)) {
            in.transferTo(response.getOutputStream());
        }
        return NONE;
    }

    private boolean handlePostMutation(
            HttpServletRequest request,
            String folderParam,
            Optional<OnEdtFolder> parsedFolder,
            List<String> selectedMohFiles,
            boolean hasMohFileMutationIntent,
            boolean hasUnzipIntent,
            Locale locale) {
        List<String> errors = new ArrayList<>();
        List<String> infos = new ArrayList<>();

        if (folderParam == null || folderParam.isBlank()) {
            errors.add(transferService.formatMessage(locale, OnMohFileTransferService.MSG_FOLDER_REQUIRED));
        } else if (parsedFolder.isEmpty()) {
            errors.add(transferService.formatMessage(locale, OnMohFileTransferService.MSG_INVALID_FOLDER));
        }

        if (!hasMohFileMutationIntent && !hasUnzipIntent) {
            errors.add(transferService.formatMessage(locale, OnMohFileTransferService.MSG_FILE_REQUIRED));
        }

        boolean allowUnzip = false;
        if (errors.isEmpty()) {
            OnEdtFolder folder = parsedFolder.get();
            if (hasMohFileMutationIntent) {
                OnMohFileTransferService.ArchiveResult result =
                        transferService.archiveFiles(folder, selectedMohFiles, locale);
                infos.addAll(result.infoMessages());
                errors.addAll(result.errorMessages());
            }
            if (hasUnzipIntent) {
                allowUnzip = true;
            }
        }

        HttpSession session = request.getSession(true);
        for (String error : errors) {
            WebUtils.addErrorMessage(session, error);
        }
        for (String info : infos) {
            WebUtils.addInfoMessage(session, info);
        }
        return allowUnzip;
    }

    private static List<String> collectNonBlankValues(String[] values) {
        if (values == null || values.length == 0) {
            return List.of();
        }
        List<String> filtered = new ArrayList<>(values.length);
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                filtered.add(value);
            }
        }
        return List.copyOf(filtered);
    }

    private static Locale resolveLocale(HttpServletRequest request) {
        String acceptLanguage = request.getHeader("Accept-Language");
        if (acceptLanguage != null && !acceptLanguage.isBlank()) {
            return LocaleUtils.resolveBundleLocale(request);
        }
        Locale requestLocale = request.getLocale();
        return requestLocale != null ? requestLocale : Locale.ENGLISH;
    }

    private static String buildRoleName(HttpSession session) {
        if (session == null) {
            return ",";
        }
        Object userRole = session.getAttribute("userrole");
        Object user = session.getAttribute("user");
        return (userRole != null ? userRole.toString() : "") + "," + (user != null ? user.toString() : "");
    }
}
