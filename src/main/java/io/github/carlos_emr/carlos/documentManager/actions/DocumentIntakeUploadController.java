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
package io.github.carlos_emr.carlos.documentManager.actions;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadCommand;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadOutcome;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadService;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 action handling {@code documentManager/documentUpload} multipart uploads
 * and per-user upload preference saves.
 *
 * @since 2026-12-19
 */
@PageController
public class DocumentIntakeUploadController extends PageSupport implements UploadReceiver {

    private static final String METHOD_EXECUTE_UPLOAD = "executeUpload";
    private static final String METHOD_SET_UPLOAD_DESTINATION = "setUploadDestination";
    private static final String METHOD_SET_UPLOAD_INCOMING_FOLDER = "setUploadIncomingDocumentFolder";
    private static final String PART_FILEDATA = "filedata";
    private static final String PART_DOC_FILE = "docFile";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient DocumentUploadService documentUploadService;
    private final transient NioFileManager nioFileManager;

    private File filedata;
    private String filedataFileName;
    private String filedataContentType;

    private File docFile;
    private String docFileFileName;
    private String docFileContentType;

    /**
     * Constructs the action with Spring-managed collaborators.
     *
     * @param securityInfoManager security privilege evaluator
     * @param documentUploadService clean-room document upload service
     * @param nioFileManager temporary file cleanup manager
     */
    public DocumentIntakeUploadController(
            SecurityInfoManager securityInfoManager,
            DocumentUploadService documentUploadService,
            NioFileManager nioFileManager) {
        this.securityInfoManager = securityInfoManager;
        this.documentUploadService = documentUploadService;
        this.nioFileManager = nioFileManager;
    }

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles == null || uploadedFiles.isEmpty()) {
            return;
        }
        for (UploadedFile uploaded : uploadedFiles) {
            if (uploaded == null) {
                continue;
            }
            String inputName = uploaded.getInputName();
            if (!PART_FILEDATA.equals(inputName) && !PART_DOC_FILE.equals(inputName)) {
                continue;
            }
            File validated;
            try {
                validated = PathValidationUtils.validateUploadContent(uploaded.getContent());
            } catch (SecurityException ex) {
                logger.warn("Rejected uploaded multipart content outside approved temporary upload root");
                clearUploadedPart(inputName);
                continue;
            }
            if (PART_FILEDATA.equals(inputName)) {
                this.filedata = validated;
                this.filedataFileName = uploaded.getOriginalName();
                this.filedataContentType = uploaded.getContentType();
            } else {
                this.docFile = validated;
                this.docFileFileName = uploaded.getOriginalName();
                this.docFileContentType = uploaded.getContentType();
            }
        }
    }

    @RequestMapping(path = "/documentManager/documentUpload", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/documentManager/uploadRejected.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute DocumentIntakeUploadForm form, BindingResult problems, PageMessages messages) throws IOException {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return INPUT;
        }
        try {
            if (!"POST".equalsIgnoreCase(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }

            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
                throw new SecurityException("missing required sec object (_edoc)");
            }

            String op = resolveParam(form.getMethod(), request, "method");
            if (op == null || op.isBlank() || METHOD_EXECUTE_UPLOAD.equals(op)) {
                return handleUpload(request, response, form, loggedInInfo);
            }
            if (METHOD_SET_UPLOAD_DESTINATION.equals(op)) {
                String targetDestination = resolveParam(form.getDestination(), request, "destination");
                if (!documentUploadService.saveUploadDestination(loggedInInfo, targetDestination)) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                }
                return NONE;
            }
            if (METHOD_SET_UPLOAD_INCOMING_FOLDER.equals(op)) {
                String targetFolder = resolveParam(form.getDestFolder(), request, "destFolder");
                if (!documentUploadService.saveIncomingDocumentFolder(loggedInInfo, targetFolder)) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                }
                return NONE;
            }

            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        } finally {
            cleanupUploadedTempFiles();
        }
    }

    private String handleUpload(
            HttpServletRequest request, HttpServletResponse response, DocumentIntakeUploadForm form,
            LoggedInInfo loggedInInfo)
            throws IOException {
        File activeFile = filedata != null ? filedata : docFile;
        String activeFilename = filedata != null ? filedataFileName : docFileFileName;
        String activeContentType = filedata != null ? filedataContentType : docFileContentType;

        DocumentUploadCommand command = new DocumentUploadCommand(
                activeFile,
                activeFilename,
                activeContentType,
                resolveParam(form.getDestination(), request, "destination"),
                resolveParam(form.getDestFolder(), request, "destFolder"),
                resolveParam(form.getProvider(), request, "provider"),
                resolveParam(form.getQueue(), request, "queue"),
                resolveParam(form.getSource(), request, "source"),
                request.getRemoteAddr(),
                request.getLocale(),
                request.getSession(false),
                loggedInInfo);

        DocumentUploadOutcome outcome = documentUploadService.storeUpload(command);
        response.setStatus(outcome.httpStatus());
        response.setContentType("application/json;charset=UTF-8");
        JSON.writeValue(response.getWriter(), outcome.toJsonArray());
        return NONE;
    }

    private void cleanupUploadedTempFiles() {
        deleteUploadedTempFile(filedata);
        if (docFile != null && !docFile.equals(filedata)) {
            deleteUploadedTempFile(docFile);
        }
        this.filedata = null;
        this.docFile = null;
    }

    private void deleteUploadedTempFile(File tempFile) {
        if (tempFile == null) {
            return;
        }
        try {
            File validated = PathValidationUtils.validateUpload(tempFile);
            nioFileManager.deleteTempFile(validated.getAbsolutePath());
        } catch (RuntimeException ex) {
            logger.warn("Failed to delete temporary document upload file");
        }
    }

    private void clearUploadedPart(String inputName) {
        if (PART_FILEDATA.equals(inputName)) {
            this.filedata = null;
            this.filedataFileName = null;
            this.filedataContentType = null;
        } else if (PART_DOC_FILE.equals(inputName)) {
            this.docFile = null;
            this.docFileFileName = null;
            this.docFileContentType = null;
        }
    }

    private String resolveParam(String boundValue, HttpServletRequest request, String paramName) {
        return boundValue != null ? boundValue : request.getParameter(paramName);
    }
}
